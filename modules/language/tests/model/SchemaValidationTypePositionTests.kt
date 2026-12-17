/*
 * An output position accepts a scalar, object, interface, union or enum; an input position accepts a scalar,
 * enum or input object. Using one where the other belongs is reported by `GSchema.validate()`, as it is by
 * graphql-js's `validateSchema()`.
 *
 * Every message below was produced by executing graphql@17.0.2.
 */
package testing

import io.fluidsonic.graphql.GListType
import io.fluidsonic.graphql.GNonNullType
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private fun schemaOf(sdl: String): GSchema = GSchema.parse(sdl).valueWithoutErrorsOrThrow()

// https://spec.graphql.org/draft/#sec-Input-and-Output-Types
// https://spec.graphql.org/draft/#sec-Objects.Input-Coercion
// https://spec.graphql.org/draft/#sec-Interfaces.Input-Coercion
// https://spec.graphql.org/draft/#sec-Unions.Input-Coercion
// https://spec.graphql.org/draft/#sec-Input-Objects.Result-Coercion
// https://spec.graphql.org/draft/#sec-Field-Arguments
// https://spec.graphql.org/draft/#IsInputType()
// https://spec.graphql.org/draft/#IsOutputType()
class SchemaValidationTypePositionTests {

	// §3.4.3 states IsInputType() and IsOutputType() as formal algorithms, including the clause that unwraps a list or
	// non-null and asks about the wrapped type. This is the whole eight-by-two table, wrapped and unwrapped.
	//
	// Every cell was produced by executing graphql@17.0.2's isInputType()/isOutputType() on the same schema.
	@Test
	fun isInputTypeAndIsOutputType_matchTheFormalSpecificationForEveryKind() {
		val schema = GSchema.parse(
			"scalar Cust enum E { A } input In { a: Int } interface I { a: Int } type Obj implements I { a: Int } " +
				"type Other { b: Int } union U = Obj | Other type Query { a: Int, o: Obj, u: U, i: I, e: E, c: Cust, f(x: In): Int }",
		).valueWithoutErrorsOrThrow()

		val expected = mapOf(
			"Cust" to (true to true),
			"E" to (true to true),
			"In" to (true to false),
			"I" to (false to true),
			"Obj" to (false to true),
			"U" to (false to true),
			"Int" to (true to true),
			"String" to (true to true),
		)

		val types = expected.keys.associateWith { name -> assertNotNull(schema.resolveType(name), "expected the schema to resolve '$name'") }

		assertEquals(actual = types.mapValues { (_, type) -> type.isInputType() to type.isOutputType() }, expected = expected)

		// The recursion clause: wrapping changes nothing about either answer.
		assertEquals(
			actual = types.mapValues { (_, type) ->
				val wrapped = GNonNullType(GListType(type))

				wrapped.isInputType() to wrapped.isOutputType()
			},
			expected = expected,
		)
	}

	// "Scalar … can be used as both input types and output types" — asserted for Enum by `enumIsValidInBothPositions`
	// but not, until now, for a custom scalar.
	@Test
	fun scalarIsValidInBothPositions() {
		val schema = GSchema.parse("type Query { x(a: Cust): Cust } scalar Cust").valueWithoutErrorsOrThrow()

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// The ban on an object in an input position reaches through list and non-null wrappers, which is §3.4.3's
	// recursion clause applied to the object case.
	// https://spec.graphql.org/draft/#sec-Objects.Input-Coercion
	@Test
	fun wrappedObjectInFieldArgumentPosition_reportsTheWrappedType() {
		val schema = schemaOf("type Obj { a: Int } type Query { x(a: [Obj!]!): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of Query.x(a:) must be Input Type but got: [Obj!]!."),
		)
	}

	// §3.10.3 Result Coercion is a single sentence — an input object "is only used as an input type" and so cannot
	// be a field's return type — and this is where it becomes a validation error.
	// https://spec.graphql.org/draft/#sec-Input-Objects.Result-Coercion
	@Test
	fun inputObjectInFieldTypePosition_failsValidation() {
		val schema = schemaOf("type Query { x: In } input In { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of Query.x must be Output Type but got: In."),
		)
	}

	// §3.7's "the field must have a type where IsOutputType(fieldType) returns true", reached through an interface.
	// https://spec.graphql.org/draft/#sec-Interfaces
	// https://spec.graphql.org/draft/#sec-Input-Objects.Result-Coercion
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

	// The second input position §3.7.2's "not a valid input type" reaches, alongside the field argument above.
	// https://spec.graphql.org/draft/#sec-Interfaces.Input-Coercion
	@Test
	fun interfaceInInputFieldPosition_failsValidation() {
		val schema = schemaOf("type Query { f(a: In): Int } input In { b: I } interface I { x: Int } type T implements I { x: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of In.b must be Input Type but got: I."),
		)
	}

	// §3.7.5 requirement 7 — the same IsInputType clause, with an interface field's argument as the subject.
	// https://spec.graphql.org/draft/#sec-Interfaces.Type-Validation
	@Test
	fun objectInInterfaceFieldArgumentPosition_failsValidation() {
		val schema = schemaOf("type Query { x: Int } type O { z: Int } interface I { f(y: O): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of I.f(y:) must be Input Type but got: O."),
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

	// The second input position §3.8.2's "not a valid input type" reaches.
	// https://spec.graphql.org/draft/#sec-Unions.Input-Coercion
	@Test
	fun unionInInputFieldPosition_failsValidation() {
		val schema = schemaOf("type Query { f(a: In): Int } input In { b: U } type A { x: Int } union U = A")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of In.b must be Input Type but got: U."),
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
