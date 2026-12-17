package testing

import io.fluidsonic.graphql.FragmentTypeConditionValidityRule
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.schema
import kotlin.test.Test

// GraphQL Spec — Fragments on Object, Interface or Union Types
// https://spec.graphql.org/draft/#sec-Fragments-on-Object-Interface-or-Union-Types
// https://spec.graphql.org/draft/#sec-Fragments-on-Object-Interface-or-Union-Types.Formal-Specification
// https://spec.graphql.org/draft/#sec-Fragments-on-Object-Interface-or-Union-Types.Explanatory-Text
class Sec5_5_3_FragmentsOnCompositeTypesTests {

	@Test
	fun testAcceptsFragmentOnObject() {
		assertValidationRule(
			rule = ::FragmentTypeConditionValidityRule,
			errors = emptyList(),
			document = """
				|fragment f on Dog { name }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	@Test
	fun testAcceptsFragmentOnInterface() {
		assertValidationRule(
			rule = ::FragmentTypeConditionValidityRule,
			errors = emptyList(),
			document = """
				|fragment f on Pet { name }
			""",
			schema = """
				|type Query { pet: Pet }
				|interface Pet { name: String }
				|type Dog implements Pet { name: String }
			""",
		)
	}

	@Test
	fun testAcceptsFragmentOnUnion() {
		assertValidationRule(
			rule = ::FragmentTypeConditionValidityRule,
			errors = emptyList(),
			document = """
				|fragment f on CatOrDog { __typename }
			""",
			schema = """
				|type Query { catOrDog: CatOrDog }
				|type Cat { name: String }
				|type Dog { name: String }
				|union CatOrDog = Cat | Dog
			""",
		)
	}

	// Counter Example № 152 conditions on `Int`. A built-in scalar's name node has no source origin, so the error
	// carries the document location only.
	@Test
	fun testRejectsFragmentOnScalar() {
		assertValidationRule(
			rule = ::FragmentTypeConditionValidityRule,
			errors = listOf(
				"""
					Fragment "fragOnScalar" cannot condition on non composite type "Int".

					<document>:1:26
					1 | fragment fragOnScalar on Int { something }
					  |                          ^
				""",
			),
			document = """
				|fragment fragOnScalar on Int { something }
			""",
			// `Int` must be referenced by the schema for it to be registered as a type at all; a built-in scalar's
			// name node has no source origin, which is why the error carries no schema-side frame.
			schema = """
				|type Query { name: Int }
			""",
		)
	}

	// Counter Example № 152's inline half, conditioning on `Boolean`.
	@Test
	fun testRejectsInlineFragmentOnScalar() {
		assertValidationRule(
			rule = ::FragmentTypeConditionValidityRule,
			errors = listOf(
				"""
					Fragment cannot condition on non composite type "Boolean".

					<document>:1:17
					1 | { name { ... on Boolean { foo } } }
					  |                 ^
				""",
			),
			document = """
				|{ name { ... on Boolean { foo } } }
			""",
			schema = """
				|type Query { name: ScalarType }
				|scalar ScalarType
			""",
		)
	}

	// A schema-declared enum, unlike a built-in scalar, has a name node with a source origin — which is what exposes
	// the second, schema-side location this rule reports alongside the type condition. graphql-js reports the type
	// condition alone; the extra frame is deliberate here and registered under pending task #55 (Gate G register).
	@Test
	fun testRejectsFragmentOnEnum() {
		assertValidationRule(
			rule = ::FragmentTypeConditionValidityRule,
			errors = listOf(
				"""
					Fragment "f" cannot condition on non composite type "Enum".

					<document>:1:15
					1 | fragment f on Enum { x }
					  |               ^

					<document>:2:6
					1 | type Query { e: Enum }
					2 | enum Enum { A B }
					  |      ^
				""",
			),
			document = """
				|fragment f on Enum { x }
			""",
			schema = """
				|type Query { e: Enum }
				|enum Enum { A B }
			""",
		)
	}

	@Test
	fun testRejectsFragmentOnInputObject() {
		assertValidationRule(
			rule = ::FragmentTypeConditionValidityRule,
			errors = listOf(
				"""
					Fragment "f" cannot condition on non composite type "In".

					<document>:1:15
					1 | fragment f on In { a }
					  |               ^

					<document>:2:7
					1 | type Query { x: String }
					2 | input In { a: String }
					  |       ^
				""",
			),
			document = """
				|fragment f on In { a }
			""",
			schema = """
				|type Query { x: String }
				|input In { a: String }
			""",
		)
	}
}
