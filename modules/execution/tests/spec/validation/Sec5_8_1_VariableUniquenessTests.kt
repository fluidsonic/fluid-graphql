package testing

import io.fluidsonic.graphql.VariableDefinitionNameExclusivityRule
import kotlin.test.Test

// GraphQL Spec — Variable Uniqueness
// https://spec.graphql.org/draft/#sec-Variable-Uniqueness
// https://spec.graphql.org/draft/#sec-Variable-Uniqueness.Explanatory-Text
class Sec5_8_1_VariableUniquenessTests {

	@Test
	fun testAcceptsUniqueVariables() {
		assertValidationRule(
			rule = ::VariableDefinitionNameExclusivityRule,
			errors = emptyList(),
			document = """
				|query Q(${'$'}a: Int, ${'$'}b: String) { id }
			""",
			schema = """
				|type Query { id: ID }
			""",
		)
	}

	@Test
	fun testRejectsDuplicateVariables() {
		assertValidationRule(
			rule = ::VariableDefinitionNameExclusivityRule,
			errors = listOf(
				"""
				Operation 'Q' must not contain multiple variables with the same name '${'$'}a'.

				<document>:1:10
				1 | query Q(${'$'}a: Int, ${'$'}a: String) { id }
				  |          ^

				<document>:1:19
				1 | query Q(${'$'}a: Int, ${'$'}a: String) { id }
				  |                   ^
			""",
			),
			document = """
				|query Q(${'$'}a: Int, ${'$'}a: String) { id }
			""",
			schema = """
				|type Query { id: ID }
			""",
		)
	}

	@Test
	fun testAcceptsUniqueAcrossOperations() {
		assertValidationRule(
			rule = ::VariableDefinitionNameExclusivityRule,
			errors = emptyList(),
			document = """
				|query Q1(${'$'}a: Int) { id }
				|query Q2(${'$'}a: Int) { id }
			""",
			schema = """
				|type Query { id: ID }
			""",
		)
	}

	// Counter Example № 175 — the Explanatory Text's "invalid even if the type of the duplicate variable is the
	// same" clause. `testRejectsDuplicateVariables` uses two different types and so does not pin it.
	@Test
	fun testRejectsDuplicateVariablesOfSameType() {
		assertValidationRule(
			rule = ::VariableDefinitionNameExclusivityRule,
			errors = listOf(
				"""
					Operation 'houseTrainedQuery' must not contain multiple variables with the same name '${'$'}atOtherHomes'.

					<document>:1:26
					1 | query houseTrainedQuery(${'$'}atOtherHomes: Boolean, ${'$'}atOtherHomes: Boolean) {
					  |                          ^
					2 |    dog { isHouseTrained(atOtherHomes: ${'$'}atOtherHomes) }

					<document>:1:50
					1 | query houseTrainedQuery(${'$'}atOtherHomes: Boolean, ${'$'}atOtherHomes: Boolean) {
					  |                                                  ^
					2 |    dog { isHouseTrained(atOtherHomes: ${'$'}atOtherHomes) }
				""",
			),
			document = """
				|query houseTrainedQuery(${'$'}atOtherHomes: Boolean, ${'$'}atOtherHomes: Boolean) {
				|   dog { isHouseTrained(atOtherHomes: ${'$'}atOtherHomes) }
				|}
			""",
			schema = """
				|type Dog { isHouseTrained(atOtherHomes: Boolean): Boolean }
				|type Query { dog: Dog }
			""",
		)
	}

	// Example № 176's motivating shape: two operations each declare `${'$'}atOtherHomes` and both spread the one
	// fragment that uses it. Uniqueness is per operation, so nothing is reported.
	@Test
	fun testAcceptsSameVariableNameInTwoOperationsSharingAFragment() {
		assertValidationRule(
			rule = ::VariableDefinitionNameExclusivityRule,
			errors = emptyList(),
			document = """
				|query A(${'$'}atOtherHomes: Boolean) { ...HouseTrainedFragment }
				|query B(${'$'}atOtherHomes: Boolean) { ...HouseTrainedFragment }
				|fragment HouseTrainedFragment on Query {
				|   dog { isHouseTrained(atOtherHomes: ${'$'}atOtherHomes) }
				|}
			""",
			schema = """
				|type Dog { isHouseTrained(atOtherHomes: Boolean): Boolean }
				|type Query { dog: Dog }
			""",
		)
	}
}
