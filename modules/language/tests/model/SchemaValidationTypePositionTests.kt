/*
 * An output position accepts a scalar, object, interface, union or enum; an input position accepts a scalar,
 * enum or input object. Using one where the other belongs is reported by `GSchema.validate()`, as it is by
 * graphql-js's `validateSchema()`.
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

// https://spec.graphql.org/draft/#sec-Input-and-Output-Types
class SchemaValidationTypePositionTests {

	@Test
	fun inputObjectInFieldTypePosition_failsValidation() {
		val schema = schemaOf("type Query { x: In } input In { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of Query.x must be Output Type but got: In."),
		)
	}

	@Test
	fun inputObjectInInterfaceFieldTypePosition_failsValidation() {
		val schema = schemaOf("type Query { x: Int } interface I { a: In } input In { b: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of I.a must be Output Type but got: In."),
		)
	}

	// The wrappers are part of the reported type, so a non-null list of an input object prints in full.
	@Test
	fun wrappedInputObjectInFieldTypePosition_reportsTheWrappedType() {
		val schema = schemaOf("type Query { x: [In!]! } input In { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of Query.x must be Output Type but got: [In!]!."),
		)
	}

	@Test
	fun objectInFieldArgumentPosition_failsValidation() {
		val schema = schemaOf("type Query { x(a: Obj): Int } type Obj { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of Query.x(a:) must be Input Type but got: Obj."),
		)
	}

	@Test
	fun objectInInputFieldPosition_failsValidation() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: Obj } type Obj { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of In.a must be Input Type but got: Obj."),
		)
	}

	@Test
	fun objectInDirectiveArgumentPosition_failsValidation() {
		val schema = schemaOf("type Query { x: Int } directive @d(a: Obj) on FIELD type Obj { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of @d(a:) must be Input Type but got: Obj."),
		)
	}

	@Test
	fun interfaceInFieldArgumentPosition_failsValidation() {
		val schema = schemaOf("type Query { x(a: I): Int } interface I { a: Int } type T implements I { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of Query.x(a:) must be Input Type but got: I."),
		)
	}

	@Test
	fun unionInFieldArgumentPosition_failsValidation() {
		val schema = schemaOf("type Query { x(a: U): Int } type A { a: Int } union U = A")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of Query.x(a:) must be Input Type but got: U."),
		)
	}

	@Test
	fun enumIsValidInBothPositions() {
		val schema = schemaOf("type Query { x(a: E): E } enum E { A }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun interfaceAndUnionAreValidInOutputPosition() {
		val schema = schemaOf("type Query { i: I u: U } interface I { a: Int } type T implements I { a: Int } union U = T")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// Upstream checks a field's own type before descending into its arguments.
	@Test
	fun fieldTypeProblem_isReportedBeforeItsArgumentTypeProblems() {
		val schema = schemaOf("type Query { x(a: Obj): In } input In { b: Int } type Obj { c: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"The type of Query.x must be Output Type but got: In.",
				"The type of Query.x(a:) must be Input Type but got: Obj.",
			),
		)
	}

	@Test
	fun typePositionError_carriesTheOffendingNode() {
		val schema = schemaOf("type Query { x: In } input In { a: Int }")

		assertTrue(schema.validate().single().nodes.isNotEmpty(), "expected the error to point at the offending type reference")
	}
}
