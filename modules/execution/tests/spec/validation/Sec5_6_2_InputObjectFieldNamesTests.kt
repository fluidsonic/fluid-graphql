package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.ObjectFieldExistenceRule
import io.fluidsonic.graphql.validate
import kotlin.test.Test

// GraphQL Spec — Input Object Field Names
// https://spec.graphql.org/draft/#sec-Input-Object-Field-Names
// https://spec.graphql.org/draft/#sec-Input-Object-Field-Names.Formal-Specification
// https://spec.graphql.org/draft/#sec-Input-Object-Field-Names.Explanatory-Text
class Sec5_6_2_InputObjectFieldNamesTests {

	// Example № 169.
	@Test
	fun testAcceptsExample169() {
		assertValidationRule(
			rule = ::ObjectFieldExistenceRule,
			errors = emptyList(),
			document = """
				|{ findDog(searchBy: { name: "Fido" }) { name } }
			""",
			schema = DOG_SEARCH_SCHEMA,
		)
	}

	// Counter Example № 170.
	@Test
	fun testRejectsCounterExample170() {
		assertValidationRule(
			rule = ::ObjectFieldExistenceRule,
			errors = listOf(
				"""
					Unknown field 'favoriteCookieFlavor' for input object type 'DogSearchInput'.

					<document>:1:23
					1 | { findDog(searchBy: { favoriteCookieFlavor: "Bacon" }) { name } }
					  |                       ^

					<document>:3:7
					2 | type Dog { name: String }
					3 | input DogSearchInput { name: String owner: OwnerInput }
					  |       ^
					4 | input OwnerInput { name: String }
				""",
			),
			document = """
				|{ findDog(searchBy: { favoriteCookieFlavor: "Bacon" }) { name } }
			""",
			schema = DOG_SEARCH_SCHEMA,
		)
	}

	// The rule descends into list literals, so an unknown field inside a list element is reported too.
	@Test
	fun testRejectsUnknownFieldInsideListElement() {
		assertValidationRule(
			rule = ::ObjectFieldExistenceRule,
			errors = listOf(
				"""
					Unknown field 'nope' for input object type 'DogSearchInput'.

					<document>:1:33
					1 | { findDog(searchBy: { names: [{ nope: "x" }] }) { name } }
					  |                                 ^

					<document>:3:7
					2 | type Dog { name: String }
					3 | input DogSearchInput { name: String owner: OwnerInput names: [DogSearchInput] }
					  |       ^
					4 | input OwnerInput { name: String }
				""",
			),
			document = """
				|{ findDog(searchBy: { names: [{ nope: "x" }] }) { name } }
			""",
			schema = """
				|type Query { findDog(searchBy: DogSearchInput): Dog }
				|type Dog { name: String }
				|input DogSearchInput { name: String owner: OwnerInput names: [DogSearchInput] }
				|input OwnerInput { name: String }
			""",
		)
	}

	// A variable definition's default value is a literal position too, and is checked the same way.
	@Test
	fun testRejectsUnknownFieldInVariableDefaultValue() {
		assertValidationRule(
			rule = ::ObjectFieldExistenceRule,
			errors = listOf(
				"""
					Unknown field 'nope' for input object type 'DogSearchInput'.

					<document>:1:32
					1 | query Q(${'$'}v: DogSearchInput = { nope: "x" }) { findDog(searchBy: ${'$'}v) { name } }
					  |                                ^

					<document>:3:7
					2 | type Dog { name: String }
					3 | input DogSearchInput { name: String owner: OwnerInput }
					  |       ^
					4 | input OwnerInput { name: String }
				""",
			),
			document = """
				|query Q(${'$'}v: DogSearchInput = { nope: "x" }) { findDog(searchBy: ${'$'}v) { name } }
			""",
			schema = DOG_SEARCH_SCHEMA,
		)
	}

	// An unknown input object field is §5.6.2's business alone. Run through the FULL rule set, exactly one error must
	// come back: `GSchema.validateValue` used to additionally reject the *container* as an invalid input object value
	// merely because one of its fields was unknown. graphql-js reports one error here too.
	@Test
	fun testReportsExactlyOneErrorUnderTheFullRuleSet() {
		assertErrors(
			expected = listOf(
				"""
					Unknown field 'favoriteCookieFlavor' for input object type 'DogSearchInput'.

					<document>:1:23
					1 | { findDog(searchBy: { favoriteCookieFlavor: "Bacon" }) { name } }
					  |                       ^

					<document>:3:7
					2 | type Dog { name: String }
					3 | input DogSearchInput { name: String owner: OwnerInput }
					  |       ^
					4 | input OwnerInput { name: String }
				""",
			),
			actual = GDocument
				.parse("{ findDog(searchBy: { favoriteCookieFlavor: \"Bacon\" }) { name } }")
				.valueOrThrow()
				.validate(GSchema.parse(DOG_SEARCH_SCHEMA.trimMargin()).valueOrThrow()),
		)
	}
}

/** §5.6.2's own type system, as Example № 169 declares it. */
private const val DOG_SEARCH_SCHEMA = """
	|type Query { findDog(searchBy: DogSearchInput): Dog }
	|type Dog { name: String }
	|input DogSearchInput { name: String owner: OwnerInput }
	|input OwnerInput { name: String }
"""
