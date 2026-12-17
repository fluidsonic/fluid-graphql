package testing

import io.fluidsonic.graphql.OperationTypeExistenceRule
import kotlin.test.Test

// GraphQL Spec — Operation Type Existence
// https://spec.graphql.org/draft/#sec-Operation-Type-Existence
// https://spec.graphql.org/draft/#sec-Operation-Type-Existence.Explanatory-Text
//
// graphql@17.0.2's `KnownOperationTypesRule` answers `The mutation operation is not supported by the schema.` at 1:1
// for Counter Example № 110, and the matching subscription message for a subscription. fluid keeps the executor's
// wording family instead; the violation, the count and the location are the same.
class Sec5_2_1_OperationTypeExistenceTests {

	// Example № 109, verbatim.
	@Test
	fun testAcceptsQueryAgainstQueryRootType() {
		assertValidationRule(
			rule = ::OperationTypeExistenceRule,
			errors = emptyList(),
			document = """
				|query helloQuery { hello }
			""",
			schema = """
				|type Query { hello: String }
			""",
		)
	}

	// Counter Example № 110, verbatim. The caret sits on the `mutation` keyword — the operation's first token.
	@Test
	fun testRejectsMutationWhenSchemaDeclaresNoMutationRootType() {
		assertValidationRule(
			rule = ::OperationTypeExistenceRule,
			errors = listOf(
				"""
				The schema does not support mutation operations.

				<document>:1:1
				1 | mutation goodbyeMutation { goodbye }
				  | ^
			""",
			),
			document = """
				|mutation goodbyeMutation { goodbye }
			""",
			schema = """
				|type Query { hello: String }
			""",
		)
	}

	// "mutation and subscription support is optional" — the ban bites for a subscription too.
	@Test
	fun testRejectsSubscriptionWhenSchemaDeclaresNoSubscriptionRootType() {
		assertValidationRule(
			rule = ::OperationTypeExistenceRule,
			errors = listOf(
				"""
				The schema does not support subscription operations.

				<document>:1:1
				1 | subscription s { hello }
				  | ^
			""",
			),
			document = """
				|subscription s { hello }
			""",
			schema = """
				|type Query { hello: String }
			""",
		)
	}

	// … and the other direction: declaring the root type is what makes the same operation legal.
	@Test
	fun testAcceptsMutationWhenSchemaDeclaresMutationRootType() {
		assertValidationRule(
			rule = ::OperationTypeExistenceRule,
			errors = emptyList(),
			document = """
				|mutation goodbyeMutation { goodbye }
			""",
			schema = """
				|type Query { hello: String }
				|type Mutation { goodbye: String }
			""",
		)
	}

	// "For each operation definition" — one error per offending operation, not one per document.
	@Test
	fun testReportsOnePerOffendingOperation() {
		assertValidationRule(
			rule = ::OperationTypeExistenceRule,
			errors = listOf(
				"""
				The schema does not support mutation operations.

				<document>:1:1
				1 | mutation a { x }
				  | ^
				2 | subscription b { y }
			""",
				"""
				The schema does not support subscription operations.

				<document>:2:1
				1 | mutation a { x }
				2 | subscription b { y }
				  | ^
			""",
			),
			document = """
				|mutation a { x }
				|subscription b { y }
			""",
			schema = """
				|type Query { hello: String }
			""",
		)
	}
}
