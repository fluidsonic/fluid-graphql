package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.ValueValidityRule
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals

// GraphQL Spec — Input Object Required Fields
// https://spec.graphql.org/draft/#sec-Input-Object-Required-Fields
// https://spec.graphql.org/draft/#sec-Input-Object-Required-Fields.Formal-Specification
// https://spec.graphql.org/draft/#sec-Input-Object-Required-Fields.Explanatory-Text
//
// Both clauses of the Formal Specification live in the value-validity path, exactly as graphql-js keeps both in
// `ValuesOfCorrectTypeRule`: `modules/language/sources/model/SchemaValueValidation.kt` reports the omitted field
// (clause 1) and the `null` literal (clause 2) at every position a literal can occupy.
class Sec5_6_4_InputObjectRequiredFieldsTests {

	@Test
	fun testAcceptsAbsenceOfOptionalFields() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = emptyList(),
			document = "{ id(input: { required: true }) }",
			schema = schema,
		)
	}

	@Test
	fun testRejectsAbsenceOfRequiredField() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = listOf(
				"""
					Required field 'required' of type 'Input' is missing.

					<document>:1:13
					1 | { id(input: {}) }
					  |             ^

					<document>:10:4
					 9 |    optional: Boolean! = true
					10 |    required: Boolean!
					   |    ^
					11 | }
				""",
			),
			document = "{ id(input: {}) }",
			schema = schema,
		)
	}

	// D1's regression pin: the literal sits at a non-null position, where reading the *wrapped* related type used to
	// make the check a no-op. graphql@17.0.2 reports one error here too.
	@Test
	fun testRejectsAbsenceOfRequiredFieldAtNonNullPosition() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = listOf(
				"""
					Required field 'required' of type 'Input' is missing.

					<document>:1:18
					1 | { nonNull(input: {}) }
					  |                  ^

					<document>:10:4
					 9 |    optional: Boolean! = true
					10 |    required: Boolean!
					   |    ^
					11 | }
				""",
			),
			document = "{ nonNull(input: {}) }",
			schema = schema,
		)
	}

	// D1's second regression pin — a list position. graphql@17.0.2 reports one error.
	@Test
	fun testRejectsAbsenceOfRequiredFieldInsideListLiteral() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = listOf(
				"""
					Required field 'required' of type 'Input' is missing.

					<document>:1:16
					1 | { list(input: [{}]) }
					  |                ^

					<document>:10:4
					 9 |    optional: Boolean! = true
					10 |    required: Boolean!
					   |    ^
					11 | }
				""",
			),
			document = "{ list(input: [{}]) }",
			schema = schema,
		)
	}

	// Nested input objects, one nullable and one non-null: two occurrences, two errors. graphql@17.0.2 agrees.
	@Test
	fun testRejectsAbsenceOfRequiredFieldInNestedInputObjects() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = listOf(
				"""
					Required field 'required' of type 'Input' is missing.

					<document>:1:28
					1 | { wrapper(input: { nested: {}, nestedNn: {} }) }
					  |                            ^

					<document>:10:4
					 9 |    optional: Boolean! = true
					10 |    required: Boolean!
					   |    ^
					11 | }
				""",
				"""
					Required field 'required' of type 'Input' is missing.

					<document>:1:42
					1 | { wrapper(input: { nested: {}, nestedNn: {} }) }
					  |                                          ^

					<document>:10:4
					 9 |    optional: Boolean! = true
					10 |    required: Boolean!
					   |    ^
					11 | }
				""",
			),
			document = "{ wrapper(input: { nested: {}, nestedNn: {} }) }",
			schema = schema,
		)
	}

	// Clause 2 of the Formal Specification — "the value of that input field must not be the null literal". Upstream
	// words it `Expected value of non-null type "Boolean!" not to be null.`; fluid's §5.6.1 wording prints the
	// unwrapped name.
	@Test
	fun testRejectsNullForRequiredField() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = listOf(
				"""
					Type 'Boolean' does not allow value 'null'.

					<document>:1:25
					1 | { id(input: { required: null }) }
					  |                         ^

					<document>:10:14
					 9 |    optional: Boolean! = true
					10 |    required: Boolean!
					   |              ^
					11 | }
				""",
			),
			document = "{ id(input: { required: null }) }",
			schema = schema,
		)
	}

	// A variable is accepted whatever it turns out to hold: §5.8.5 checks its type and `CoerceVariableValues` its
	// runtime value.
	@Test
	fun testAcceptsVariableForRequiredField() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = emptyList(),
			document = "query(${'$'}v: Boolean!) { id(input: { required: ${'$'}v }) }",
			schema = schema,
		)
	}

	// One omitted field is ONE violation of §5.6.4, not two. `ObjectFieldRequirementRule` used to report a second,
	// merged error from the same document; graphql@17.0.2 reports the single
	// `Expected value of type "Input" to include required field "required", found: {  }.`
	@Test
	fun testReportsOneErrorPerOmittedFieldUnderTheSpecifiedRules() {
		val errors = GDocument.parse("{ id(input: {}) }").valueOrThrow()
			.validate(GSchema.parse(schema.trimMargin()).valueOrThrow())

		assertEquals(
			actual = errors.map { it.message },
			expected = listOf("Required field 'required' of type 'Input' is missing."),
		)
	}
}

private const val schema = """
	|type Query {
	|   id(input: Input): ID
	|   nonNull(input: Input!): ID
	|   list(input: [Input]): ID
	|   wrapper(input: Wrapper): ID
	|}
	|
	|input Input {
	|   optional: Boolean! = true
	|   required: Boolean!
	|}
	|
	|input Wrapper {
	|   nested: Input
	|   nestedNn: Input!
	|}
"""
