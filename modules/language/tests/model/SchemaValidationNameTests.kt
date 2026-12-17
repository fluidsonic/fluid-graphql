/*
 * Introspection reserves every name beginning with `__`. A reserved *type* name is refused by the `GSchema`
 * factory, but every other reserved name is reported here — matching where graphql-js reports it, because a
 * reserved field or argument name leaves the schema perfectly well-formed and so stays inspectable as data.
 *
 * Every message below was produced by executing graphql@17.0.2.
 */
package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GErrorException
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private fun schemaOf(sdl: String): GSchema = GSchema.parse(sdl).valueWithoutErrorsOrThrow()

// https://spec.graphql.org/draft/#sec-Names.Reserved-Names
// https://spec.graphql.org/draft/#sec-Introspection.Reserved-Names
class SchemaValidationNameTests {

	@Test
	fun reservedFieldName_failsValidation() {
		val schema = schemaOf("type Query { __x: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Name \"__x\" must not begin with \"__\", which is reserved by GraphQL introspection."),
		)
	}

	@Test
	fun reservedInterfaceFieldName_failsValidation() {
		val schema = schemaOf("type Query { x: Int } interface I { __a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Name \"__a\" must not begin with \"__\", which is reserved by GraphQL introspection."),
		)
	}

	// §3.7.5 requirement 5 — the reserved-name ban for an *interface* field's argument.
	// https://spec.graphql.org/draft/#sec-Interfaces.Type-Validation
	@Test
	fun reservedInterfaceFieldArgumentName_failsValidation() {
		val schema = schemaOf("type Query { x: Int } interface I { a(__b: Int): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Name \"__b\" must not begin with \"__\", which is reserved by GraphQL introspection."),
		)
	}

	@Test
	fun reservedFieldArgumentName_failsValidation() {
		val schema = schemaOf("type Query { x(__a: Int): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Name \"__a\" must not begin with \"__\", which is reserved by GraphQL introspection."),
		)
	}

	@Test
	fun reservedInputFieldName_failsValidation() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { __a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Name \"__a\" must not begin with \"__\", which is reserved by GraphQL introspection."),
		)
	}

	@Test
	fun reservedEnumValueName_failsValidation() {
		val schema = schemaOf("type Query { x: E } enum E { __A }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Name \"__A\" must not begin with \"__\", which is reserved by GraphQL introspection."),
		)
	}

	@Test
	fun reservedDirectiveName_failsValidation() {
		val schema = schemaOf("type Query { x: Int } directive @__d on FIELD")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Name \"__d\" must not begin with \"__\", which is reserved by GraphQL introspection."),
		)
	}

	@Test
	fun reservedDirectiveArgumentName_failsValidation() {
		val schema = schemaOf("type Query { x: Int } directive @d(__a: Int) on FIELD")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Name \"__a\" must not begin with \"__\", which is reserved by GraphQL introspection."),
		)
	}

	// A reserved type name stays a construction-time throw: `GSchema.types` folds a definition sharing an
	// introspection type's name into the library's own, so such a schema cannot be represented at all.
	@Test
	fun reservedTypeName_throwsFromFactory() {
		val document = GDocument.parse("type Query { x: __T } type __T { a: Int }").valueOrThrow()
		val exception = assertFailsWith<GErrorException> { GSchema(document) }

		assertEquals(
			actual = exception.errors.map { it.message },
			expected = listOf("Name \"__T\" must not begin with \"__\", which is reserved by GraphQL introspection."),
		)
	}

	// The eight introspection types are ordinary members of the type map, so the rule must not fire on them.
	@Test
	fun introspectionTypes_areNotReported() {
		val schema = schemaOf("type Query { x: Int }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// Upstream checks a field's own name before its type, and an argument's name before the argument's type.
	@Test
	fun reservedFieldName_isReportedBeforeItsTypeProblem() {
		val schema = schemaOf("type Query { __x: In } input In { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Name \"__x\" must not begin with \"__\", which is reserved by GraphQL introspection.",
				"The type of Query.__x must be Output Type but got: In.",
			),
		)
	}

	@Test
	fun reservedFieldName_isReportedBeforeItsArgumentNames() {
		val schema = schemaOf("type Query { __x(__a: Int): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Name \"__x\" must not begin with \"__\", which is reserved by GraphQL introspection.",
				"Name \"__a\" must not begin with \"__\", which is reserved by GraphQL introspection.",
			),
		)
	}

	// Directive definitions are checked before types, so a reserved directive name precedes a reserved field name.
	@Test
	fun reservedDirectiveName_isReportedBeforeReservedTypeMemberNames() {
		val schema = schemaOf("type Query { __x: Int } directive @__d(__a: Int) on FIELD")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Name \"__d\" must not begin with \"__\", which is reserved by GraphQL introspection.",
				"Name \"__a\" must not begin with \"__\", which is reserved by GraphQL introspection.",
				"Name \"__x\" must not begin with \"__\", which is reserved by GraphQL introspection.",
			),
		)
	}

	@Test
	fun reservedNames_areReportedInDefinitionOrder() {
		val schema = schemaOf("type Query { x: Int } type B { __b: Int } type A { __a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Name \"__b\" must not begin with \"__\", which is reserved by GraphQL introspection.",
				"Name \"__a\" must not begin with \"__\", which is reserved by GraphQL introspection.",
			),
		)
	}

	@Test
	fun reservedNameError_carriesTheOffendingNode() {
		val schema = schemaOf("type Query { __x: Int }")

		assertTrue(schema.validate().single().nodes.isNotEmpty(), "expected the error to point at the offending name")
	}
}
