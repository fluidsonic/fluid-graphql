package io.fluidsonic.graphql

// `@skip` and `@include` are deliberately ignored: two selections that could never both be present at runtime must
// still be mergeable, because the directives' arguments may be variables and the check has to be decidable statically.
// Upstream's `OverlappingFieldsCanBeMergedRule` ignores them too, which `testIgnoresSkipAndIncludeWhenDecidingExclusivity`
// pins.
// This is a port of graphql-js' OverlappingFieldsCanBeMergedRule.
// https://spec.graphql.org/draft/#sec-Field-Selection-Merging
internal class SelectionUnambiguityRule(context: GValidationContext) : ValidationRule(context) {

	private val cachedFieldsAndFragmentSpreads: MutableMap<GSelectionSet, FieldsAndFragmentSpreads> = mutableMapOf()
	private val comparedFieldsAndFragmentPairs = OrderedPairSet<FieldMap, String>()
	private val comparedFragmentPairs = PairSet()

	// Runs for every selection set, like upstream. Memoization — not a narrower hook — is what keeps this from
	// re-walking or double-reporting.
	override fun onSelectionSet(set: GSelectionSet, visit: GValidationVisit) {
		val conflicts = findConflictsWithinSelectionSet(
			parentType = context.relatedParentType?.underlyingNamedType,
			selectionSet = set,
		)

		for (conflict in conflicts) {
			context.reportError(
				message = "Fields \"${conflict.responseName}\" conflict because ${conflict.reason.describe()}. " +
					"Use different aliases on the fields to fetch both if this was intentional.",
				nodes = conflict.fields1 + conflict.fields2,
			)
		}
	}

	// Implements `FieldsInSetCanMerge()`.
	// https://spec.graphql.org/draft/#sec-Field-Selection-Merging.Formal-Specification
	// https://spec.graphql.org/draft/#FieldsInSetCanMerge()
	private fun findConflictsWithinSelectionSet(parentType: GNamedType?, selectionSet: GSelectionSet): List<Conflict> {
		val conflicts = mutableListOf<Conflict>()
		val (fieldMap, fragmentSpreads) = getFieldsAndFragmentSpreads(parentType = parentType, selectionSet = selectionSet)

		collectConflictsWithin(conflicts = conflicts, fieldMap = fieldMap)

		for (index1 in fragmentSpreads.indices) {
			collectConflictsBetweenFieldsAndFragment(conflicts, false, fieldMap, fragmentSpreads[index1])

			for (index2 in index1 + 1 until fragmentSpreads.size) {
				collectConflictsBetweenFragments(conflicts, false, fragmentSpreads[index1], fragmentSpreads[index2])
			}
		}

		return conflicts
	}

	private fun findConflictsBetweenSubSelectionSets(
		areMutuallyExclusive: Boolean,
		parentType1: GNamedType?,
		selectionSet1: GSelectionSet,
		parentType2: GNamedType?,
		selectionSet2: GSelectionSet,
	): List<Conflict> {
		val conflicts = mutableListOf<Conflict>()
		val (fieldMap1, fragmentSpreads1) = getFieldsAndFragmentSpreads(parentType = parentType1, selectionSet = selectionSet1)
		val (fieldMap2, fragmentSpreads2) = getFieldsAndFragmentSpreads(parentType = parentType2, selectionSet = selectionSet2)

		collectConflictsBetween(conflicts, areMutuallyExclusive, fieldMap1, fieldMap2)

		for (fragmentSpread2 in fragmentSpreads2) {
			collectConflictsBetweenFieldsAndFragment(conflicts, areMutuallyExclusive, fieldMap1, fragmentSpread2)
		}

		for (fragmentSpread1 in fragmentSpreads1) {
			collectConflictsBetweenFieldsAndFragment(conflicts, areMutuallyExclusive, fieldMap2, fragmentSpread1)
		}

		for (fragmentSpread1 in fragmentSpreads1) {
			for (fragmentSpread2 in fragmentSpreads2) {
				collectConflictsBetweenFragments(conflicts, areMutuallyExclusive, fragmentSpread1, fragmentSpread2)
			}
		}

		return conflicts
	}

