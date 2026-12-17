package testing

import io.fluidsonic.graphql.ValueValidityRule
import kotlin.test.Test

// GraphQL Spec — Values of Correct Type
// https://spec.graphql.org/draft/#sec-Values-of-Correct-Type
// https://spec.graphql.org/draft/#sec-Values-of-Correct-Type.Formal-Specification
// https://spec.graphql.org/draft/#sec-Values-of-Correct-Type.Explanatory-Text
class Sec5_6_1_ValuesOfCorrectTypeTests {

	@Test
	fun testAcceptsIntValue() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = emptyList(),
			document = """
				|{ field(arg: 42) }
			""",
			schema = """
				|type Query { field(arg: Int): String }
			""",
		)
	}

	@Test
	fun testAcceptsStringValue() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = emptyList(),
			document = """
				|{ field(arg: "hello") }
			""",
			schema = """
				|type Query { field(arg: String): String }
			""",
		)
	}

	@Test
	fun testAcceptsBooleanValue() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = emptyList(),
			document = """
				|{ field(arg: true) }
			""",
			schema = """
				|type Query { field(arg: Boolean): String }
			""",
		)
	}

	@Test
	fun testAcceptsNullForNullable() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = emptyList(),
			document = """
				|{ field(arg: null) }
			""",
			schema = """
				|type Query { field(arg: String): String }
			""",
		)
	}

	@Test
	fun testRejectsStringForInt() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = listOf(
				"""
				Int cannot represent non-integer value: "hello"

				<document>:1:14
				1 | { field(arg: "hello") }
				  |              ^

				<document>:1:25
				1 | type Query { field(arg: Int): String }
				  |                         ^
			""",
			),
			document = """
				|{ field(arg: "hello") }
			""",
			schema = """
				|type Query { field(arg: Int): String }
			""",
		)
	}

	@Test
	fun testRejectsIntForString() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = listOf(
				"""
				String cannot represent a non string value: 42

				<document>:1:14
				1 | { field(arg: 42) }
				  |              ^

				<document>:1:25
				1 | type Query { field(arg: String): String }
				  |                         ^
			""",
			),
			document = """
				|{ field(arg: 42) }
			""",
			schema = """
				|type Query { field(arg: String): String }
			""",
		)
	}

	@Test
	fun testRejectsNullForNonNull() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = listOf(
				"""
				Type 'String' does not allow value 'null'.

				<document>:1:14
				1 | { field(arg: null) }
				  |              ^

				<document>:1:25
				1 | type Query { field(arg: String!): String }
				  |                         ^
			""",
			),
			document = """
				|{ field(arg: null) }
			""",
			schema = """
				|type Query { field(arg: String!): String }
			""",
		)
	}

	@Test
	fun testAcceptsEnumValue() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = emptyList(),
			document = """
				|{ field(arg: ACTIVE) }
			""",
			schema = """
				|type Query { field(arg: Status): String }
				|enum Status { ACTIVE INACTIVE }
			""",
		)
	}

	@Test
	fun testRejectsStringForEnum() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = listOf(
				"""
				Type 'Status' does not allow value '"ACTIVE"'.

				<document>:1:14
				1 | { field(arg: "ACTIVE") }
				  |              ^

				<document>:1:25
				1 | type Query { field(arg: Status): String }
				  |                         ^
				2 | enum Status { ACTIVE INACTIVE }
			""",
			),
			document = """
				|{ field(arg: "ACTIVE") }
			""",
			schema = """
				|type Query { field(arg: Status): String }
				|enum Status { ACTIVE INACTIVE }
			""",
		)
	}

	@Test
	fun testAcceptsListValue() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = emptyList(),
			document = """
				|{ field(arg: [1, 2]) }
			""",
			schema = """
				|type Query { field(arg: [Int]): String }
			""",
		)
	}

	// Example № 167 — an Int literal is valid at a Float position, because §3.5.2 coerces it.
	@Test
	fun testAcceptsIntLiteralForFloatArgument() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = emptyList(),
			document = """
				|{ arguments { floatArgField(floatArg: 123) } }
			""",
			schema = VALUES_SCHEMA,
		)
	}

	// The Explanatory Text's third literal position: a variable definition's default value.
	@Test
	fun testAcceptsValidVariableDefinitionDefaultValue() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = emptyList(),
			document = """
				|query goodComplexDefaultValue(${'$'}search: FindDogInput = { name: "Fido" }) { findDog(searchBy: ${'$'}search) { name } }
			""",
			schema = VALUES_SCHEMA,
		)
	}

	@Test
	fun testRejectsBadLiteralInVariableDefinitionDefaultValue() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = listOf(
				"""
					Int cannot represent non-integer value: "x"

					<document>:1:19
					1 | query q(${'$'}n: Int = "x") { arguments { intArgField(intArg: ${'$'}n) } }
					  |                   ^
				""",
			),
			document = """
				|query q(${'$'}n: Int = "x") { arguments { intArgField(intArg: ${'$'}n) } }
			""",
			schema = VALUES_SCHEMA,
		)
	}

	// Counter Example № 168 case 2 — the Explanatory Text's second literal position: an input object field.
	@Test
	fun testRejectsBadLiteralNestedInInputObjectField() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = listOf(
				"""
					String cannot represent a non string value: 123

					<document>:1:51
					1 | query badComplexValue { findDog(searchBy: { name: 123 }) { name } }
					  |                                                   ^

					<document>:5:28
					4 | type Arguments { floatArgField(floatArg: Float): Float intArgField(intArg: Int): Int }
					5 | input FindDogInput { name: String }
					  |                            ^
					6 | input CatInput { name: String }
				""",
			),
			document = """
				|query badComplexValue { findDog(searchBy: { name: 123 }) { name } }
			""",
			schema = VALUES_SCHEMA,
		)
	}

	// Counter Example № 168 case 3.
	@Test
	fun testRejectsOneOfInputObjectWithNoFields() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = listOf(
				"""
					Within OneOf Input Object type "PetInput", exactly one field must be specified, and the value for that field must be non-null.

					<document>:1:42
					1 | mutation oneOfWithNoFields { addPet(pet: {}) { name } }
					  |                                          ^

					<document>:2:29
					1 | type Query { arguments: Arguments findDog(searchBy: FindDogInput): Dog2 }
					2 | type Mutation { addPet(pet: PetInput): Dog2 addPets(pets: [PetInput]): Dog2 }
					  |                             ^
					3 | type Dog2 { name: String }
				""",
			),
			document = """
				|mutation oneOfWithNoFields { addPet(pet: {}) { name } }
			""",
			schema = VALUES_SCHEMA,
		)
	}

	// Counter Example № 168 case 4.
	@Test
	fun testRejectsOneOfInputObjectWithTwoFields() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = listOf(
				"""
					Within OneOf Input Object type "PetInput", exactly one field must be specified, and the value for that field must be non-null.

					<document>:1:59
					1 | mutation oneOfWithTwoFields(${'$'}dog: DogInput) { addPet(pet: { cat: { name: "Brontie" }, dog: ${'$'}dog }) { name } }
					  |                                                           ^

					<document>:2:29
					1 | type Query { arguments: Arguments findDog(searchBy: FindDogInput): Dog2 }
					2 | type Mutation { addPet(pet: PetInput): Dog2 addPets(pets: [PetInput]): Dog2 }
					  |                             ^
					3 | type Dog2 { name: String }
				""",
			),
			document = """
				|mutation oneOfWithTwoFields(${'$'}dog: DogInput) { addPet(pet: { cat: { name: "Brontie" }, dog: ${'$'}dog }) { name } }
			""",
			schema = VALUES_SCHEMA,
		)
	}

	// Counter Example № 168 case 5, pinned as an accepted-here DEVIATION that matches graphql@17.0.2: the section calls
	// `{ dog: $dog }` invalid because a OneOf field's value must be non-null, but the field count is satisfied and only
	// a literal `null` is refused at validation time. Input coercion rejects a null `$dog` at runtime instead.
	// Registered under pending task #55 (Gate G register).
	@Test
	fun testAcceptsOneOfInputObjectWithNullableVariableField() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = emptyList(),
			document = """
				|mutation listOfOneOfWithNullableVariable(${'$'}dog: DogInput) { addPets(pets: [{ dog: ${'$'}dog }]) { name } }
			""",
			schema = VALUES_SCHEMA,
		)
	}

	// The Formal Specification checks a literal "with the assumption that any variableUsage nested within value will
	// represent a runtime value valid for usage in its position" — so a variable reference is never itself rejected
	// here, whether it stands alone or is nested inside an input object or list literal. §5.8.5 checks the variable's
	// type and CoerceVariableValues checks its runtime value.
	@Test
	fun testDoesNotRejectNestedVariableUsage() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = emptyList(),
			document = """
				|query q(${'$'}n: Int) { arguments { intArgField(intArg: ${'$'}n) } }
			""",
			schema = VALUES_SCHEMA,
		)

		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = emptyList(),
			document = """
				|query q2(${'$'}name: String) { findDog(searchBy: { name: ${'$'}name }) { name } }
			""",
			schema = VALUES_SCHEMA,
		)
	}
}

/** §5.6.1's own type system: the `Arguments` and `findDog` shapes its examples use, plus the `@oneOf` pet input. */
private const val VALUES_SCHEMA = """
	|type Query { arguments: Arguments findDog(searchBy: FindDogInput): Dog2 }
	|type Mutation { addPet(pet: PetInput): Dog2 addPets(pets: [PetInput]): Dog2 }
	|type Dog2 { name: String }
	|type Arguments { floatArgField(floatArg: Float): Float intArgField(intArg: Int): Int }
	|input FindDogInput { name: String }
	|input CatInput { name: String }
	|input DogInput { name: String }
	|input PetInput @oneOf { cat: CatInput dog: DogInput }
"""
