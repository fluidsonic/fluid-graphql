package io.fluidsonic.graphql

// Ports graphql-js' `MaxIntrospectionDepthRule`, including its threshold of 3 and its exact message.
//
// Not a specification rule — the specification places no bound on introspection nesting. It is nevertheless part of
// the default set, as it is upstream, because `__Type.fields`, `interfaces`, `possibleTypes` and `inputFields` each
// lead back to `__Type`: a short document can therefore ask a small schema for a combinatorially large response.
internal class MaxIntrospectionDepthRule(context: GValidationContext) : ValidationRule(context) {

	override fun onFieldSelection(selection: GFieldSelection, visit: GValidationVisit) {
		if (selection.name != Introspection.schemaField.name && selection.name != Introspection.typeField.name) {
			return
		}

		if (!exceedsLimit(rootSelection = selection)) {
			return
		}

		// One error condemns the entire subtree. Without this, a document nesting another `__schema` or `__type` inside
		// an already over-deep one would report the same violation once per nesting level.
		visit.skipChildren()

		context.reportError(message = "Maximum introspection depth exceeded", nodes = listOf(selection))
	}

	/**
	 * Returns whether the subtree rooted at [rootSelection] nests the depth-counting `__Type` fields to [maximumDepth].
	 *
	 * Driven by an explicit work list rather than by recursion. Selection-set nesting is bounded by the
	 * recursive-descent parser, but a fragment spread leads to a selection set that is *not* nested inside this one: a
	 * chain of N fragments spreading one another has a parse nesting of 1, so recursing per spread would be bounded by
	 * the stack instead — and a `StackOverflowError` escapes `GDocument.validate` entirely.
	 */
	private fun exceedsLimit(rootSelection: GSelection): Boolean {
		val visitedFragmentNames = mutableSetOf<String>()
		val pending = ArrayDeque<Step>()
		pending.addLast(Step.Descend(selection = rootSelection, depth = 0))

		// Last-in-first-out, with children pushed in reverse, walks the subtree in document order. A `LeaveFragment`
		// step is pushed below a fragment's children so that it runs once that whole subtree is done, which is what
		// makes `visitedFragmentNames` a *path* rather than a global visited set — the same fragment spread in a
		// sibling branch is still followed.
		while (pending.isNotEmpty()) {
			val exceeds = when (val step = pending.removeLast()) {
				is Step.LeaveFragment -> {
					visitedFragmentNames.remove(step.name)

					false
				}

				is Step.Descend -> descend(step = step, visitedFragmentNames = visitedFragmentNames, pending = pending)
			}

			if (exceeds) {
				return true
			}
		}

		return false
	}

	/** Returns whether [step] alone already exceeds the limit, having queued whatever else needs visiting. */
	private fun descend(step: Step.Descend, visitedFragmentNames: MutableSet<String>, pending: ArrayDeque<Step>): Boolean = when (val selection = step.selection) {
		is GFieldSelection -> descendField(selection = selection, depth = step.depth, pending = pending)

		is GFragmentSelection -> {
			descendFragment(selection = selection, depth = step.depth, visitedFragmentNames = visitedFragmentNames, pending = pending)

			false
		}

		is GInlineFragmentSelection -> {
			pending.addDescendants(selection.selectionSet, depth = step.depth)

			false
		}
	}

	private fun descendField(selection: GFieldSelection, depth: Int, pending: ArrayDeque<Step>): Boolean {
		val countsTowardDepth = selection.name in depthCountingFieldNames
		val depthHere = if (countsTowardDepth) depth + 1 else depth

		if (countsTowardDepth && depthHere >= maximumDepth) {
			return true
		}

		selection.selectionSet?.let { pending.addDescendants(it, depth = depthHere) }

		return false
	}

	// A fragment already on the current path would make the loop above run forever. `FragmentCycleDetectionRule` owns
	// that error, and a fragment the document does not define is owned by `FragmentSelectionExistenceRule`.
	private fun descendFragment(selection: GFragmentSelection, depth: Int, visitedFragmentNames: MutableSet<String>, pending: ArrayDeque<Step>) {
		if (!visitedFragmentNames.add(selection.name)) {
			return
		}

		val definition = context.document.fragment(selection.name)
		if (definition === null) {
			visitedFragmentNames.remove(selection.name)

			return
		}

		pending.addLast(Step.LeaveFragment(name = selection.name))
		pending.addDescendants(definition.selectionSet, depth = depth)
	}

	private fun ArrayDeque<Step>.addDescendants(selectionSet: GSelectionSet, depth: Int) {
		for (selection in selectionSet.selections.asReversed()) {
			addLast(Step.Descend(selection = selection, depth = depth))
		}
	}

	private sealed interface Step {

		class Descend(val selection: GSelection, val depth: Int) : Step

		class LeaveFragment(val name: String) : Step
	}

	private companion object {

		/** Upstream's `MAX_LISTS_DEPTH`. The limit is exclusive: reaching it is already a violation. */
		const val maximumDepth = 3

		/** The `__Type` fields that lead back to `__Type` through a list. `ofType` and `args` are exempt upstream. */
		val depthCountingFieldNames = setOf("fields", "interfaces", "possibleTypes", "inputFields")
	}
}
