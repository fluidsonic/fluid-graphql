/*
 * A union is a choice between concrete object types, so a member that is not an object type and a member
 * included twice are both reported by `GSchema.validate()`, as they are by graphql-js's `validateSchema()`.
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

// https://spec.graphql.org/draft/#sec-Unions.Type-Validation
class SchemaValidationUnionTests {

	@Test
	fun interfaceUnionMember_failsValidation() {
		val schema = schemaOf("type Query { u: U } union U = I interface I { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Union type U can only include Object types, it cannot include I."),
		)
	}

	@Test
	fun scalarUnionMember_failsValidation() {
		val schema = schemaOf("type Query { u: U } union U = Int")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Union type U can only include Object types, it cannot include Int."),
		)
	}

	@Test
	fun enumUnionMember_failsValidation() {
		val schema = schemaOf("type Query { u: U } union U = E enum E { A }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Union type U can only include Object types, it cannot include E."),
		)
	}

	@Test
	fun inputObjectUnionMember_failsValidation() {
		val schema = schemaOf("type Query { u: U x(a: In): Int } union U = In input In { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Union type U can only include Object types, it cannot include In."),
		)
	}

	@Test
	fun unionUnionMember_failsValidation() {
		val schema = schemaOf("type Query { u: U } type A { a: Int } union V = A union U = V")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Union type U can only include Object types, it cannot include V."),
		)
	}

	@Test
	fun duplicateUnionMember_failsValidation() {
		val schema = schemaOf("type Query { u: U } type A { a: Int } union U = A | A")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Union type U can only include type A once."),
		)
	}

	@Test
	fun objectUnionMembers_areValid() {
		val schema = schemaOf("type Query { u: U } type A { a: Int } type B { b: Int } union U = A | B")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// A repeated member is reported at its second occurrence and then skipped, so a non-object type included
	// twice yields one non-object error for the first occurrence and one duplication error for the second.
	@Test
	fun duplicateNonObjectMember_reportsBothProblemsOnce() {
		val schema = schemaOf("type Query { u: U } interface I { a: Int } union U = I | I")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Union type U can only include Object types, it cannot include I.",
				"Union type U can only include type I once.",
			),
		)
	}

	@Test
	fun unionMembers_areReportedInDeclarationOrder() {
		val schema = schemaOf("type Query { u: U } interface I { a: Int } type A { a: Int } union U = A | A | I")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Union type U can only include type A once.",
				"Union type U can only include Object types, it cannot include I.",
			),
		)
	}

	@Test
	fun unionMemberError_carriesTheOffendingNode() {
		val schema = schemaOf("type Query { u: U } union U = Int")

		assertTrue(schema.validate().single().nodes.isNotEmpty(), "expected the error to point at the offending member type")
	}

	// `validateUnionMembers` reads the MERGED union, which is what makes it the extension rule too: a member an
	// extension contributes is in `possibleTypes` by the time the walk runs, so §3.8.3's clauses 2 and 3 need no
	// separate check. Every expected string below is verbatim graphql@17.0.2 output.
	// https://spec.graphql.org/draft/#sec-Union-Extensions.Type-Validation
	@Test
	fun unionExtensionRepeatingABaseMember_failsValidation() {
		val schema = schemaOf("type Query { u: U } type A { a: Int } union U = A extend union U = A")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Union type U can only include type A once."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Union-Extensions.Type-Validation
	@Test
	fun unionExtensionRepeatingItsOwnMember_failsValidation() {
		val schema = schemaOf("type Query { u: U } type A { a: Int } type B { b: Int } union U = B extend union U = A | A")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Union type U can only include type A once."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Union-Extensions.Type-Validation
	@Test
	fun twoUnionExtensionsAddingTheSameMember_failsValidation() {
		val schema = schemaOf("type Query { u: U } type A { a: Int } type B { b: Int } union U = B extend union U = A extend union U = A")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Union type U can only include type A once."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Union-Extensions.Type-Validation
	@Test
	fun nonObjectMemberInAUnionExtension_failsValidation() {
		val schema = schemaOf("type Query { u: U } type A { a: Int } interface I { a: Int } union U = A extend union U = I")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Union type U can only include Object types, it cannot include I."),
		)
	}
}
