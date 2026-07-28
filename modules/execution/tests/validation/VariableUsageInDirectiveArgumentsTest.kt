package testing

import io.fluidsonic.graphql.AllVariablesUsedRule
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GValidationRule
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals

// A variable used *only* in a directive argument used to be invisible to both variable-usage rules, because the
// collector walked field arguments and nothing else. That made `AllVariablesUsedRule` reject valid documents and
// `AllVariableUsesDefinedRule` miss undefined variables — both spec violations. Upstream collects usages by visiting
// the whole operation and fragment AST, so every node that can carry a directive contributes; the pairs of tests below
// cover each such node from both directions.
// https://spec.graphql.org/draft/#sec-All-Variables-Used
// https://spec.graphql.org/draft/#sec-All-Variable-Uses-Defined
class VariableUsageInDirectiveArgumentsTest {

	@Test
	fun testCountsFieldDirectiveArgumentAsAUse() {
		assertValidationRule(rule = ::AllVariablesUsedRule, errors = emptyList(), document = usedOnField, schema = schema)
	}

	@Test
	fun testCountsFragmentDefinitionDirectiveArgumentAsAUse() {
		assertValidationRule(rule = ::AllVariablesUsedRule, errors = emptyList(), document = usedOnFragmentDefinition, schema = schema)
	}

	@Test
	fun testCountsFragmentSpreadDirectiveArgumentAsAUse() {
		assertValidationRule(rule = ::AllVariablesUsedRule, errors = emptyList(), document = usedOnFragmentSpread, schema = schema)
	}

	@Test
	fun testCountsInlineFragmentDirectiveArgumentAsAUse() {
		assertValidationRule(rule = ::AllVariablesUsedRule, errors = emptyList(), document = usedOnInlineFragment, schema = schema)
	}

	@Test
	fun testCountsOperationDirectiveArgumentAsAUse() {
		assertValidationRule(rule = ::AllVariablesUsedRule, errors = emptyList(), document = usedOnOperation, schema = schema)
	}

	@Test
	fun testCountsDirectiveArgumentNestedInAListOrObjectValueAsAUse() {
		assertValidationRule(rule = ::AllVariablesUsedRule, errors = emptyList(), document = usedInsideListValue, schema = schema)
		assertValidationRule(rule = ::AllVariablesUsedRule, errors = emptyList(), document = usedInsideObjectValue, schema = schema)
	}

	@Test
	fun testReportsUndefinedVariableInFieldDirectiveArgument() {
		assertUndefinedVariableIsReported(document = undefinedOnField)
	}

	@Test
	fun testReportsUndefinedVariableInFragmentDefinitionDirectiveArgument() {
		assertUndefinedVariableIsReported(document = undefinedOnFragmentDefinition)
	}

	@Test
	fun testReportsUndefinedVariableInFragmentSpreadDirectiveArgument() {
		assertUndefinedVariableIsReported(document = undefinedOnFragmentSpread)
	}

	@Test
	fun testReportsUndefinedVariableInInlineFragmentDirectiveArgument() {
		assertUndefinedVariableIsReported(document = undefinedOnInlineFragment)
	}

	@Test
	fun testReportsUndefinedVariableInOperationDirectiveArgument() {
		assertUndefinedVariableIsReported(document = undefinedOnOperation)
	}

	@Test
	fun testReportsUndefinedVariableNestedInAListOrObjectValueOfADirectiveArgument() {
		assertUndefinedVariableIsReported(document = undefinedInsideListValue)
		assertUndefinedVariableIsReported(document = undefinedInsideObjectValue)
	}

	// Upstream does not expand a fragment spread where it is written. It collects the operation's own usages first —
	// spread directives included, since those belong to the operation's own subtree — and appends each recursively
	// referenced fragment's usages afterwards. `AllVariableUsesDefinedRule` reports in that sequence, so the order is
	// observable. Verified by executing graphql@17.0.2 with `NoUndefinedVariablesRule`.
	// https://spec.graphql.org/draft/#sec-All-Variable-Uses-Defined
	@Test
	fun testCollectsTheOperationsOwnUsagesBeforeAnyFragmentsThatItReferences() {
		assertUndefinedVariablesAreReportedInOrder(
			document = spreadsInterleavedWithOwnUsages,
			names = listOf("u1", "u2", "u3", "u4", "u5", "u6", "u7"),
		)
	}

	// The fragments themselves are ordered by a last-in-first-out work list over the spreads each one makes, which is
	// why the second branch's nested fragment precedes the first branch's. Both orders below come out of the same
	// upstream traversal and neither is document order, so they pin the work list rather than a coincidence of it.
	@Test
	fun testOrdersReferencedFragmentsByUpstreamsWorkList() {
		assertUndefinedVariablesAreReportedInOrder(document = diamondOfFragments, names = listOf("z1", "z2", "z0"))
		assertUndefinedVariablesAreReportedInOrder(document = twoBranchesOfFragments, names = listOf("a1", "b1", "d1", "c1"))
	}

	private fun assertUndefinedVariablesAreReportedInOrder(document: String, names: List<String>) {
		val errors = GDocument.parse(document.trimMargin()).valueOrThrow()
			.validate(
				GSchema.parse(orderingSchema.trimMargin()).valueOrThrow(),
				rules = listOf(GValidationRule.allVariableUsesDefined),
			)

		assertEquals(actual = errors.map { it.message }, expected = names.map { "Variable '\$$it' is not defined." })
	}

