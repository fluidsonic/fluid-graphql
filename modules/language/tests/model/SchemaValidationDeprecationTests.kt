/*
 * `@deprecated` tells a client it may stop supplying or selecting something. That is incoherent where the client
 * has no choice — a required argument, a required input field — and where an interface the type implements still
 * declares the field as current.
 *
 * Every message below was produced by executing graphql@17.0.2.
 */
package testing

import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun schemaOf(sdl: String): GSchema = GSchema.parse(sdl).valueWithoutErrorsOrThrow()

// https://spec.graphql.org/draft/#sec--deprecated
// https://spec.graphql.org/draft/#sec-Objects.Type-Validation
class SchemaValidationDeprecationTests {

	@Test
	fun deprecatedRequiredFieldArgument_failsValidation() {
		val schema = schemaOf("type Query { x(a: Int! @deprecated): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Required argument Query.x(a:) cannot be deprecated."),
		)
	}

	// The message is the same whether or not a reason is given: graphql-js defaults the reason, so the *presence*
	// of `@deprecated` is what the rule turns on.
	@Test
	fun deprecatedRequiredFieldArgument_withAReason_failsValidation() {
		val schema = schemaOf("type Query { x(a: Int! @deprecated(reason: \"why\")): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Required argument Query.x(a:) cannot be deprecated."),
		)
	}

	@Test
	fun deprecatedRequiredInterfaceFieldArgument_failsValidation() {
		val schema = schemaOf("type Query { x: Int } interface I { a(n: Int! @deprecated): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Required argument I.a(n:) cannot be deprecated."),
		)
	}

	@Test
	fun deprecatedRequiredInputField_failsValidation() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: Int! @deprecated }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Required input field In.a cannot be deprecated."),
		)
	}

	@Test
	fun deprecatedRequiredDirectiveArgument_failsValidation() {
		val schema = schemaOf("type Query { x: Int } directive @d(a: Int! @deprecated) on FIELD")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Required argument @d(a:) cannot be deprecated."),
		)
	}

	@Test
	fun deprecatedOptionalArgument_isValid() {
		val schema = schemaOf("type Query { x(a: Int @deprecated): Int }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// A non-null argument carrying a default value is not required: the client may keep omitting it.
	@Test
	fun deprecatedNonNullArgumentWithADefaultValue_isValid() {
		val schema = schemaOf("type Query { x(a: Int! = 1 @deprecated): Int }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun deprecatedOptionalInputField_isValid() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: Int @deprecated }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun deprecatedImplementationField_whereTheInterfaceFieldIsNot_failsValidation() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I { a: Int @deprecated }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Interface field I.a is not deprecated, so implementation field T.a must not be deprecated."),
		)
	}

	@Test
	fun deprecatedImplementationField_whereTheInterfaceFieldIsToo_isValid() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int @deprecated } type T implements I { a: Int @deprecated }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// A deprecated interface field does not oblige the implementation to deprecate its own.
	@Test
	fun currentImplementationField_whereTheInterfaceFieldIsDeprecated_isValid() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int @deprecated } type T implements I { a: Int }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun deprecatedInterfaceFieldOfAnInterface_isHeldToTheSameRule() {
		val schema = schemaOf("type Query { x: Int } interface A { a: Int } interface B implements A { a: Int @deprecated }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Interface field A.a is not deprecated, so implementation field B.a must not be deprecated."),
		)
	}

	// Compatibility is judged once per declared interface, so the deprecation mismatch is reported per interface.
	@Test
	fun deprecatedImplementationField_isReportedOncePerDeclaringInterface() {
		val schema = schemaOf(
			"type Query { x: Int } interface I1 { a: Int } interface I2 { a: Int } type T implements I1 & I2 { a: Int @deprecated }",
		)

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Interface field I1.a is not deprecated, so implementation field T.a must not be deprecated.",
				"Interface field I2.a is not deprecated, so implementation field T.a must not be deprecated.",
			),
		)
	}

	// The deprecation mismatch comes last in the per-interface-field sequence, after the field type and arguments.
	@Test
	fun deprecationMismatch_isReportedAfterTheFieldTypeProblem() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I { a: String @deprecated }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Interface field I.a expects type Int but T.a is type String.",
				"Interface field I.a is not deprecated, so implementation field T.a must not be deprecated.",
			),
		)
	}

	@Test
	fun deprecationMismatch_isReportedAfterAnAddedRequiredArgument() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I { a(extra: Int!): Int @deprecated }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Argument \"T.a(extra:)\" must not be required type \"Int!\" if not provided by the Interface field \"I.a\".",
				"Interface field I.a is not deprecated, so implementation field T.a must not be deprecated.",
			),
		)
	}

	@Test
	fun deprecationError_carriesTheOffendingNode() {
		val schema = schemaOf("type Query { x(a: Int! @deprecated): Int }")

		assertTrue(schema.validate().single().nodes.isNotEmpty(), "expected the error to point at the offending argument")
	}
}
