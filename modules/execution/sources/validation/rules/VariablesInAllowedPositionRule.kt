package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-All-Variable-Usages-Are-Allowed
// https://spec.graphql.org/draft/#sec-All-Variable-Usages-Are-Allowed.Formal-Specification
// https://spec.graphql.org/draft/#sec-All-Variable-Usages-Are-Allowed.Explanatory-Text
//
// The Formal Specification enumerates the usages *of an operation* — its own and those of every transitively
// referenced fragment — not the usages met at some traversal position. So the check runs once per operation, when the
// document is left and every usage has been seen. Reacting to `onVariableRef` alone checked a fragment's usages
// against whichever operation the traversal had passed most recently, which missed a fragment written before the
// operation that spreads it entirely and checked a fragment spread by two operations only once. Upstream reaches the
// same enumeration with `getRecursiveVariableUsages(operation)` on `OperationDefinition` leave.
internal class VariablesInAllowedPositionRule(context: GValidationContext) : ValidationRule(context) {

	/**
	 * One variable reference together with the position it was written at.
	 *
	 * A [GValidationContext]'s `related…` properties are valid only for the lifetime of the hook that reads them, so
	 * the position has to be captured as the reference is met rather than looked up again later.
	 */
	private class Usage(val ref: GVariableRef, val locationType: GType, val locationDefaultValue: GValue?, val parentType: GType?)

	private val usagesByDefinition = mutableMapOf<GExecutableDefinition, MutableList<Usage>>()
	private var currentUsages: MutableList<Usage>? = null

	override fun onDocument(document: GDocument, visit: GValidationVisit) {
		visit.afterChildren {
			for (definition in document.definitions) {
				if (definition !is GOperationDefinition) {
					continue // Only an operation defines the variables a usage is checked against.
				}

				// A duplicate name is `VariableDefinitionNameExclusivityRule`'s error; the later definition wins here,
				// as it does upstream.
				val variableDefinitions = mutableMapOf<String, GVariableDefinition>()
				for (variableDefinition in definition.variableDefinitions) {
					variableDefinitions[variableDefinition.name] = variableDefinition
				}

				checkUsages(usagesByDefinition[definition], variableDefinitions)

				for (fragment in collectReferencedFragments(operation = definition, document = document)) {
					checkUsages(usagesByDefinition[fragment], variableDefinitions)
				}
			}
		}
	}

	override fun onFragmentDefinition(definition: GFragmentDefinition, visit: GValidationVisit) {
		currentUsages = usagesByDefinition.getOrPut(definition) { mutableListOf() }
	}

	override fun onOperationDefinition(definition: GOperationDefinition, visit: GValidationVisit) {
		currentUsages = usagesByDefinition.getOrPut(definition) { mutableListOf() }
	}

	override fun onVariableRef(ref: GVariableRef, visit: GValidationVisit) {
		val locationType = context.relatedType
			?: return // Cannot check a usage whose expected type is unknown.

		currentUsages?.add(
			Usage(
				ref = ref,
				locationType = locationType,
				locationDefaultValue = context.relatedArgumentDefinition?.defaultValue,
				parentType = context.relatedParentType,
			),
		)
	}

	private fun checkUsages(usages: List<Usage>?, variableDefinitions: Map<String, GVariableDefinition>) {
		for (usage in usages.orEmpty()) {
			// An undefined variable is `AllVariableUsesDefinedRule`'s error, and a variable whose declared type does
			// not resolve cannot be checked against anything.
			val varDef = variableDefinitions[usage.ref.name]
			val varType = varDef?.let { context.schema.resolveType(it.type) }

			if (varDef !== null && varType !== null) {
				checkUsage(usage = usage, varDef = varDef, varType = varType)
			}
		}
	}

	private fun checkUsage(usage: Usage, varDef: GVariableDefinition, varType: GType) {
		// A OneOf input object's *fields* must be nullable, but a *variable* supplying one must not be: a
		// nullable variable could carry `null` at runtime and break the "exactly one field, non-null"
		// invariant, and validation cannot see variable values. So the variable is rejected on its
		// nullability alone, whether or not a value is supplied. Upstream reports this from this same rule.
		//
		// This is `IsNonNullPosition()`'s second clause — "location is an ObjectField of a OneOf Input Object" — and
		// it departs from the literal `IsVariableUsageAllowed()`, whose default-value relaxation would admit a
		// nullable variable carrying a non-null default: fluid follows graphql@17.0.2 in rejecting `{ a: $v }` for
		// `$v: Int = 1` all the same.
		// https://spec.graphql.org/draft/#IsNonNullPosition()
		val parentType = usage.parentType
		if (
			parentType is GInputObjectType &&
			parentType.directive(GLanguage.defaultOneOfDirective.name) !== null &&
			varType !is GNonNullType
		) {
			context.reportError(
				message = "Variable \"\$${usage.ref.name}\" is of type \"${varDef.type}\" but must be non-nullable " +
					"to be used for OneOf Input Object \"${parentType.name}\".",
				nodes = listOf(varDef, usage.ref),
			)

			return
		}

		if (!allowedVariableUsage(varType, varDef.defaultValue, usage.locationType, usage.locationDefaultValue)) {
			context.reportError(
				message = "Variable '\$${usage.ref.name}' of type '${varType.name}' cannot be used as an argument of type '${usage.locationType.name}'.",
				nodes = listOf(varDef, usage.ref),
			)
		}
	}

	// https://spec.graphql.org/draft/#IsVariableUsageAllowed()
	// https://spec.graphql.org/draft/#sec-All-Variable-Usages-Are-Allowed.Allowing-Optional-Variables-When-Default-Values-Exist
	private fun allowedVariableUsage(varType: GType, varDefault: GValue?, locationType: GType, locationDefault: GValue?): Boolean {
		// `IsNonNullPosition()`'s first clause is this `if`'s left operand. A nullable variable is admitted at a
		// non-null position only where a value is guaranteed to arrive: either the variable itself has a non-null
		// default, or the location does.
		// https://spec.graphql.org/draft/#IsNonNullPosition()
		if (locationType is GNonNullType && varType !is GNonNullType) {
			val hasNonNullVarDefault = varDefault != null && varDefault !is GNullValue
			val hasLocationDefault = locationDefault != null
			if (!hasNonNullVarDefault && !hasLocationDefault) return false

			// `AreTypesCompatible()`, spelled here as `GType.isSubtypeOf`. For an *input* position the two relations
			// coincide, because scalar, enum and input-object `isSupertypeOf` compares by identity — only the list and
			// non-null wrappers the algorithm walks are left to differ, and those it walks the same way.
			// https://spec.graphql.org/draft/#AreTypesCompatible()
			return varType.isSubtypeOf(locationType.nullableType)
		}

		// https://spec.graphql.org/draft/#AreTypesCompatible()
		return varType.isSubtypeOf(locationType)
	}
}