	// Both of the fragment-following functions below use an explicit work list rather than recursion. A fragment spread
	// leads to a selection set that is not nested inside the current one, so a chain of N fragments spreading one
	// another drives N levels while having a parse nesting of 1 — recursing per spread would be bounded by the stack
	// rather than by what the parser accepts, and a `StackOverflowError` escapes `GDocument.validate` entirely.
	// Last-in-first-out, with the referenced spreads pushed in reverse, reproduces the depth-first pre-order the nested
	// calls had, so the conflicts come out in the same order.
	private fun collectConflictsBetweenFieldsAndFragment(
		conflicts: MutableList<Conflict>,
		areMutuallyExclusive: Boolean,
		fieldMap: FieldMap,
		fragmentSpread: FragmentSpread,
	) {
		val pending = ArrayDeque<FragmentSpread>()
		pending.addLast(fragmentSpread)

		while (pending.isNotEmpty()) {
			val spread = pending.removeLast()

			if (comparedFieldsAndFragmentPairs.has(fieldMap, spread.key, areMutuallyExclusive)) {
				continue
			}

			comparedFieldsAndFragmentPairs.add(fieldMap, spread.key, areMutuallyExclusive)

			// Cannot validate a selection that refers to a nonexistent fragment. A fragment whose fields we already
			// hold contributes nothing new either.
			val referenced = context.document.fragment(spread.node.name)
				?.let { getReferencedFieldsAndFragmentSpreads(fragment = it) }
				?.takeIf { it.fieldMap !== fieldMap }

			if (referenced !== null) {
				collectConflictsBetween(conflicts, areMutuallyExclusive, fieldMap, referenced.fieldMap)

				for (referencedFragmentSpread in referenced.fragmentSpreads.asReversed()) {
					pending.addLast(referencedFragmentSpread)
				}
			}
		}
	}

	private fun collectConflictsBetweenFragments(
		conflicts: MutableList<Conflict>,
		areMutuallyExclusive: Boolean,
		fragmentSpread1: FragmentSpread,
		fragmentSpread2: FragmentSpread,
	) {
		val pending = ArrayDeque<Pair<FragmentSpread, FragmentSpread>>()
		pending.addLast(fragmentSpread1 to fragmentSpread2)

		while (pending.isNotEmpty()) {
			val (spread1, spread2) = pending.removeLast()

			if (spread1.key == spread2.key || comparedFragmentPairs.has(spread1.key, spread2.key, areMutuallyExclusive)) {
				continue
			}

			comparedFragmentPairs.add(spread1.key, spread2.key, areMutuallyExclusive)

			// Cannot validate a selection that refers to a nonexistent fragment.
			val fragment1 = context.document.fragment(spread1.node.name)
			val fragment2 = context.document.fragment(spread2.node.name)

			if (fragment1 !== null && fragment2 !== null) {
				val (fieldMap1, referencedFragmentSpreads1) = getReferencedFieldsAndFragmentSpreads(fragment = fragment1)
				val (fieldMap2, referencedFragmentSpreads2) = getReferencedFieldsAndFragmentSpreads(fragment = fragment2)

				collectConflictsBetween(conflicts, areMutuallyExclusive, fieldMap1, fieldMap2)

				// Pushed second-group-first so that the first group is popped first, matching the order of the two loops
				// the nested calls ran in.
				for (referencedFragmentSpread1 in referencedFragmentSpreads1.asReversed()) {
					pending.addLast(referencedFragmentSpread1 to spread2)
				}

				for (referencedFragmentSpread2 in referencedFragmentSpreads2.asReversed()) {
					pending.addLast(spread1 to referencedFragmentSpread2)
				}
			}
		}
	}

	private fun collectConflictsWithin(conflicts: MutableList<Conflict>, fieldMap: FieldMap) {
		for ((responseName, fields) in fieldMap.fieldsByResponseName) {
			for (index1 in fields.indices) {
				for (index2 in index1 + 1 until fields.size) {
					findConflict(
						parentFieldsAreMutuallyExclusive = false,
						responseName = responseName,
						field1 = fields[index1],
						field2 = fields[index2],
					)?.let { conflicts += it }
				}
			}
		}
	}

