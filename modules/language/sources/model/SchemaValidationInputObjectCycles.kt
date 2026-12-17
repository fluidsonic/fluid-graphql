package io.fluidsonic.graphql

/**
 * Reports every input object of [schema] that no finite value can satisfy because its required fields lead back
 * to itself.
 *
 * Runs after every type has been checked, because this is a property of how the input objects reference one
 * another rather than of any one definition. One error is reported per cycle, naming the type the path closes
 * on and listing the fields that form it — so an input object that merely leads into a cycle is not reported
 * again.
 *
 * A field only carries the obligation onward when a value must always be supplied for it: a nullable field, or a
 * list of any kind, can be left out or left empty. A `@oneOf` input object is the mirror image — exactly one of
 * its fields is supplied, so *any* field that is not an input object rescues it, and every field that is one
 * carries the obligation whether or not it is non-null.
 */
// https://spec.graphql.org/draft/#sec-Input-Objects.Circular-References
internal fun validateInputObjectFiniteValues(schema: GSchema, errors: MutableList<GError>) {
	val states = schema.types.filterIsInstance<GInputObjectType>()
		.associateTo(linkedMapOf()) { it.name to InputObjectFiniteValueState(type = it) }
	if (states.isEmpty()) {
		return
	}

	linkFiniteValueTargets(schema = schema, states = states)
	propagateFiniteValues(states = states)

	InputObjectCycleReporter(states = states, errors = errors).reportCycles()
}

/**
 * Records, for every input object, which of its fields oblige another input object to be supplied, and tells
 * each of those the state that now depends on it.
 *
 * An input object with no such field has a finite value outright, which is where the propagation starts.
 */
private fun linkFiniteValueTargets(schema: GSchema, states: Map<String, InputObjectFiniteValueState>) {
	for (state in states.values) {
		for (field in state.type.argumentDefinitions) {
			val targetName = finiteValueTargetName(schema = schema, isOneOf = state.isOneOf, typeRef = field.type) ?: continue

			state.targets += InputObjectFiniteValueTarget(field = field, targetName = targetName)
			states[targetName]?.dependents?.add(state)
		}

		val fieldCount = state.type.argumentDefinitions.size

		if (state.isOneOf) {
			// One field is supplied, so a single field that does not lead onward is enough — including no field at
			// all, whose `must define one or more fields` error is reported elsewhere.
			if (state.targets.size < fieldCount) {
				state.markHasFiniteValue()
			}
		} else {
			state.unresolvedTargetCount = state.targets.size

			if (state.targets.isEmpty()) {
				state.markHasFiniteValue()
			}
		}
	}
}

/**
 * Returns the name of the input object that [typeRef] obliges to be supplied, or `null` if it obliges none.
 *
 * For a `@oneOf` input object every input-object-typed field counts, because supplying that one field is one of
 * the ways to satisfy the type. Otherwise only a directly non-null input object does: a nullable field may be
 * omitted and a list — even a non-null list of non-null elements — may be empty.
 */
private fun finiteValueTargetName(schema: GSchema, isOneOf: Boolean, typeRef: GTypeRef): String? {
	val candidateRef = when {
		isOneOf -> typeRef
		typeRef is GNonNullTypeRef -> typeRef.nullableRef
		else -> return null
	}

	return (schema.resolveType(candidateRef) as? GInputObjectType)?.name
}

/**
 * Spreads "has a finite value" from the input objects that have one to the ones that depend on them, until no
 * more can be reached.
 *
 * An ordinary input object needs *every* one of its onward fields satisfied; a `@oneOf` one needs any single
 * field, so the first satisfied target settles it.
 */
private fun propagateFiniteValues(states: Map<String, InputObjectFiniteValueState>) {
	val pending = states.values.filterTo(ArrayDeque()) { it.hasFiniteValue }

	while (true) {
		val state = pending.removeLastOrNull() ?: break

		for (dependent in state.dependents) {
			if (dependent.hasFiniteValue) {
				continue
			}

			if (dependent.isOneOf) {
				dependent.markHasFiniteValue()
				pending += dependent
			} else if (--dependent.unresolvedTargetCount == 0) {
				dependent.markHasFiniteValue()
				pending += dependent
			}
		}
	}
}

/** How far along an input object is towards being shown to have some finite value. */
private class InputObjectFiniteValueState(val type: GInputObjectType) {

	/** The fields that oblige another input object to be supplied, in declaration order. */
	val targets: MutableList<InputObjectFiniteValueTarget> = mutableListOf()

