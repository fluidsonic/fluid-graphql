package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Single-Root-Field
// https://spec.graphql.org/draft/#sec-Single-Root-Field.Formal-Specification
// https://spec.graphql.org/draft/#sec-Subscription-Operation-Definitions
internal class SubscriptionRootFieldExclusivityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onOperationDefinition(definition: GOperationDefinition, visit: GValidationVisit) {
		if (definition.type != GOperationType.subscription) {
			return
		}

		val rootSelections = collectRootSelections(definition.selectionSet, context.document)

		// `CollectSubscriptionFields()` bans both directives on every selection of the root selection set, so that the
		// single-root-field property stays decidable without runtime variables. A conditional selection makes the field
		// count unknowable, which is why this replaces the count error below rather than joining it — matching upstream.
		// https://spec.graphql.org/draft/#CollectSubscriptionFields()
		if (rootSelections.conditionalDirectives.isNotEmpty()) {
			context.reportError(
				message = "Subscription operations must not provide the '@skip' or '@include' directive on a root selection.",
				nodes = rootSelections.conditionalDirectives,
			)

			return
		}

		val fields = rootSelections.fields

		// Whether the single entry is an introspection field is a property of the field itself, so the *name* is
		// tested rather than the response key the map is keyed by — an alias must neither hide `__typename` nor
		// make an ordinary field look introspective.
		//
		// Only *more* than one entry is a violation here. The specification's "exactly one entry" also excludes zero,
		// but a root selection set that collects nothing consists entirely of fragments that another rule already
		// rejects — a missing one, a self-spreading cycle, or one whose type condition cannot apply — so counting zero
		// as a violation would only add a second, location-less error. Upstream checks `> 1` for the same reason.
		val onlyField = fields.values.singleOrNull()?.first()
		if (fields.size > 1 || onlyField?.name?.startsWith("__") == true) {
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
	private fun collectRootSelections(selectionSet: GSelectionSet, document: GDocument): RootSelections {
		val collected = RootSelections()
		val visitedFragments = mutableSetOf<String>()
		val pending = ArrayDeque<GSelection>()
		pending.addAllReversed(selectionSet)

		while (pending.isNotEmpty()) {
			val selection = pending.removeLast()
			collected.collectConditionalDirectivesOf(selection)

			when (selection) {
				is GFieldSelection ->
					collected.fields.getOrPut(selection.alias ?: selection.name, ::mutableListOf).add(selection)

				is GFragmentSelection ->
					pending.expand(selection = selection, document = document, visitedFragments = visitedFragments)

				is GInlineFragmentSelection ->
					if (typeConditionApplies(selection.typeCondition)) {
						pending.addAllReversed(selection.selectionSet)
					}
			}
		}

		return collected
	}

	// A fragment already expanded contributes nothing new, and one the document does not define cannot be expanded at
	// all — `FragmentSelectionExistenceRule` owns that error.
	private fun ArrayDeque<GSelection>.expand(selection: GFragmentSelection, document: GDocument, visitedFragments: MutableSet<String>) {
		if (!visitedFragments.add(selection.name)) {
			return
		}

		val fragment = document.fragment(selection.name)
		if (fragment !== null && typeConditionApplies(fragment.typeCondition)) {
			addAllReversed(fragment.selectionSet)
		}
	}

	/**
	 * Returns whether a fragment carrying [typeCondition] can apply to the schema's subscription root type.
	 *
	 * A fragment that cannot contributes no root selections at all, so its fields never count towards the single-root
	 * -field rule. Note that the fragment's *own* `@skip`/`@include` is still collected: the ban is on the selection
	 * this walk met, and only the selections *inside* a non-applying fragment go unseen — the same split upstream's
	 * `collectFields` makes.
	 *
	 * The predicate is the possible-types intersection `FragmentSelectionPossibilityRule` decides applicability with,
	 * so the two rules cannot disagree.
	 *
	 * @see <a href="https://spec.graphql.org/draft/#DoesFragmentTypeApply()">GraphQL specification: DoesFragmentTypeApply()</a>
	 */
	private fun typeConditionApplies(typeCondition: GNamedTypeRef?): Boolean = when (typeCondition) {
		null -> true // An inline fragment without a type condition always applies.
		else -> {
			val rootType = context.schema.subscriptionType
			val conditionType = context.schema.resolveType(typeCondition) as? GCompositeType

			rootType !== null && conditionType !== null && rootType in context.schema.getPossibleTypes(conditionType)
		}
	}

	private fun ArrayDeque<GSelection>.addAllReversed(selectionSet: GSelectionSet) {
		for (selection in selectionSet.selections.asReversed()) {
			addLast(selection)
		}
	}

	/**
	 * What one walk of a subscription's root selection set yields: its fields, keyed by response name, and every
	 * `@skip` or `@include` the walk met on the way.
	 *
	 * A selection reached through a fragment counts as a root selection; one nested inside a field's own selection
	 * set does not, and the walk never descends into those.
	 */
	private class RootSelections {

		val conditionalDirectives: MutableList<GDirective> = mutableListOf()
		val fields: MutableMap<String, MutableList<GFieldSelection>> = mutableMapOf()

		fun collectConditionalDirectivesOf(selection: GSelection) {
			for (directive in selection.directives) {
				if (directive.name == GLanguage.defaultSkipDirective.name || directive.name == GLanguage.defaultIncludeDirective.name) {
					conditionalDirectives += directive
				}
			}
		}
	}
}