	private fun collectConflictsBetween(conflicts: MutableList<Conflict>, parentFieldsAreMutuallyExclusive: Boolean, fieldMap1: FieldMap, fieldMap2: FieldMap) {
		for ((responseName, fields1) in fieldMap1.fieldsByResponseName) {
			val fields2 = fieldMap2.fieldsByResponseName[responseName] ?: continue

			for (field1 in fields1) {
				for (field2 in fields2) {
					findConflict(
						parentFieldsAreMutuallyExclusive = parentFieldsAreMutuallyExclusive,
						responseName = responseName,
						field1 = field1,
						field2 = field2,
					)?.let { conflicts += it }
				}
			}
		}
	}

	// Deliberately recursive, unlike the AST traversals, which were made iterative for parity with upstream's
	// `visit()`. `findConflict` and `findConflictsBetweenSubSelectionSets` descend sub-selection sets by mutual
	// recursion, exactly as graphql-js' `OverlappingFieldsCanBeMergedRule` does. This pair recurses per level of
	// *selection-set nesting* only — never per fragment spread, because `collectFieldsAndFragmentSpreads` records a
	// spread without expanding it, and the two functions that do follow spreads run off explicit work lists. Driving it
	// d levels deep therefore needs a duplicated response name at every level of genuine nesting, so a parsable
	// document is exponential in d and the recursive-descent parser gives out first by a wide margin.
	private fun findConflict(parentFieldsAreMutuallyExclusive: Boolean, responseName: String, field1: ResolvedField, field2: ResolvedField): Conflict? {
		val node1 = field1.selection
		val node2 = field2.selection
		val type1 = field1.type
		val type2 = field2.type
		val selectionSet1 = node1.selectionSet
		val selectionSet2 = node2.selectionSet

		// Fields of two distinct object types are never part of the same response, so their names and arguments
		// need not match — but their types still have to be mergeable, as do their sub-selections.
		val areMutuallyExclusive = parentFieldsAreMutuallyExclusive ||
			(field1.parentType !== field2.parentType && field1.parentType is GObjectType && field2.parentType is GObjectType)

		return when {
			!areMutuallyExclusive && node1.name != node2.name -> Conflict(
				responseName = responseName,
				reason = SimpleConflictReason("\"${node1.name}\" and \"${node2.name}\" are different fields"),
				fields1 = listOf(node1),
				fields2 = listOf(node2),
			)

			!areMutuallyExclusive && !argumentValuesAreEqual(node1, node2) -> Conflict(
				responseName = responseName,
				reason = SimpleConflictReason("they have differing arguments"),
				fields1 = listOf(node1),
				fields2 = listOf(node2),
			)

			type1 !== null && type2 !== null && doTypesConflict(type1, type2) -> Conflict(
				responseName = responseName,
				reason = SimpleConflictReason("they return conflicting types \"${type1.name}\" and \"${type2.name}\""),
				fields1 = listOf(node1),
				fields2 = listOf(node2),
			)

			selectionSet1 !== null && selectionSet2 !== null -> subfieldConflicts(
				conflicts = findConflictsBetweenSubSelectionSets(
					areMutuallyExclusive = areMutuallyExclusive,
					parentType1 = type1?.underlyingNamedType,
					selectionSet1 = selectionSet1,
					parentType2 = type2?.underlyingNamedType,
					selectionSet2 = selectionSet2,
				),
				responseName = responseName,
				node1 = node1,
				node2 = node2,
			)

			else -> null
		}
	}

