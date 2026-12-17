package testing

import io.fluidsonic.graphql.AllVariablesUsedRule
import kotlin.test.Test

// GraphQL Spec — All Variables Used
// https://spec.graphql.org/draft/#sec-All-Variables-Used
// https://spec.graphql.org/draft/#sec-All-Variables-Used.Explanatory-Text
class Sec5_8_4_AllVariablesUsedTests {

	@Test
	fun testAcceptsVariableUsed() {
		assertValidationRule(
			rule = ::AllVariablesUsedRule,
			errors = emptyList(),
			document = """
				|query Q(${'$'}x: String) { field(arg: ${'$'}x) }
			""",
			schema = """
				|type Query { field(arg: String): String }
			""",
		)
	}

	@Test
	fun testRejectsVariableNotUsed() {
		assertValidationRule(
			rule = ::AllVariablesUsedRule,
			errors = listOf(
				"""
				Variable '${'$'}x' is defined but never used.

				<document>:1:10
				1 | query Q(${'$'}x: String) { field }
				  |          ^
			""",
			),
			document = """
				|query Q(${'$'}x: String) { field }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	@Test
	fun testAcceptsVariableUsedInFragment() {
		assertValidationRule(
			rule = ::AllVariablesUsedRule,
			errors = emptyList(),
			document = """
				|query Q(${'$'}x: String) { ...frag }
				|fragment frag on Query { field(arg: ${'$'}x) }
			""",
			schema = """
				|type Query { field(arg: String): String }
			""",
		)
	}

	// Pins the "transitively referenced" restriction rather than merely the fragment-use allowance: the fragment
	// that uses the variable is never spread, so the variable counts as unused.
	@Test
	fun testRejectsVariableUsedOnlyInAFragmentTheOperationDoesNotSpread() {
		assertValidationRule(
			rule = ::AllVariablesUsedRule,
			errors = listOf(
				"""
					Variable '${'$'}x' is defined but never used.

					<document>:1:10
					1 | query Q(${'$'}x: String) { field }
					  |          ^
					2 | fragment unrelated on Query { field(arg: ${'$'}x) }
				""",
			),
			document = """
				|query Q(${'$'}x: String) { field }
				|fragment unrelated on Query { field(arg: ${'$'}x) }
			""",
			schema = """
				|type Query { field(arg: String): String }
			""",
		)
	}

	// Counter Example № 189.
	@Test
	fun testRejectsVariableNotUsedWithinTheSpreadFragment() {
		assertValidationRule(
			rule = ::AllVariablesUsedRule,
			errors = listOf(
				"""
					Variable '${'$'}atOtherHomes' is defined but never used.

					<document>:1:38
					1 | query variableNotUsedWithinFragment(${'$'}atOtherHomes: Boolean) {
					  |                                      ^
					2 |    dog { ...isHouseTrainedWithoutVariableFragment }
				""",
			),
			document = """
				|query variableNotUsedWithinFragment(${'$'}atOtherHomes: Boolean) {
				|   dog { ...isHouseTrainedWithoutVariableFragment }
				|}
				|fragment isHouseTrainedWithoutVariableFragment on Dog {
				|   isHouseTrained
				|}
			""",
			schema = """
				|type Dog { isHouseTrained(atOtherHomes: Boolean): Boolean }
				|type Query { dog: Dog }
			""",
		)
	}

	// Counter Example № 190 — exactly ONE error, naming `${'$'}extra` and nothing about `${'$'}atOtherHomes`.
	@Test
	fun testRejectsExtraVariableInASecondOperationSharingAFragment() {
		assertValidationRule(
			rule = ::AllVariablesUsedRule,
			errors = listOf(
				"""
					Variable '${'$'}extra' is defined but never used.

					<document>:4:50
					3 | }
					4 | query queryWithExtraVar(${'$'}atOtherHomes: Boolean, ${'$'}extra: Int) {
					  |                                                  ^
					5 |    dog { ...isHouseTrainedFragment }
				""",
			),
			document = """
				|query queryWithUsedVar(${'$'}atOtherHomes: Boolean) {
				|   dog { ...isHouseTrainedFragment }
				|}
				|query queryWithExtraVar(${'$'}atOtherHomes: Boolean, ${'$'}extra: Int) {
				|   dog { ...isHouseTrainedFragment }
				|}
				|fragment isHouseTrainedFragment on Dog {
				|   isHouseTrained(atOtherHomes: ${'$'}atOtherHomes)
				|}
			""",
			schema = """
				|type Dog { isHouseTrained(atOtherHomes: Boolean): Boolean }
				|type Query { dog: Dog }
			""",
		)
	}
}
