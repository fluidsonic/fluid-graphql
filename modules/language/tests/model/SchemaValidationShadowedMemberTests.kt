/*
 * When one declaration names a member twice, which of the two the *other* rules then read.
 *
 * graphql-js builds its field, argument, input-field and enum-value maps by name, so a later declaration replaces an
 * earlier one and only the last survives to be validated — the earlier one is shadowed and checked no further. Every
 * rule that resolves a member by name therefore reads the last declaration of that name, and fluid does the same.
 *
 * Every message below was produced by executing graphql@17.0.2 — `validateSDL(parse(sdl))` for the uniqueness half
 * and `validateSchema(buildSchema(sdl, { assumeValidSDL: true }))` for the rest.
 */
package testing

import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GTypeRef
import io.fluidsonic.graphql.GValue
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals

private fun schemaOf(sdl: String): GSchema = GSchema.parse(sdl).valueWithoutErrorsOrThrow()

/** The messages [schema] reports for [literal] validated against the type named [typeName]. */
private fun messagesForValue(schema: GSchema, typeName: String, literal: String): List<String> =
	schema.validateValue(value = GValue.parse(literal).valueOrThrow(), typeRef = GTypeRef(typeName)).map { it.message }

// https://spec.graphql.org/draft/#sec-Objects.Type-Validation
// https://spec.graphql.org/draft/#sec-Interfaces.Type-Validation
// https://spec.graphql.org/draft/#sec-Enums.Type-Validation
// https://spec.graphql.org/draft/#sec-Input-Objects.Type-Validation
class SchemaValidationShadowedMemberTests {