	// Only the messages are asserted, not the rendered location blocks: what is at stake here is *whether* the usage is
	// seen at all, and `Sec5_8_3_AllVariableUsesDefinedTests` already pins how one is rendered.
	private fun assertUndefinedVariableIsReported(document: String) {
		val errors = GDocument.parse(document.trimMargin()).valueOrThrow()
			.validate(
				GSchema.parse(schema.trimMargin()).valueOrThrow(),
				rules = listOf(GValidationRule.allVariableUsesDefined),
			)

		assertEquals(actual = errors.map { it.message }, expected = listOf("Variable '\$undefined' is not defined."))
	}

	private companion object {

		const val schema = """
			|directive @onQuery(if: Boolean) on QUERY
			|directive @onFragmentDefinition(if: Boolean) on FRAGMENT_DEFINITION
			|directive @onFragmentSpread(if: Boolean) on FRAGMENT_SPREAD
			|directive @onInlineFragment(if: Boolean) on INLINE_FRAGMENT
			|directive @onFieldWithList(values: [Boolean]) on FIELD
			|directive @onFieldWithObject(value: In) on FIELD
			|
			|input In { flag: Boolean }
			|
			|type Query { name: String }
		"""

		const val usedOnField = """
			|query Q(${'$'}flag: Boolean!) { name @skip(if: ${'$'}flag) }
		"""

		const val usedOnOperation = """
			|query Q(${'$'}flag: Boolean) @onQuery(if: ${'$'}flag) { name }
		"""

		const val usedOnFragmentDefinition = """
			|query Q(${'$'}flag: Boolean) { ...f }
			|fragment f on Query @onFragmentDefinition(if: ${'$'}flag) { name }
		"""

		const val usedOnFragmentSpread = """
			|query Q(${'$'}flag: Boolean) { ...f @onFragmentSpread(if: ${'$'}flag) }
			|fragment f on Query { name }
		"""

		const val usedOnInlineFragment = """
			|query Q(${'$'}flag: Boolean) { ... on Query @onInlineFragment(if: ${'$'}flag) { name } }
		"""

		const val usedInsideListValue = """
			|query Q(${'$'}flag: Boolean) { name @onFieldWithList(values: [${'$'}flag]) }
		"""

		const val usedInsideObjectValue = """
			|query Q(${'$'}flag: Boolean) { name @onFieldWithObject(value: { flag: ${'$'}flag }) }
		"""

		const val undefinedOnField = """
			|query Q { name @skip(if: ${'$'}undefined) }
		"""

		const val undefinedOnOperation = """
			|query Q @onQuery(if: ${'$'}undefined) { name }
		"""

		const val undefinedOnFragmentDefinition = """
			|query Q { ...f }
			|fragment f on Query @onFragmentDefinition(if: ${'$'}undefined) { name }
		"""

		const val undefinedOnFragmentSpread = """
			|query Q { ...f @onFragmentSpread(if: ${'$'}undefined) }
			|fragment f on Query { name }
		"""

		const val undefinedOnInlineFragment = """
			|query Q { ... on Query @onInlineFragment(if: ${'$'}undefined) { name } }
		"""

		const val undefinedInsideListValue = """
			|query Q { name @onFieldWithList(values: [${'$'}undefined]) }
		"""

		const val undefinedInsideObjectValue = """
			|query Q { name @onFieldWithObject(value: { flag: ${'$'}undefined }) }
		"""

		// A separate schema from the one above only because the ordering documents need a nested object type to put a
		// usage below a field selection.
		const val orderingSchema = """
			|directive @onQuery(if: Boolean) on QUERY
			|directive @onFragmentDefinition(if: Boolean) on FRAGMENT_DEFINITION
			|directive @onFragmentSpread(if: Boolean) on FRAGMENT_SPREAD
			|directive @onInlineFragment(if: Boolean) on INLINE_FRAGMENT
			|
			|type Nested { deep(arg: Boolean): String }
			|
			|type Query { name: String nested: Nested }
		"""

		const val spreadsInterleavedWithOwnUsages = """
			|query Q @onQuery(if: ${'$'}u1) {
			|  ...f @onFragmentSpread(if: ${'$'}u2)
			|  ... on Query @onInlineFragment(if: ${'$'}u3) { name @skip(if: ${'$'}u4) }
			|  ...f @onFragmentSpread(if: ${'$'}u5)
			|}
			|fragment f on Query @onFragmentDefinition(if: ${'$'}u6) { nested { deep(arg: ${'$'}u7) } }
		"""

		const val diamondOfFragments = """
			|query Q { ...f1 ...f2 }
			|fragment f1 on Query { name @skip(if: ${'$'}z1) ...f3 }
			|fragment f2 on Query { name @skip(if: ${'$'}z2) ...f3 }
			|fragment f3 on Query { name @skip(if: ${'$'}z0) }
		"""

		const val twoBranchesOfFragments = """
			|query Q { ...fa ...fb }
			|fragment fa on Query { name @skip(if: ${'$'}a1) ...fc }
			|fragment fb on Query { name @skip(if: ${'$'}b1) ...fd }
			|fragment fc on Query { name @skip(if: ${'$'}c1) }
			|fragment fd on Query { name @skip(if: ${'$'}d1) }
		"""
	}
}
