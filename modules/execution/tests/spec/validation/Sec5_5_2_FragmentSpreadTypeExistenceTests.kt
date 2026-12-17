package testing

import io.fluidsonic.graphql.FragmentTypeConditionExistenceRule
import kotlin.test.Test

// GraphQL Spec — Fragment Spread Type Existence
// https://spec.graphql.org/draft/#sec-Fragment-Spread-Type-Existence
// https://spec.graphql.org/draft/#sec-Fragment-Spread-Type-Existence.Formal-Specification
// https://spec.graphql.org/draft/#sec-Fragment-Spread-Type-Existence.Explanatory-Text
class Sec5_5_2_FragmentSpreadTypeExistenceTests {

	@Test
	fun testAcceptsInlineFragmentOnExistingType() {
		assertValidationRule(
			rule = ::FragmentTypeConditionExistenceRule,
			errors = emptyList(),
			document = """
				|fragment inlineFragment on Dog {
				|  ... on Dog {
				|    name
				|  }
				|}
				|
				|fragment inlineFragment2 on Dog {
				|  ... @include(if: true) {
				|    name
				|  }
				|}
			""",
			schema = """
				|type Query { id: ID }
				|type Dog { name: String }
			""",
		)
	}

	// Example № 149.
	@Test
	fun testAcceptsFragmentsDefinitionOnExistingType() {
		assertValidationRule(
			rule = ::FragmentTypeConditionExistenceRule,
			errors = emptyList(),
			document = """
				|fragment correctType on Dog {
				|  name
				|}
			""",
			schema = """
				|type Query { id: ID }
				|type Dog { name: String }
			""",
		)
	}

	@Test
	fun testRejectsInlineFragmentOnNonexistentType() {
		assertValidationRule(
			rule = ::FragmentTypeConditionExistenceRule,
			errors = listOf(
				"""
					A fragment spread must be specified on a type that exist in the schema.

					<document>:2:10
					1 | fragment inlineNotExistingType on Dog {
					2 |   ... on NotInSchema {
					  |          ^
					3 |     name
				""",
			),
			document = """
				|fragment inlineNotExistingType on Dog {
				|  ... on NotInSchema {
				|    name
				|  }
				|}
			""",
			schema = """
				|type Query { id: ID }
				|type Dog { name: String }
			""",
		)
	}

	// Counter Example № 150.
	@Test
	fun testRejectsFragmentDefinitionOnNonexistentType() {
		assertValidationRule(
			rule = ::FragmentTypeConditionExistenceRule,
			errors = listOf(
				"""
					A fragment must be specified on a type that exist in the schema.

					<document>:1:31
					1 | fragment notOnExistingType on NotInSchema {
					  |                               ^
					2 |   name
				""",
			),
			document = """
				|fragment notOnExistingType on NotInSchema {
				|  name
				|}
			""",
			schema = """
				|type Query { id: ID }
				|type Dog { name: String }
			""",
		)
	}

	// An inline fragment reached inside an operation rather than inside a fragment definition — the same hook, but the
	// only shape that proves the rule does not depend on a surrounding fragment definition.
	@Test
	fun testRejectsInlineFragmentOnNonexistentTypeInsideOperation() {
		assertValidationRule(
			rule = ::FragmentTypeConditionExistenceRule,
			errors = listOf(
				"""
					A fragment spread must be specified on a type that exist in the schema.

					<document>:1:16
					1 | { dog { ... on Nope { name } } }
					  |                ^
				""",
			),
			document = """
				|{ dog { ... on Nope { name } } }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}
}