	// The violation only the later duplicate carries: the shadowed `a: String` satisfies the interface, `a: Int`
	// does not, and it is the one that survives.
	@Test
	fun laterDuplicateField_isCheckedAgainstTheInterface() {
		val schema = schemaOf("interface I { a: String } type T implements I { a: String a: Int } type Query { t: T }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Field \"T.a\" can only be defined once.",
				"Interface field I.a expects type String but T.a is type Int.",
			),
		)
	}

	@Test
	fun shadowedDuplicateField_isNotCheckedAgainstTheInterface() {
		val schema = schemaOf("interface I { a: String } type T implements I { a: Int a: String } type Query { t: T }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Field \"T.a\" can only be defined once."),
		)
	}

	@Test
	fun shadowedDuplicateField_isNotCheckedForItsTypePosition() {
		val schema = schemaOf("input In { z: Int } type Query { b: In b: String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Field \"Query.b\" can only be defined once."),
		)
	}

	@Test
	fun laterDuplicateField_isCheckedForItsTypePosition() {
		val schema = schemaOf("input In { z: Int } type Query { b: String b: In }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Field \"Query.b\" can only be defined once.",
				"The type of Query.b must be Output Type but got: In.",
			),
		)
	}

	@Test
	fun shadowedDuplicateInputField_isNotCheckedForItsTypePosition() {
		val schema = schemaOf("type Out { z: Int } input In { a: Out a: String } type Query { f(i: In): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Field \"In.a\" can only be defined once."),
		)
	}

	@Test
	fun laterDuplicateInputField_isCheckedForItsTypePosition() {
		val schema = schemaOf("type Out { z: Int } input In { a: String a: Out } type Query { f(i: In): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Field \"In.a\" can only be defined once.",
				"The type of In.a must be Input Type but got: Out.",
			),
		)
	}

	@Test
	fun shadowedDuplicateFieldArgument_isNotCheckedForItsTypePosition() {
		val schema = schemaOf("type Out { z: Int } type Query { f(a: Out, a: Int): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Argument \"Query.f(a:)\" can only be defined once."),
		)
	}

	@Test
	fun laterDuplicateFieldArgument_isCheckedForItsTypePosition() {
		val schema = schemaOf("type Out { z: Int } type Query { f(a: Int, a: Out): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Argument \"Query.f(a:)\" can only be defined once.",
				"The type of Query.f(a:) must be Input Type but got: Out.",
			),
		)
	}

	@Test
	fun shadowedDuplicateDirectiveArgument_isNotCheckedForItsTypePosition() {
		val schema = schemaOf("directive @d(a: Out, a: Int) on FIELD type Out { z: Int } type Query { x: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Argument \"@d(a:)\" can only be defined once."),
		)
	}

	@Test
	fun laterDuplicateDirectiveArgument_isCheckedForItsTypePosition() {
		val schema = schemaOf("directive @d(a: Int, a: Out) on FIELD type Out { z: Int } type Query { x: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Argument \"@d(a:)\" can only be defined once.",
				"The type of @d(a:) must be Input Type but got: Out.",
			),
		)
	}

	@Test
	fun laterDuplicateArgument_isCheckedAgainstTheInterfaceArgument() {
		val schema = schemaOf("interface I { f(a: Int): Int } type Query implements I { f(a: Int, a: String): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Argument \"Query.f(a:)\" can only be defined once.",
				"Interface field argument I.f(a:) expects type Int but Query.f(a:) is type String.",
			),
		)
	}

	@Test
	fun laterDuplicateArgument_isCheckedAsAnAdditionalArgument() {
		val schema = schemaOf("interface I { f: Int } type Query implements I { f(a: Int, a: Int!): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Argument \"Query.f(a:)\" can only be defined once.",
				"Argument \"Query.f(a:)\" must not be required type \"Int!\" if not provided by the Interface field \"I.f\".",
			),
		)
	}

	// A reserved name written twice is one member after the map is built, so its name is reported once.
	@Test
	fun duplicateReservedMemberName_isReportedOnce() {
		assertEquals(
			actual = schemaOf("type Query { __a: Int __a: Int }").validate().map { it.message },
			expected = listOf(
				"Field \"Query.__a\" can only be defined once.",
				"Name \"__a\" must not begin with \"__\", which is reserved by GraphQL introspection.",
			),
		)
		assertEquals(
			actual = schemaOf("input In { __a: Int __a: Int } type Query { f(i: In): Int }").validate().map { it.message },
			expected = listOf(
				"Field \"In.__a\" can only be defined once.",
				"Name \"__a\" must not begin with \"__\", which is reserved by GraphQL introspection.",
			),
		)
		assertEquals(
			actual = schemaOf("type Query { f(__a: Int, __a: Int): Int }").validate().map { it.message },
			expected = listOf(
				"Argument \"Query.f(__a:)\" can only be defined once.",
				"Name \"__a\" must not begin with \"__\", which is reserved by GraphQL introspection.",
			),
		)
		assertEquals(
			actual = schemaOf("enum E { __A __A } type Query { f: E }").validate().map { it.message },
			expected = listOf(
				"Enum value \"E.__A\" can only be defined once.",
				"Name \"__A\" must not begin with \"__\", which is reserved by GraphQL introspection.",
			),
		)
	}

	// The interface's own field map collapses too, so a field it declares twice is demanded once.
	@Test
	fun duplicateInterfaceField_isDemandedOnce() {
		val schema = schemaOf("interface I { a: Int a: Int } type Query implements I { b: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Field \"I.a\" can only be defined once.",
				"Interface field I.a expected but Query does not provide it.",
			),
		)
	}

	@Test
	fun laterDuplicateInterfaceField_isTheOneAnImplementationMustMatch() {
		val schema = schemaOf("interface I { a: String a: Int } type Query implements I { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Field \"I.a\" can only be defined once."),
		)
	}

	// Value validation resolves an input field by name too, so the surviving declaration is the one a literal is
	// checked against. Upstream accepts `{a: "x"}` and rejects `{a: 1}` for `input In { a: Int a: String }`.
	@Test
	fun laterDuplicateInputField_isTheOneAValueIsCheckedAgainst() {
		val schema = schemaOf("input In { a: Int a: String } type Query { f(i: In): Int }")

		assertEquals(
			actual = messagesForValue(schema = schema, typeName = "In", literal = "{a: 1}"),
			expected = listOf("String cannot represent a non string value: 1"),
		)
		assertEquals(
			actual = messagesForValue(schema = schema, typeName = "In", literal = "{a: \"x\"}"),
			expected = emptyList(),
		)
	}

	// Requiredness is read from the surviving declaration too, so a shadowed non-null field demands nothing.
	// Upstream accepts `{}` for `input In { a: Int! a: String }` and rejects it for `input In { a: String a: Int! }`.
	@Test
	fun laterDuplicateInputField_isTheOneRequirednessIsReadFrom() {
		assertEquals(
			actual = messagesForValue(
				schema = schemaOf("input In { a: Int! a: String } type Query { f(i: In): Int }"),
				typeName = "In",
				literal = "{}",
			),
			expected = emptyList(),
		)
		assertEquals(
			actual = messagesForValue(
				schema = schemaOf("input In { a: String a: Int! } type Query { f(i: In): Int }"),
				typeName = "In",
				literal = "{}",
			),
			expected = listOf("Required field 'a' of type 'In' is missing."),
		)
	}

	@Test
	fun shadowedDuplicateField_doesNotCarryItsDeprecationOver() {
		val schema = schemaOf("interface I { a: String } type Query implements I { a: String @deprecated a: String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Field \"Query.a\" can only be defined once."),
		)
	}

	@Test
	fun laterDuplicateField_carriesItsDeprecation() {
		val schema = schemaOf("interface I { a: String } type Query implements I { a: String a: String @deprecated }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Field \"Query.a\" can only be defined once.",
				"Interface field I.a is not deprecated, so implementation field Query.a must not be deprecated.",
			),
		)
	}
}
