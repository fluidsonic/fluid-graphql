package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Fragment-Spreads-Must-Not-Form-Cycles
// `visitedFragments` and `pathIndexByName` are keyed by fragment NAME rather than by spread identity, matching
// graphql-js' `spreadPathIndexByName` — which is why reconvergence on a fragment already off the current path is not
// a cycle.
// https://spec.graphql.org/draft/#sec-Fragment-Spreads-Must-Not-Form-Cycles.Formal-Specification
internal class FragmentCycleDetectionRule(context: GValidationContext) : ValidationRule(context) {

	private val path: MutableList<GFragmentSelection> = mutableListOf()
	private val pathIndexByName: MutableMap<String, Int> = mutableMapOf()
	private val visitedFragments: MutableSet<String> = mutableSetOf()

	override fun onFragmentDefinition(definition: GFragmentDefinition, visit: GValidationVisit) {
		reportCycles(definition = definition)
	}

	/**
	 * Reports every cycle reachable from [definition], naming the spreads that close it.
	 *
	 * The work-list loop below IS the specification's `DetectFragmentCycles` recursion, and `onFragmentDefinition`
	 * runs it once per fragment definition rather than only for those an operation reaches.
	 * https://spec.graphql.org/draft/#DetectFragmentCycles()
	 *
	 * Driven by an explicit work list rather than by recursion. Selection-set nesting is bounded by the
	 * recursive-descent parser, but a fragment spread leads to another fragment definition, which is *not* nested
	 * inside this one: a chain of N fragments spreading one another has a parse nesting of 1, so recursing per spread
	 * would be bounded by the stack instead — and a `StackOverflowError` escapes `GDocument.validate` entirely.
	 *
	 * The `Leave…` steps are what keep [path] and [pathIndexByName] describing the current path exactly as the nested
	 * calls did: each is pushed below the steps for the subtree it closes, so it runs once that subtree is done.
	 */
	private fun reportCycles(definition: GFragmentDefinition) {
		val pending = ArrayDeque<Step>()
		pending.addLast(Step.EnterDefinition(definition = definition))

		while (pending.isNotEmpty()) {
			when (val step = pending.removeLast()) {
				is Step.LeaveDefinition -> pathIndexByName.remove(step.name)
				is Step.LeaveSpread -> path.removeAt(path.size - 1)
				is Step.EnterDefinition -> enterDefinition(definition = step.definition, pending = pending)
				is Step.EnterSpread -> enterSpread(spread = step.spread, pending = pending)
			}
		}
	}

	private fun enterDefinition(definition: GFragmentDefinition, pending: ArrayDeque<Step>) {
		if (!visitedFragments.add(definition.name)) {
			return
		}

		val childSelections = definition.selectionSet.findImmediateFragmentSelections()
		if (childSelections.isEmpty()) {
			return
		}

		pathIndexByName[definition.name] = path.size

		pending.addLast(Step.LeaveDefinition(name = definition.name))

		// Reversed so that the spreads are entered in document order once popped, each with its own `LeaveSpread`
		// underneath it.
		for (child in childSelections.asReversed()) {
			pending.addLast(Step.LeaveSpread)
			pending.addLast(Step.EnterSpread(spread = child))
		}
	}

	private fun enterSpread(spread: GFragmentSelection, pending: ArrayDeque<Step>) {
		path += spread

		val cycleIndex = pathIndexByName[spread.name]
		if (cycleIndex === null) {
			context.document.fragment(spread.name)?.let { pending.addLast(Step.EnterDefinition(definition = it)) }

			return
		}

		val cyclePath = path.drop(cycleIndex).map { it.nameNode }
		val cycleText = cyclePath
			.dropLast(1)
			.ifEmpty { null }
			?.joinToString(separator = "' -> '") { it.value }
			?.let { " through '$it'" }
			.orEmpty()

		context.reportError(
			message = "Fragment '${spread.name}' cannot recursively reference itself$cycleText.",
			nodes = cyclePath,
		)
	}

	private sealed interface Step {

		class EnterDefinition(val definition: GFragmentDefinition) : Step

		class EnterSpread(val spread: GFragmentSelection) : Step

		class LeaveDefinition(val name: String) : Step

		data object LeaveSpread : Step
	}

	private fun GSelectionSet.findImmediateFragmentSelections(target: MutableList<GFragmentSelection> = mutableListOf()): List<GFragmentSelection> {
		for (selection in selections) {
			when (selection) {
				is GFieldSelection -> selection.selectionSet?.findImmediateFragmentSelections(target = target)
				is GFragmentSelection -> target += selection
				is GInlineFragmentSelection -> selection.selectionSet.findImmediateFragmentSelections(target = target)
			}
		}

		return target
	}
}
