/*
 * Clause 4 of every type-extension section — "any non-repeatable directives provided must not already apply to the
 * original type" — plus the plain `type Foo @m @m` case it generalizes. One check over each *merged* type covers the
 * definition's own repeat, the definition-plus-extension case and the extension-plus-extension case, because merging
 * concatenates the directive lists.
 *
 * graphql@17.0.2 reports every failing case below as `The directive "@m" can only be used once at this location.` —
 * one location-agnostic message. fluid names the subject type instead, matching the wording precedent already
 * established for a directive definition (SchemaValidationDirectiveCycles.kt); the divergence is deliberate.
 */
package testing

import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals

private fun schemaOf(sdl: String): GSchema = GSchema.parse(sdl).valueWithoutErrorsOrThrow()

// https://spec.graphql.org/draft/#sec-Scalar-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location
class SchemaValidationTypeDirectiveUniquenessTests {

	// https://spec.graphql.org/draft/#sec-Scalar-Extensions.Type-Validation
	@Test
	fun nonRepeatableDirectiveOnScalarDefinitionAndExtension_failsValidation() {
		val schema = schemaOf("directive @m on SCALAR scalar Foo @m extend scalar Foo @m type Query { f: Foo }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to type Foo."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Scalar-Extensions.Type-Validation
	@Test
	fun nonRepeatableDirectiveOnTwoScalarExtensions_failsValidation() {
		val schema = schemaOf("directive @m on SCALAR scalar Foo extend scalar Foo @m extend scalar Foo @m type Query { f: Foo }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to type Foo."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Scalar-Extensions.Type-Validation
	@Test
	fun nonRepeatableDirectiveTwiceOnOneScalarDefinition_failsValidation() {
		val schema = schemaOf("directive @m on SCALAR scalar Foo @m @m type Query { f: Foo }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to type Foo."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Scalar-Extensions.Type-Validation
	@Test
	fun repeatableDirectiveOnScalarDefinitionAndExtension_isValid() {
		val schema = schemaOf("directive @m repeatable on SCALAR scalar Foo @m extend scalar Foo @m type Query { f: Foo }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// https://spec.graphql.org/draft/#sec-Scalar-Extensions.Type-Validation
	@Test
	fun twoDifferentNonRepeatableDirectivesOnAScalarAndItsExtension_areValid() {
		val schema = schemaOf("directive @m on SCALAR directive @n on SCALAR scalar Foo @m extend scalar Foo @n type Query { f: Foo }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
	@Test
	fun nonRepeatableDirectiveOnBaseAndExtension_failsValidation() {
		val schema = schemaOf("directive @m on OBJECT type Query { a: Foo } type Foo @m { x: String } extend type Foo @m")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to type Foo."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
	@Test
	fun nonRepeatableDirectiveOnTwoExtensions_failsValidation() {
		val schema = schemaOf("directive @m on OBJECT type Query { a: Foo } type Foo { x: String } extend type Foo @m extend type Foo @m")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to type Foo."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
	@Test
	fun nonRepeatableDirectiveTwiceOnOneObjectDefinition_failsValidation() {
		val schema = schemaOf("directive @m on OBJECT type Query { a: Foo } type Foo @m @m { x: String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to type Foo."),
		)
	}

	// Guards against over-firing; upstream accepts this document too.
	// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
	@Test
	fun repeatableDirectiveOnBaseAndExtension_isValid() {
		val schema = schemaOf("directive @m repeatable on OBJECT type Query { a: Foo } type Foo @m { x: String } extend type Foo @m")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// Matches the skip the directive-definition overload already makes: an unknown name is a directive-existence
	// question, owned by document validation.
	// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
	@Test
	fun unknownDirectiveTwiceOnAnObject_isNotReportedHere() {
		val schema = schemaOf("type Query { a: Foo } type Foo @nowhere @nowhere { x: String }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// The rule fires for every type kind, not just the two above.
	// https://spec.graphql.org/draft/#sec-Enum-Extensions.Type-Validation
	// https://spec.graphql.org/draft/#sec-Input-Object-Extensions.Type-Validation
	// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
	// https://spec.graphql.org/draft/#sec-Union-Extensions.Type-Validation
	@Test
	fun nonRepeatableDirectiveRepeatedOnEveryOtherTypeKind_failsValidation() {
		val schema = schemaOf(
			"directive @m on ENUM | INPUT_OBJECT | INTERFACE | UNION " +
				"enum E @m @m { A } " +
				"input In @m @m { a: Int } " +
				"interface I @m @m { a: Int } " +
				"union U @m @m = Query " +
				"type Query { a: Int e: E i: I u: U f(x: In): Int }",
		)

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Directive @m must not be applied more than once to type E.",
				"Directive @m must not be applied more than once to type In.",
				"Directive @m must not be applied more than once to type I.",
				"Directive @m must not be applied more than once to type U.",
			),
		)
	}

	// The definition-plus-extension shape spelled out per kind, so each section's own clause 4/5 sentence is pinned
	// rather than only the definition-internal repeat above.
	// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
	@Test
	fun nonRepeatableDirectiveOnInterfaceDefinitionAndExtension_failsValidation() {
		val schema = schemaOf("directive @m on INTERFACE type Query { a: I } interface I @m { x: Int } extend interface I @m type T implements I { x: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to type I."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Union-Extensions.Type-Validation
	@Test
	fun nonRepeatableDirectiveOnUnionDefinitionAndExtension_failsValidation() {
		val schema = schemaOf("directive @m on UNION type Query { u: U } type A { a: Int } union U @m = A extend union U @m")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to type U."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Enum-Extensions.Type-Validation
	@Test
	fun nonRepeatableDirectiveOnEnumDefinitionAndExtension_failsValidation() {
		val schema = schemaOf("directive @m on ENUM enum E @m { A } extend enum E @m type Query { f: E }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to type E."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Input-Object-Extensions.Type-Validation
	@Test
	fun nonRepeatableDirectiveOnInputObjectDefinitionAndExtension_failsValidation() {
		val schema = schemaOf("directive @m on INPUT_OBJECT type Query { f(a: Foo): Int } input Foo @m { a: Int } extend input Foo @m")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to type Foo."),
		)
	}

	// The four subjects below are *members* rather than types, and `validateSchema` used never to ask about them: fluid
	// accepted a schema applying a non-repeatable directive twice to a field definition, an argument definition, an
	// input field definition or an enum value. graphql@17.0.2 rejects all four with
	// `The directive "@m" can only be used once at this location.`
	// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location
	@Test
	fun nonRepeatableDirectiveTwiceOnFieldDefinition_failsValidation() {
		val schema = schemaOf("directive @m on FIELD_DEFINITION type Query { f: Int @m @m }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to field Query.f."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location
	@Test
	fun nonRepeatableDirectiveTwiceOnInterfaceFieldDefinition_failsValidation() {
		val schema = schemaOf("directive @m on FIELD_DEFINITION interface I { f: Int @m @m } type Query { i: I }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to field I.f."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location
	@Test
	fun nonRepeatableDirectiveTwiceOnFieldArgumentDefinition_failsValidation() {
		val schema = schemaOf("directive @m on ARGUMENT_DEFINITION type Query { f(a: Int @m @m): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to argument Query.f(a:)."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location
	@Test
	fun nonRepeatableDirectiveTwiceOnDirectiveArgumentDefinition_failsValidation() {
		val schema = schemaOf("directive @m on ARGUMENT_DEFINITION directive @d(a: Int @m @m) on FIELD type Query { f: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to argument @d(a:)."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location
	@Test
	fun nonRepeatableDirectiveTwiceOnInputFieldDefinition_failsValidation() {
		val schema = schemaOf("directive @m on INPUT_FIELD_DEFINITION input In { a: Int @m @m } type Query { f(i: In): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to input field In.a."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location
	@Test
	fun nonRepeatableDirectiveTwiceOnEnumValue_failsValidation() {
		val schema = schemaOf("directive @m on ENUM_VALUE enum E { A @m @m } type Query { e: E }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to enum value E.A."),
		)
	}

	// The definition-plus-extension case for a member: merging concatenates the field lists, so one check over the
	// merged type covers it.
	// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location
	@Test
	fun nonRepeatableDirectiveOnFieldDefinitionAndItsRedeclaration_failsValidation() {
		val schema = schemaOf("directive @m on FIELD_DEFINITION type Query { f: Int @m } extend type Query { g: Int @m @m }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @m must not be applied more than once to field Query.g."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location
	@Test
	fun repeatableDirectiveTwiceOnMembers_isValid() {
		val schema = schemaOf(
			"directive @m repeatable on FIELD_DEFINITION | ARGUMENT_DEFINITION | INPUT_FIELD_DEFINITION | ENUM_VALUE " +
				"input In { a: Int @m @m } enum E { A @m @m } type Query { f(a: Int @m @m): Int @m @m e: E i(x: In): Int }",
		)

		assertEquals(actual = schema.validate().map { it.message }, expected = emptyList())
	}
}
