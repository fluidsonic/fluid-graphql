package testing

import io.fluidsonic.graphql.AnonymousOperationExclusivityRule
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.schema
import kotlin.test.Test

// GraphQL Spec — Lone Anonymous Operation
// https://spec.graphql.org/draft/#sec-Lone-Anonymous-Operation
// https://spec.graphql.org/draft/#sec-Lone-Anonymous-Operation.Formal-Specification
// https://spec.graphql.org/draft/#sec-Lone-Anonymous-Operation.Explanatory-Text
class Sec5_2_3_LoneAnonymousOperationTests {

	@Test
	fun testAcceptsZeroOperations() {
		assertValidationRule(
			rule = ::AnonymousOperationExclusivityRule,
			errors = emptyList(),
			document = """
				|fragment f on Query { id }
			""",
			schema = """
				|type Query { id: ID }
			""",
		)
	}

	@Test
	fun testAcceptsOneAnonymousOperation() {
		assertValidationRule(
			rule = ::AnonymousOperationExclusivityRule,
			errors = emptyList(),
			document = """
				|{ id }
			""",
			schema = """
				|type Query { id: ID }
			""",
		)
	}

	@Test
	fun testAcceptsTwoNamedOperations() {
		assertValidationRule(
			rule = ::AnonymousOperationExclusivityRule,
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

	// The Formal Specification keys on operations *without a name*, not on the query shorthand the Explanatory Text
	// happens to illustrate it with: a lone anonymous mutation is fine, and an anonymous mutation beside a named query
	// is not. graphql@17.0.2 agrees on both — 0 errors and 1 error at 1:1.
	// https://spec.graphql.org/draft/#sec-Lone-Anonymous-Operation.Formal-Specification
	@Test
	fun testAcceptsAnonymousNonQueryOperationAlone() {
		assertValidationRule(
			rule = ::AnonymousOperationExclusivityRule,
			errors = emptyList(),
			document = """
				|mutation { id }
			""",
			schema = """
				|type Query { id: ID }
				|type Mutation { id: ID }
			""",
		)
	}

	// https://spec.graphql.org/draft/#sec-Lone-Anonymous-Operation.Formal-Specification
	@Test
	fun testRejectsAnonymousMutationWithNamedQuery() {
		assertValidationRule(
			rule = ::AnonymousOperationExclusivityRule,
			errors = listOf(
				"""
				The document must not contain more than one operation if it contains an anonymous operation.

				<document>:1:1
				1 | mutation { id }
				  | ^
				2 | query Q { id }
			""",
			),
			document = """
				|mutation { id }
				|query Q { id }
			""",
			schema = """
				|type Query { id: ID }
				|type Mutation { id: ID }
			""",
		)
	}

	@Test
	fun testRejectsAnonymousWithNamed() {
		assertValidationRule(
			rule = ::AnonymousOperationExclusivityRule,
			errors = listOf(
				"""
				The document must not contain more than one operation if it contains an anonymous operation.

				<document>:1:1
				1 | { id }
				  | ^
				2 | query Q { id }
			""",
			),
			document = """
				|{ id }
				|query Q { id }
			""",
			schema = """
				|type Query { id: ID }
			""",
		)
	}

	@Test
	fun testRejectsTwoAnonymousOperations() {
		assertValidationRule(
			rule = ::AnonymousOperationExclusivityRule,
			errors = listOf(
				"""
				The document must not contain more than one operation if it contains an anonymous operation.

				<document>:1:1
				1 | { id }
				  | ^
				2 | { id }

				<document>:2:1
				1 | { id }
				2 | { id }
				  | ^
			""",
			),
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
	fun testRejectsMixedAnonymousAndNamed() {
		assertValidationRule(
			rule = ::AnonymousOperationExclusivityRule,
			errors = listOf(
				"""
				The document must not contain more than one operation if it contains an anonymous operation.

				<document>:1:1
				1 | { id }
				  | ^
				2 | query q1 { id }
			""",
			),
			document = """
				|{ id }
				|query q1 { id }
				|query q2 { id }
			""",
			schema = """
				|type Query { id: ID }
			""",
		)
	}
}