	/** The input objects whose own satisfiability depends on this one's. */
	val dependents: MutableList<InputObjectFiniteValueState> = mutableListOf()

	val isOneOf: Boolean = type.directive(GLanguage.defaultOneOfDirective.name) !== null

	var hasFiniteValue: Boolean = false
		private set

	/** How many of [targets] are not yet known to be satisfiable; unused for a `@oneOf` input object. */
	var unresolvedTargetCount: Int = 0

	fun markHasFiniteValue() {
		hasFiniteValue = true
	}
}

/** A field of one input object that obliges another to be supplied. */
private class InputObjectFiniteValueTarget(val field: GArgumentDefinition, val targetName: String)

/**
 * Walks the input objects that have no finite value to find the field path each cycle closes on, and reports it
 * once.
 *
 * Deliberately recursive, and deliberately not a visitor: it descends the *type* graph, one frame per input object on
 * the path. The parser is emphatically *not* the binding limit here, unlike for the walks that descend document
 * nesting — a chain of thousands of input object definitions is flat and parses fine (20,000 of them were parsed to
 * check), and this walk then exhausts the stack somewhere between 2,000 and 4,000 of them, so `validate` throws a
 * `StackOverflowError` where it is documented to *return* violations. It is kept recursive anyway because
 * graphql-js's `reportCycleRecursive` overflows on the very same input with a `RangeError` at the same order of
 * magnitude: the ceiling is parity with upstream rather than a defect fluid has on its own, and making this iterative
 * would move no limit a caller can currently rely on.
 */
private class InputObjectCycleReporter(private val states: Map<String, InputObjectFiniteValueState>, private val errors: MutableList<GError>) {

	private val visitedTypeNames = hashSetOf<String>()
	private val fieldPath = mutableListOf<InputObjectCycleStep>()
	private val fieldPathIndexByTypeName = hashMapOf<String, Int>()

	fun reportCycles() {
		for (state in states.values) {
			if (!state.hasFiniteValue) {
				report(state)
			}
		}
	}

	private fun report(state: InputObjectFiniteValueState) {
		if (!visitedTypeNames.add(state.type.name)) {
			return
		}

		fieldPathIndexByTypeName[state.type.name] = fieldPath.size

		for (target in state.targets) {
			val targetState = states[target.targetName]
			if (targetState === null || targetState.hasFiniteValue) {
				continue
			}

			fieldPath += InputObjectCycleStep(
				label = "${state.type.name}.${target.field.name}",
				node = target.field.nameNode,
			)

			val cycleIndex = fieldPathIndexByTypeName[target.targetName]
			if (cycleIndex === null) {
				report(targetState)
			} else {
				reportCycle(targetTypeName = target.targetName, cycleIndex = cycleIndex)
			}

			fieldPath.removeLast()
		}

		fieldPathIndexByTypeName.remove(state.type.name)
	}

	private fun reportCycle(targetTypeName: String, cycleIndex: Int) {
		val cyclePath = fieldPath.subList(cycleIndex, fieldPath.size)

		errors += GError(
			message = "Input Object $targetTypeName cannot be provided a finite value because it references itself " +
				"through fields: ${cyclePath.joinToString(", ") { it.label }}.",
			nodes = cyclePath.map { it.node },
		)
	}
}

/** One field of the path a cycle runs through, as it is named in the message and pointed at by the error. */
private class InputObjectCycleStep(val label: String, val node: GName)

/**
 * Finds input object fields whose default values close a loop, and reports each such field once.
 *
 * An object literal that omits a field leaves that field to its own default value, which may be another literal
 * omitting a field, and so on. When the chain of omissions arrives back at a field it already passed through, no
 * value can be built from those defaults at all. Distinct from the required-field cycles
 * [validateInputObjectFiniteValues] reports: here the *types* are perfectly satisfiable and only the defaults
 * are circular.
 *
 * One instance is shared across a whole validation run and [validate] is called once per input object, in
 * definition order, so a cycle is reported where the walk closes it rather than once per type it passes through.
 * That is why this is a class rather than a function: the path it has walked has to survive across those calls.
 */
// §3.10.5's final clause — "InputObjectDefaultValueHasCycle(inputObject) must be false" — is a requirement in its
// own right, distinct from the algorithm it names, and this class is where it is enforced.
// https://spec.graphql.org/draft/#InputObjectDefaultValueHasCycle()
// https://spec.graphql.org/draft/#sec-Input-Objects.Type-Validation
internal class InputObjectDefaultValueCycleDetector(private val schema: GSchema, private val errors: MutableList<GError>) {

