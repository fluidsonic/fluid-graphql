package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Fragments-Must-Be-Used
// The formal specification asks only that a fragment be "the target of at least one spread in the document", but
// graphql-js' `NoUnusedFragmentsRule` requires reachability from an *operation*, so a fragment spread only by another
// unused fragment is still reported. The stricter reading is deliberate, and matches upstream.
// https://spec.graphql.org/draft/#sec-Fragments-Must-Be-Used.Formal-Specification
// https://spec.graphql.org/draft/#sec-Fragments-Must-Be-Used.Explanatory-Text
internal class FragmentDefinitionUsageRule(context: GValidationContext) : ValidationRule(context) {

	private val fragmentDefinitions = mutableListOf<GFragmentDefinition>()
	private val operationDefinitions = mutableListOf<GOperationDefinition>()

	// Both definition lists are collected while the document's subtree is traversed, so which fragments went unused
	// is only known once the traversal leaves the document again.
	override fun onDocument(document: GDocument, visit: GValidationVisit) {
		visit.afterChildren {
			val referencedFragmentNames = mutableSetOf<String>()

			for (operationDefinition in operationDefinitions) {
				collectReferencedFragmentNames(
					document = context.document,
					set = operationDefinition.selectionSet,
					target = referencedFragmentNames,
				)
			}

			// Every unused definition is reported, including two that share a name: each is a definition no operation
			// reaches, and graphql-js reports both likewise.
			fragmentDefinitions
				.filterNot { referencedFragmentNames.contains(it.name) }
				.forEach { fragment ->
					context.reportError(
						message = "Fragment '${fragment.name}' is not used by any operation.",
						nodes = listOf(fragment.nameNode),
					)
				}
		}
	}

	override fun onFragmentDefinition(definition: GFragmentDefinition, visit: GValidationVisit) {
		fragmentDefinitions += definition
	}

	override fun onOperationDefinition(definition: GOperationDefinition, visit: GValidationVisit) {
		operationDefinitions += definition
	}

	// An explicit work list rather than recursion. Selection-set nesting is bounded by the recursive-descent parser,
	// but a fragment spread leads to a selection set that is *not* nested inside this one: a chain of N fragments
	// spreading one another has a parse nesting of 1, so recursing per spread would be bounded by the stack instead —
	// and a `StackOverflowError` escapes `GDocument.validate` entirely.
	private fun collectReferencedFragmentNames(document: GDocument, set: GSelectionSet, target: MutableSet<String>) {
		val pending = ArrayDeque<GSelectionSet>()
		pending.addLast(set)

		while (pending.isNotEmpty()) {
			for (selection in pending.removeLast().selections) {
				recordReferencedFragmentName(document = document, selection = selection, target = target, pending = pending)
			}
		}
	}

	// Returning early here is what `continue` in the loop above would mean, and never what `return` from the loop would:
	// a spread already recorded, or one naming a fragment the document does not define, says nothing about the spreads
	// that follow it in the same selection set. Abandoning the set used to leave those unrecorded, so their fragments
	// were reported as unused.
	private fun recordReferencedFragmentName(document: GDocument, selection: GSelection, target: MutableSet<String>, pending: ArrayDeque<GSelectionSet>) {
		when (selection) {
			is GFieldSelection -> selection.selectionSet?.let { pending.addLast(it) }

			is GFragmentSelection -> {
				if (!target.add(selection.name)) {
					return
				}

				val definition = document.fragment(selection.name)
					?: return // Cannot visit nonexistent fragment.

				pending.addLast(definition.selectionSet)
			}

			is GInlineFragmentSelection -> pending.addLast(selection.selectionSet)
		}
	}
}