	private fun getFieldsAndFragmentSpreads(parentType: GNamedType?, selectionSet: GSelectionSet): FieldsAndFragmentSpreads {
		cachedFieldsAndFragmentSpreads[selectionSet]?.let { return it }

		val fieldMap = FieldMap()
		val fragmentSpreads = mutableMapOf<String, FragmentSpread>()
		collectFieldsAndFragmentSpreads(
			parentType = parentType,
			selectionSet = selectionSet,
			fieldMap = fieldMap,
			fragmentSpreads = fragmentSpreads,
		)

		val result = FieldsAndFragmentSpreads(fieldMap = fieldMap, fragmentSpreads = fragmentSpreads.values.toList())
		cachedFieldsAndFragmentSpreads[selectionSet] = result

		return result
	}

	private fun getReferencedFieldsAndFragmentSpreads(fragment: GFragmentDefinition): FieldsAndFragmentSpreads {
		cachedFieldsAndFragmentSpreads[fragment.selectionSet]?.let { return it }

		return getFieldsAndFragmentSpreads(
			parentType = context.schema.resolveType(fragment.typeCondition),
			selectionSet = fragment.selectionSet,
		)
	}

	// Fragment spreads are collected but deliberately not expanded here. That keeps collection non-recursive
	// across fragments, which is what makes fragment cycles harmless.
	private fun collectFieldsAndFragmentSpreads(
		parentType: GNamedType?,
		selectionSet: GSelectionSet,
		fieldMap: FieldMap,
		fragmentSpreads: MutableMap<String, FragmentSpread>,
	) {
		for (selection in selectionSet.selections) {
			when (selection) {
				is GFieldSelection -> {
					// An introspection meta-field has no entry in its parent type's field definitions, so `type` stays
					// null and the pair is never shape-checked — the same as upstream, whose `getFieldDef` finds no
					// definition for one either. `testDoesNotShapeCheckMetaFields` pins it.
					val definition = (parentType as? GNode.WithFieldDefinitions)?.fieldDefinition(selection.name)

					fieldMap.fieldsByResponseName.getOrPut(selection.alias ?: selection.name) { mutableListOf() } += ResolvedField(
						parentType = parentType,
						selection = selection,
						type = definition?.type?.let { context.schema.resolveType(it) },
					)
				}

				// fluid's fragment spreads have no arguments, so the fragment name alone identifies a spread.
				is GFragmentSelection ->
					fragmentSpreads[selection.name] = FragmentSpread(key = selection.name, node = selection)

				is GInlineFragmentSelection -> collectFieldsAndFragmentSpreads(
					parentType = selection.typeCondition?.let { context.schema.resolveType(it) } ?: parentType,
					selectionSet = selection.selectionSet,
					fieldMap = fieldMap,
					fragmentSpreads = fragmentSpreads,
				)
			}
		}
	}
}

private fun subfieldConflicts(conflicts: List<Conflict>, responseName: String, node1: GFieldSelection, node2: GFieldSelection): Conflict? {
	if (conflicts.isEmpty()) {
		return null
	}

	return Conflict(
		responseName = responseName,
		reason = NestedConflictReason(conflicts.map { it.responseName to it.reason }),
		fields1 = listOf<GNode>(node1) + conflicts.flatMap { it.fields1 },
		fields2 = listOf<GNode>(node2) + conflicts.flatMap { it.fields2 },
	)
}

// Argument *nodes* are compared, so an omitted argument that has a default value is not equal to the same argument
// given that value explicitly. That matches upstream, which likewise compares the AST rather than coerced values —
// pinned by `testRejectsOmittedArgumentThatHasADefaultValue`.
private fun argumentValuesAreEqual(selection1: GFieldSelection, selection2: GFieldSelection): Boolean {
	if (selection1.arguments.size != selection2.arguments.size) {
		return false
	}

	return selection1.arguments.all { argument1 ->
		val argument2 = selection2.argument(argument1.name)

		argument2 !== null && stringifyValue(argument1.value) == stringifyValue(argument2.value)
	}
}

/**
 * Returns whether [type1] and [type2] can never describe the same value — note the inverted polarity.
 *
 * This is `SameResponseShape()` inverted: it answers `true` exactly where the algorithm's steps would fail.
 *
 * @see <a href="https://spec.graphql.org/draft/#sec-Field-Selection-Merging.Formal-Specification">GraphQL specification: Field Selection Merging</a>
 * @see <a href="https://spec.graphql.org/draft/#SameResponseShape()">GraphQL specification: SameResponseShape()</a>
 */
