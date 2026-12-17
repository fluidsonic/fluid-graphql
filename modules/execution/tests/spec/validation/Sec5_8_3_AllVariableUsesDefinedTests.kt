package testing

import io.fluidsonic.graphql.AllVariableUsesDefinedRule
import kotlin.test.Test

// GraphQL Spec — All Variable Uses Defined
// https://spec.graphql.org/draft/#sec-All-Variable-Uses-Defined
// https://spec.graphql.org/draft/#sec-All-Variable-Uses-Defined.Explanatory-Text
// §2's statement of the same requirement — a fragment may use a variable only if every operation that transitively
// includes it defines that variable — is what §5.8.3 enforces.
// https://spec.graphql.org/draft/#sec-Language.Variables.Variable-Use-Within-Fragments
class Sec5_8_3_AllVariableUsesDefinedTests {

	@Test
	fun testAcceptsVariableUsedAfterDefined() {
		assertValidationRule(
			rule = ::AllVariableUsesDefinedRule,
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
	fun testRejectsUndefinedVariableUsed() {
		assertValidationRule(
			rule = ::AllVariableUsesDefinedRule,
			errors = listOf(
				"""
				Variable '${'$'}x' is not defined.

				<document>:1:22
				1 | query Q { field(arg: ${'$'}x) }
				  |                      ^
			""",
			),
			document = """
				|query Q { field(arg: ${'$'}x) }
			""",
			schema = """
				|type Query { field(arg: String): String }
			""",
		)
	}

	@Test
	fun testAcceptsVariableInFragmentWhereDefinedInOperation() {
		assertValidationRule(
			rule = ::AllVariableUsesDefinedRule,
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

	// Variable scope is the operation, not the document: `B` does not inherit `A`'s definitions.
	@Test
	fun testRejectsVariableDefinedByAnotherOperation() {
		assertValidationRule(
			rule = ::AllVariableUsesDefinedRule,
			errors = listOf(
				"""
					Variable '${'$'}x' is not defined.

					<document>:2:22
					1 | query A(${'$'}x: String) { field(arg: ${'$'}x) }
					2 | query B { field(arg: ${'$'}x) }
					  |                      ^
				""",
			),
			document = """
				|query A(${'$'}x: String) { field(arg: ${'$'}x) }
				|query B { field(arg: ${'$'}x) }
			""",
			schema = """
				|type Query { field(arg: String): String }
			""",
		)
	}

	// Counter Example № 183.
	@Test
	fun testRejectsUndefinedVariableUsedInSingleFragment() {
		assertValidationRule(
			rule = ::AllVariableUsesDefinedRule,
			errors = listOf(
				"""
					Variable '${'$'}atOtherHomes' is not defined.

					<document>:5:33
					4 | fragment isHouseTrainedFragment on Dog {
					5 |    isHouseTrained(atOtherHomes: ${'$'}atOtherHomes)
					  |                                 ^
					6 | }
				""",
			),
			document = """
				|query variableIsNotDefinedUsedInSingleFragment {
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

	// Counter Example № 184 — the transitive clause, "or a fragment transitively included by that operation".
	@Test
	fun testRejectsUndefinedVariableUsedInNestedFragment() {
		assertValidationRule(
			rule = ::AllVariableUsesDefinedRule,
			errors = listOf(
				"""
					Variable '${'$'}atOtherHomes' is not defined.

					<document>:8:33
					7 | fragment isHouseTrainedFragment on Dog {
					8 |    isHouseTrained(atOtherHomes: ${'$'}atOtherHomes)
					  |                                 ^
					9 | }
				""",
			),
			document = """
				|query variableIsNotDefinedUsedInNestedFragment {
				|   dog { ...outerHouseTrainedFragment }
				|}
				|fragment outerHouseTrainedFragment on Dog {
				|   ...isHouseTrainedFragment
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

	// Example № 185.
	@Test
	fun testAcceptsFragmentUsedByTwoOperationsThatBothDefineTheVariable() {
		assertValidationRule(
			rule = ::AllVariableUsesDefinedRule,
			errors = emptyList(),
			document = """
				|query houseTrainedQueryOne(${'$'}atOtherHomes: Boolean) {
				|   dog { ...isHouseTrainedFragment }
				|}
				|query houseTrainedQueryTwo(${'$'}atOtherHomes: Boolean) {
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

	// Counter Example № 186 — exactly ONE error, raised for `houseTrainedQueryTwoNotDefined` only. A second would
	// mean the per-operation reset leaked.
	@Test
	fun testRejectsFragmentUsedByAnOperationThatDoesNotDefineTheVariable() {
		assertValidationRule(
			rule = ::AllVariableUsesDefinedRule,
			errors = listOf(
				"""
					Variable '${'$'}atOtherHomes' is not defined.

					<document>:8:33
					7 | fragment isHouseTrainedFragment on Dog {
					8 |    isHouseTrained(atOtherHomes: ${'$'}atOtherHomes)
					  |                                 ^
					9 | }
				""",
			),
			document = """
				|query houseTrainedQueryOne(${'$'}atOtherHomes: Boolean) {
				|   dog { ...isHouseTrainedFragment }
				|}
				|query houseTrainedQueryTwoNotDefined {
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

	// A document declaring one fragment name twice is invalid under §5.5.1.1, but which of the two a *later* variable
	// error is computed from is still observable. `GDocument.fragment` answers the last declaration, as upstream's
	// `getFragment` does, so the usage inside the shadowing fragment is the one checked.
	// https://spec.graphql.org/draft/#sec-Fragment-Name-Uniqueness
	@Test
	fun testChecksTheLastDeclarationOfAShadowedFragmentName() {
		assertValidationRule(
			rule = ::AllVariableUsesDefinedRule,
			errors = listOf(
				"""
					Variable '${'$'}y' is not defined.

					<document>:3:34
					2 | fragment F on Query { field }
					3 | fragment F on Query { field(arg: ${'$'}y) }
					  |                                  ^
				""",
			),
			document = """
				|query Q(${'$'}x: String) { ...F }
				|fragment F on Query { field }
				|fragment F on Query { field(arg: ${'$'}y) }
			""",
			schema = """
				|type Query { field(arg: String): String }
			""",
		)
	}

	// The mirror image: the shadowed *first* declaration's usage must not be reported.
	@Test
	fun testIgnoresTheShadowedDeclarationOfAFragmentName() {
		assertValidationRule(
			rule = ::AllVariableUsesDefinedRule,
			errors = emptyList(),
			document = """
				|query Q(${'$'}x: String) { ...F }
				|fragment F on Query { field(arg: ${'$'}y) }
				|fragment F on Query { field }
			""",
			schema = """
				|type Query { field(arg: String): String }
			""",
		)
	}
}
