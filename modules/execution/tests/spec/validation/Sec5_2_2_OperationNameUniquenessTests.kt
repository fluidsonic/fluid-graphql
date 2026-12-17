package testing

import io.fluidsonic.graphql.OperationDefinitionNameExclusivityRule
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.schema
import kotlin.test.Test

// GraphQL Spec — Operation Name Uniqueness
// https://spec.graphql.org/draft/#sec-Operation-Name-Uniqueness
// https://spec.graphql.org/draft/#sec-Named-Operation-Definitions
// https://spec.graphql.org/draft/#sec-Operation-Name-Uniqueness.Formal-Specification
// https://spec.graphql.org/draft/#sec-Operation-Name-Uniqueness.Explanatory-Text
class Sec5_2_2_OperationNameUniquenessTests {

	@Test
	fun testAcceptsTwoUniqueNames() {
		assertValidationRule(
			rule = ::OperationDefinitionNameExclusivityRule,
			errors = emptyList(),
			document = """
				|query q1 { id }
				|query q2 { id }
			""",
			schema = """
				|type Query { id: ID }
			""",
		)
	}

	@Test
	fun testAcceptsSingleAnonymousOperation() {
		assertValidationRule(
			rule = ::OperationDefinitionNameExclusivityRule,
			errors = emptyList(),
			document = """
				|{ id }
			""",
			schema = """
				|type Query { id: ID }
			""",
		)
	}

	// The Formal Specification guards the whole check with "If operationName exists", so two nameless operations draw
	// no name-uniqueness error at all — `AnonymousOperationExclusivityRule` (§5.2.3.1) is what rejects that document.
	// graphql@17.0.2's `UniqueOperationNamesRule` likewise reports 0.
	// https://spec.graphql.org/draft/#sec-Operation-Name-Uniqueness.Formal-Specification
	@Test
	fun testAcceptsTwoAnonymousOperations() {
		assertValidationRule(
			rule = ::OperationDefinitionNameExclusivityRule,
			errors = emptyList(),
			document = """
				|{ id }
				|{ id }
			""",
			schema = """
				|type Query { id: ID }
			""",
		)
	}

	@Test
	fun testRejectsDuplicateNames() {
		assertValidationRule(
			rule = ::OperationDefinitionNameExclusivityRule,
			errors = listOf(
				"""
				The document must not contain multiple operations with the same name 'q'.

				<document>:1:7
				1 | query q { id }
				  |       ^
				2 | query q { id }

				<document>:2:7
				1 | query q { id }
				2 | query q { id }
				  |       ^
			""",
			),
			document = """
				|query q { id }
				|query q { id }
			""",
			schema = """
				|type Query { id: ID }
			""",
		)
	}

	@Test
	fun testRejectsThreeSameNames() {
		assertValidationRule(
			rule = ::OperationDefinitionNameExclusivityRule,
			errors = listOf(
				"""
				The document must not contain multiple operations with the same name 'q'.

				<document>:1:7
				1 | query q { id }
				  |       ^
				2 | query q { id }

				<document>:2:7
				1 | query q { id }
				2 | query q { id }
				  |       ^
				3 | query q { id }

				<document>:3:7
				2 | query q { id }
				3 | query q { id }
				  |       ^
			""",
			),
			document = """
				|query q { id }
				|query q { id }
				|query q { id }
			""",
			schema = """
				|type Query { id: ID }
			""",
		)
	}

	// Counter-example 113: the name is what must be unique, not the pair of name and operation type. Confirmed
	// against graphql@17.0.2, which reports `There can be only one operation named "GetData".` for this document
	// and nothing for the same document with two distinct names.
	@Test
	fun testRejectsSameNameWithDifferentOperationTypes() {
		assertValidationRule(
			rule = ::OperationDefinitionNameExclusivityRule,
			errors = listOf(
				"""
				The document must not contain multiple operations with the same name 'GetData'.

				<document>:1:7
				1 | query GetData { id }
				  |       ^
				2 | mutation GetData { id }

				<document>:2:10
				1 | query GetData { id }
				2 | mutation GetData { id }
				  |          ^
			""",
			),
			document = """
				|query GetData { id }
				|mutation GetData { id }
			""",
			schema = """
				|type Query { id: ID }
				|type Mutation { id: ID }
			""",
		)
	}
}