private fun doTypesConflict(type1: GType, type2: GType): Boolean = when {
	type1 is GListType -> if (type2 is GListType) doTypesConflict(type1.elementType, type2.elementType) else true
	type2 is GListType -> true
	type1 is GNonNullType -> if (type2 is GNonNullType) doTypesConflict(type1.nullableType, type2.nullableType) else true
	type2 is GNonNullType -> true
	type1 is GLeafType || type2 is GLeafType -> type1 !== type2
	else -> false
}

/**
 * Renders [value] in a form where two values that differ only in the order of input object fields
 * produce the same string, so that they compare as equal.
 */
private fun stringifyValue(value: GValue): String = sortValueNode(value).toString()

/** Returns [value] with the fields of all nested input object values sorted by name. */
private fun sortValueNode(value: GValue): GValue = when (value) {
	is GListValue -> GListValue(elements = value.elements.map(::sortValueNode), origin = value.origin)
	is GObjectValue -> GObjectValue(
		arguments = value.arguments
			.sortedBy { it.name }
			.map { GArgument(name = it.nameNode, value = sortValueNode(it.value), origin = it.origin) },
		origin = value.origin,
	)

	else -> value
}

/** One reported conflict: the fields that conflict, and why. */
private class Conflict(val responseName: String, val reason: ConflictReason, val fields1: List<GNode>, val fields2: List<GNode>)

private sealed interface ConflictReason {

	fun describe(): String
}

private class SimpleConflictReason(private val message: String) : ConflictReason {

	override fun describe(): String = message
}

private class NestedConflictReason(private val reasons: List<Pair<String, ConflictReason>>) : ConflictReason {

	override fun describe(): String = reasons.joinToString(separator = " and ") { (responseName, reason) ->
		"subfields \"$responseName\" conflict because ${reason.describe()}"
	}
}

/**
 * Fields of one selection set, grouped by response name.
 *
 * Deliberately does not override [equals]: memoization and the pair sets below rely on identity, matching
 * graphql-js which keys those on the `Map` instance.
 */
private class FieldMap {

	val fieldsByResponseName: MutableMap<String, MutableList<ResolvedField>> = mutableMapOf()
}

private data class FieldsAndFragmentSpreads(val fieldMap: FieldMap, val fragmentSpreads: List<FragmentSpread>)

private class FragmentSpread(val key: String, val node: GFragmentSelection)

private class ResolvedField(val parentType: GNamedType?, val selection: GFieldSelection, val type: GType?)

/**
 * Records ordered `(a, b)` pairs together with the exclusivity flag they were compared under.
 *
 * [has] reports a pair as present when it was compared under the same flag, or — when asked with
 * [weaklyPresent] — under any flag. Comparing a pair non-exclusively subsumes the exclusive comparison,
 * but not the other way around.
 */
private class OrderedPairSet<A : Any, B : Any> {

	private val data: MutableMap<A, MutableMap<B, Boolean>> = mutableMapOf()

	fun has(a: A, b: B, weaklyPresent: Boolean): Boolean {
		val storedValue = data[a]?.get(b) ?: return false

		return weaklyPresent || !storedValue
	}

	fun add(a: A, b: B, weaklyPresent: Boolean) {
		data.getOrPut(a) { mutableMapOf() }[b] = weaklyPresent
	}
}

/** [OrderedPairSet] that ignores the order of the two keys. */
private class PairSet {

	private val orderedPairSet = OrderedPairSet<String, String>()

	fun has(a: String, b: String, weaklyPresent: Boolean): Boolean =
		if (a < b) orderedPairSet.has(a, b, weaklyPresent) else orderedPairSet.has(b, a, weaklyPresent)

	fun add(a: String, b: String, weaklyPresent: Boolean) {
		if (a < b) orderedPairSet.add(a, b, weaklyPresent) else orderedPairSet.add(b, a, weaklyPresent)
	}
}
