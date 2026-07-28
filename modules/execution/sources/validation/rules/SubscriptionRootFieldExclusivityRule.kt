package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Single-Root-Field
internal class SubscriptionRootFieldExclusivityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onOperationDefinition(definition: GOperationDefinition, visit: GValidationVisit) {
		if (definition.type != GOperationType.subscription) {
			return
		}

		val fields = collectFields(definition.selectionSet, context.document)

		if (fields.size != 1 || fields.keys.first().startsWith("__")) {
			context.reportError(
				message = "Subscription operations must have exactly one root field.",
				nodes = fields.values.flatten(),
			)
		}
	}

	// An explicit work list rather than recursion. Selection-set nesting is bounded by the recursive-descent parser,
	// but a fragment spread leads to a selection set that is *not* nested inside this one: a chain of N fragments
	// spreading one another has a parse nesting of 1, so recursing per spread would be bounded by the stack instead —
	// and a `StackOverflowError` escapes `GDocument.validate` entirely. Last-in-first-out, with children pushed in
	// reverse, meets the fields in the same order the recursion did.
	private fun collectFields(selectionSet: GSelectionSet, document: GDocument): Map<String, List<GFieldSelection>> {
		val fields = mutableMapOf<String, MutableList<GFieldSelection>>()
		val visitedFragments = mutableSetOf<String>()
		val pending = ArrayDeque<GSelection>()
		pending.addAllReversed(selectionSet)

		while (pending.isNotEmpty()) {
			when (val selection = pending.removeLast()) {
				is GFieldSelection ->
					fields.getOrPut(selection.alias ?: selection.name, ::mutableListOf).add(selection)

				is GFragmentSelection ->
					pending.expand(selection = selection, document = document, visitedFragments = visitedFragments)

				is GInlineFragmentSelection ->
					pending.addAllReversed(selection.selectionSet)
			}
		}

		return fields
	}

	// A fragment already expanded contributes nothing new, and one the document does not define cannot be expanded at
	// all — `FragmentSelectionExistenceRule` owns that error.
	private fun ArrayDeque<GSelection>.expand(selection: GFragmentSelection, document: GDocument, visitedFragments: MutableSet<String>) {
		if (!visitedFragments.add(selection.name)) {
			return
		}

		val fragment = document.fragment(selection.name) ?: return

		addAllReversed(fragment.selectionSet)
	}

	private fun ArrayDeque<GSelection>.addAllReversed(selectionSet: GSelectionSet) {
		for (selection in selectionSet.selections.asReversed()) {
			addLast(selection)
		}
	}
}