	private val visitedFieldLabels = hashSetOf<String>()
	private val fieldPath = mutableListOf<DefaultValueCycleStep>()

	/** Where in [fieldPath] each field currently being walked sits, counted from one so that zero means "the start". */
	private val fieldPathPositionByLabel = hashMapOf<String, Int>()

	/** Reports every default-value cycle reachable from the fields of [type] that has not been reported already. */
	fun validate(type: GInputObjectType) {
		descendIntoFields(type = type, suppliedValuesByFieldName = emptyMap())
	}

	/**
	 * Walks every input-object-typed field of [type]: into the literal [suppliedValuesByFieldName] gives it, or —
	 * when it gives none — into the field's own default value, which is what an omission falls back to.
	 *
	 * A field supplied explicitly as `null` counts as supplied, and so breaks the chain of omissions.
	 */
	// The algorithm's per-field entry: the `underlyingNamedType as? GInputObjectType ?: continue` below is its
	// "underlying named type is not an input object → false" test, and the two branches are its supplied-value and
	// own-default cases.
	// https://spec.graphql.org/draft/#InputFieldDefaultValueHasCycle()
	private fun descendIntoFields(type: GInputObjectType, suppliedValuesByFieldName: Map<String, GValue>) {
		for (field in type.argumentDefinitions) {
			val fieldType = schema.resolveType(field.type)?.underlyingNamedType as? GInputObjectType ?: continue
			val suppliedValue = suppliedValuesByFieldName[field.name]

			if (suppliedValue !== null) {
				descendIntoDefaultValue(type = fieldType, value = suppliedValue)
			} else {
				descendIntoFieldDefaultValue(field = field, fieldType = fieldType, label = "${type.name}.${field.name}")
			}
		}
	}

	/**
	 * Reports [field] if the path already runs through it, and otherwise walks its default value.
	 */
	// The algorithm's field's-own-default branch, including its `visitedFields` test.
	// https://spec.graphql.org/draft/#InputFieldDefaultValueHasCycle()
	private fun descendIntoFieldDefaultValue(field: GArgumentDefinition, fieldType: GInputObjectType, label: String) {
		val defaultValue = field.defaultValue ?: return
		val cyclePosition = fieldPathPositionByLabel[label]

		if (cyclePosition !== null) {
			reportCycle(label = label, cyclePosition = cyclePosition)
		} else if (visitedFieldLabels.add(label)) {
			// Walked once ever: a field reached again from a later input object has already had its cycle, if any,
			// reported — which is what keeps one cycle from being reported once per type it passes through.
			walkFieldDefaultValue(fieldType = fieldType, label = label, defaultValue = defaultValue)
		}
	}

	/** Walks [defaultValue] with [label] on the path, so that arriving back at it is recognised as the cycle. */
	private fun walkFieldDefaultValue(fieldType: GInputObjectType, label: String, defaultValue: GValue) {
		fieldPath += DefaultValueCycleStep(label = label, node = defaultValue)
		fieldPathPositionByLabel[label] = fieldPath.size

		descendIntoDefaultValue(type = fieldType, value = defaultValue)

		fieldPath.removeLast()
		fieldPathPositionByLabel.remove(label)
	}

	/**
	 * Walks [value] as the default of a field of [type]: an object literal leaves its omitted fields to their own
	 * defaults, a list literal is descended into element by element, and anything else ends the walk.
	 */
	private fun descendIntoDefaultValue(type: GInputObjectType, value: GValue) {
		when (value) {
			is GListValue -> value.elements.forEach { descendIntoDefaultValue(type = type, value = it) }
			is GObjectValue -> descendIntoFields(type = type, suppliedValuesByFieldName = value.arguments.associate { it.name to it.value })
			else -> Unit
		}
	}

	private fun reportCycle(label: String, cyclePosition: Int) {
		// `cyclePosition` counts from one, so slicing the path at it drops the offending field itself and leaves
		// exactly the fields whose defaults lead back to it — empty when the field is its own cycle.
		val intermediateSteps = fieldPath.subList(cyclePosition, fieldPath.size)
		val via = when {
			intermediateSteps.isEmpty() -> ""
			else -> " via the default values of: ${intermediateSteps.joinToString(", ") { it.label }}"
		}

		errors += GError(
			message = "Invalid circular reference. The default value of Input Object field $label references itself$via.",
			nodes = fieldPath.subList(cyclePosition - 1, fieldPath.size).map { it.node },
		)
	}
}

/** One field of the path a default-value cycle runs through, and the default value that carries it onward. */
private class DefaultValueCycleStep(val label: String, val node: GValue)
