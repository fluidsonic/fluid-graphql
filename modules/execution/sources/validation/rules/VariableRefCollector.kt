package io.fluidsonic.graphql

/**
 * Returns every variable reference [operation] makes, paired with the referenced name.
 *
 * The operation's own references come first, in the order a depth-first walk of its subtree meets them, and the
 * references of each fragment it reaches follow, one fragment at a time. A fragment spread is therefore *not* expanded
 * where it is written: upstream collects usages per node and concatenates the operation's with each recursively
 * referenced fragment's, and `AllVariableUsesDefinedRule` reports in the order it is given.
 *
 * The references a fragment makes are covered because fragment definitions are siblings of the operation rather than
 * part of it, so the operation's own subtree cannot see them. A fragment is visited at most once and one the document
 * does not define is skipped; `FragmentCycleDetectionRule` and `FragmentSelectionExistenceRule` own those two errors.
 *
 * Arguments of **directives** count, not just field arguments: `{ name @skip(if: $flag) }` uses `$flag`. Every node
 * that can carry a directive contributes — operations, fragment definitions, fragment spreads, inline fragments and
 * fields. A spread's own directives belong to the node that writes them, so they are part of the *spreading* node's
 * references and are collected even for a fragment that was already visited.
 *
 * Variable definitions are deliberately not descended into, matching upstream: neither a default value nor a variable
 * definition's own directive argument can name a variable, because both are constant positions the parser rejects a
 * `$` in.
 */
// The spread-following work list below is the mechanism behind the transitive clause: a variable used by a fragment
// is attributed to every operation that reaches that fragment, however deeply.
// https://spec.graphql.org/draft/#sec-Language.Variables.Variable-Use-Within-Fragments
internal fun collectVariableRefs(operation: GOperationDefinition, document: GDocument): List<Pair<String, GVariableRef>> {
	val result = mutableListOf<Pair<String, GVariableRef>>()

	collectOwnVariableRefs(directives = operation.directives, selectionSet = operation.selectionSet, result = result)

	for (fragment in collectReferencedFragments(operation = operation, document = document)) {
		collectOwnVariableRefs(directives = fragment.directives, selectionSet = fragment.selectionSet, result = result)
	}

	return result
}

/**
 * Collects the variable references [directives] and [selectionSet] make into [result], in document order, without
 * following a fragment spread into its definition.
 */
private fun collectOwnVariableRefs(directives: List<GDirective>, selectionSet: GSelectionSet, result: MutableList<Pair<String, GVariableRef>>) {
	collectFromDirectives(directives, result)

	// An explicit work list rather than recursion. Selection-set nesting is bounded by the recursive-descent parser,
	// but this runs once per fragment of a chain the parser does not bound, so nothing on that path may cost a frame
	// per node — a `StackOverflowError` escapes `GDocument.validate` entirely. Last-in-first-out, with children pushed
	// in reverse, meets the selections in document order.
	val pending = ArrayDeque<GSelection>()
	pending.addAllReversed(selectionSet.selections)

	while (pending.isNotEmpty()) {
		when (val selection = pending.removeLast()) {
			is GFieldSelection -> {
				for (argument in selection.arguments) {
					collectFromValue(argument.value, result)
				}
				collectFromDirectives(selection.directives, result)

				selection.selectionSet?.let { pending.addAllReversed(it.selections) }
			}

			is GFragmentSelection ->
				collectFromDirectives(selection.directives, result)

			is GInlineFragmentSelection -> {
				collectFromDirectives(selection.directives, result)

				pending.addAllReversed(selection.selectionSet.selections)
			}
		}
	}
}

/**
 * Returns the fragments [document] defines that [operation] reaches through any chain of fragment spreads, each at most
 * once and in the order upstream's `getRecursivelyReferencedFragments` yields them.
 *
 * That order is neither the document's nor a breadth-first one: both work lists involved are last-in-first-out, so a
 * fragment reached from the *last* spread of a node precedes one reached from its first. It is observable — it is the
 * order the variable references of those fragments are reported in — which is why it is reproduced rather than replaced
 * with something tidier.
 */
internal fun collectReferencedFragments(operation: GOperationDefinition, document: GDocument): List<GFragmentDefinition> {
	val fragments = mutableListOf<GFragmentDefinition>()
	val visitedNames = mutableSetOf<String>()
	val pending = ArrayDeque<GSelectionSet>()
	pending.addLast(operation.selectionSet)

	while (pending.isNotEmpty()) {
		for (name in collectSpreadNames(pending.removeLast())) {
			if (!visitedNames.add(name)) {
				continue
			}

			val fragment = document.fragment(name) ?: continue

			fragments += fragment
			pending.addLast(fragment.selectionSet)
		}
	}

	return fragments
}

/**
 * Returns the names of the fragments spread anywhere inside [selectionSet], without crossing into a spread fragment's
 * own definition, in the order upstream's `getFragmentSpreads` yields them: the spreads written directly in a selection
 * set first, then those of its nested selection sets in reverse order.
 */
private fun collectSpreadNames(selectionSet: GSelectionSet): List<String> {
	val names = mutableListOf<String>()
	val pending = ArrayDeque<GSelectionSet>()
	pending.addLast(selectionSet)

	while (pending.isNotEmpty()) {
		for (selection in pending.removeLast().selections) {
			when (selection) {
				is GFieldSelection -> selection.selectionSet?.let { pending.addLast(it) }
				is GFragmentSelection -> names += selection.name
				is GInlineFragmentSelection -> pending.addLast(selection.selectionSet)
			}
		}
	}

	return names
}

private fun ArrayDeque<GSelection>.addAllReversed(selections: List<GSelection>) {
	for (selection in selections.asReversed()) {
		addLast(selection)
	}
}

private fun collectFromDirectives(directives: List<GDirective>, result: MutableList<Pair<String, GVariableRef>>) {
	for (directive in directives) {
		for (argument in directive.arguments) {
			collectFromValue(argument.value, result)
		}
	}
}

// Recursive, unlike the walks above: a list or object value nests only inside another one, so this descends exactly as
// deep as the literal was written and the recursive-descent parser gives out first.
private fun collectFromValue(value: GValue, result: MutableList<Pair<String, GVariableRef>>) {
	when (value) {
		is GVariableRef -> result += value.name to value
		is GListValue -> value.elements.forEach { collectFromValue(it, result) }
		is GObjectValue -> value.arguments.forEach { collectFromValue(it.value, result) }
		else -> {}
	}
}
