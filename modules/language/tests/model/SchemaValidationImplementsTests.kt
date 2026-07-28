/*
 * The `implements` clause itself, as opposed to the fields it obliges a type to provide: what a type may name
 * there, how often, and the circularity it must not create.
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

// https://spec.graphql.org/draft/#sec-Interfaces.Type-Validation
class SchemaValidationImplementsTests {

	@Test
	fun objectTypeInImplementsClause_failsValidation() {
		val schema = schemaOf("type Query { x: Int } type Obj { a: Int } type T implements Obj { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type T must only implement Interface types, it cannot implement Obj."),
		)
	}

	@Test
	fun scalarInImplementsClause_failsValidation() {
		val schema = schemaOf("type Query { x: Int } type T implements Int { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type T must only implement Interface types, it cannot implement Int."),
		)
	}

	@Test
	fun unionInImplementsClause_failsValidation() {
		val schema = schemaOf("type Query { x: Int } type A { a: Int } union U = A type T implements U { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type T must only implement Interface types, it cannot implement U."),
		)
	}

	// An object naming itself is not "implementing itself" — it is naming a non-interface, which is checked first.
	@Test
	fun objectTypeImplementingItself_reportsTheNonInterfaceProblem() {
		val schema = schemaOf("type Query { x: Int } type T implements T { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type T must only implement Interface types, it cannot implement T."),
		)
	}

	@Test
	fun interfaceImplementingItself_failsValidation() {
		val schema = schemaOf("type Query { x: Int } interface I implements I { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type I cannot implement itself because it would create a circular reference."),
		)
	}

	@Test
	fun duplicateImplements_failsValidation() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I & I { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type T can only implement I once."),
		)
	}

	@Test
	fun duplicateImplements_isReportedOncePerRepetition() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I & I & I { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Type T can only implement I once.",
				"Type T can only implement I once.",
			),
		)
	}

	// Two interfaces implementing each other: neither declares the other's ancestor, so each reports the cycle.
	@Test
	fun mutuallyImplementingInterfaces_failValidation() {
		val schema = schemaOf("type Query { x: Int } interface A implements B { a: Int } interface B implements A { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Type A cannot implement B because it would create a circular reference.",
				"Type B cannot implement A because it would create a circular reference.",
			),
		)
	}

	// Naming a non-interface stops that declaration being examined further, so the fields it would oblige are
	// never checked — while a valid interface named alongside it still is.
	@Test
	fun nonInterfaceImplements_skipsItsFieldChecksButNotTheOthers() {
		val schema = schemaOf(
			"type Query { x: Int } type Obj { a: Int } interface I { i: Int } type T implements Obj & I { b: Int }",
		)

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Type T must only implement Interface types, it cannot implement Obj.",
				"Interface field I.i expected but T does not provide it.",
			),
		)
	}

	@Test
	fun duplicateImplements_skipsTheRepeatedFieldChecks() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I & I { b: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Interface field I.a expected but T does not provide it.",
				"Type T can only implement I once.",
			),
		)
	}

	@Test
	fun implementsError_carriesTheOffendingNode() {
		val schema = schemaOf("type Query { x: Int } type Obj { a: Int } type T implements Obj { a: Int }")

		assertTrue(schema.validate().single().nodes.isNotEmpty(), "expected the error to point at the offending interface reference")
	}
}
