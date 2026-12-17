/*
 * An input object whose required fields lead back to itself can never be given a value: every value would have
 * to nest another. Reported last, after every type, because it is a property of the graph rather than of one
 * definition.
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

// https://spec.graphql.org/draft/#sec-Input-Objects.Circular-References
class SchemaValidationInputObjectCycleTests {

	@Test
	fun requiredSelfReference_failsValidation() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: In! }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Input Object In cannot be provided a finite value because it references itself through fields: In.a."),
		)
	}

	@Test
	fun requiredTwoStepCycle_failsValidation() {
		val schema = schemaOf("type Query { x(a: A): Int } input A { b: B! } input B { a: A! }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Input Object A cannot be provided a finite value because it references itself through fields: A.b, B.a."),
		)
	}

	@Test
	fun requiredThreeStepCycle_failsValidation() {
		val schema = schemaOf("type Query { x(a: A): Int } input A { b: B! } input B { c: C! } input C { a: A! }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Input Object A cannot be provided a finite value because it references itself through fields: A.b, B.c, C.a.",
			),
		)
	}

	@Test
	fun nullableSelfReference_isValid() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: In }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// A list can be empty, so a required list of non-null selves still has a finite value: `{ a: [] }`.
	@Test
	fun requiredListOfNonNullSelves_isValid() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: [In!]! }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// Every required field must be satisfiable, so one other field being finite does not rescue the input object.
	@Test
	fun cycleWithAnotherFiniteField_stillFailsValidation() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: In! b: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Input Object In cannot be provided a finite value because it references itself through fields: In.a."),
		)
	}

	// A `@oneOf` input object supplies exactly one field, so any field that is not an input object rescues it —
	// and its input-object fields are targets whether or not they are non-null.
	@Test
	fun oneOfInputObject_referencingItselfNullably_failsValidation() {
		val schema = schemaOf("type Query { x(a: In): Int } input In @oneOf { a: In }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Input Object In cannot be provided a finite value because it references itself through fields: In.a."),
		)
	}

	@Test
	fun oneOfInputObject_withAScalarAlternative_isValid() {
		val schema = schemaOf("type Query { x(a: In): Int } input In @oneOf { a: In b: Int }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun twoIndependentCycles_areBothReported() {
		val schema = schemaOf("type Query { x(a: A, b: C): Int } input A { a: A! } input C { c: C! }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Input Object A cannot be provided a finite value because it references itself through fields: A.a.",
				"Input Object C cannot be provided a finite value because it references itself through fields: C.c.",
			),
		)
	}

	// An input object that merely leads into a cycle has no finite value either, but the cycle itself is reported
	// once — naming the type the path closes on, not every type that depends on it.
	@Test
	fun aTypeLeadingIntoACycle_doesNotDuplicateTheReport() {
		val schema = schemaOf("type Query { x(a: A): Int } input A { b: B! } input B { a: A! } input C { a: A! }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Input Object A cannot be provided a finite value because it references itself through fields: A.b, B.a."),
		)
	}

	// The cycle check runs after every type, so a problem with a later type is reported before it.
	@Test
	fun cycle_isReportedAfterEveryTypeProblem() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: In! } type Z { __z: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Name \"__z\" must not begin with \"__\", which is reserved by GraphQL introspection.",
				"Input Object In cannot be provided a finite value because it references itself through fields: In.a.",
			),
		)
	}

	// A non-null field of a `@oneOf` input object is not a cycle target at all: the `@oneOf` rule rejects it first,
	// and a non-null field type is not an input object type.
	@Test
	fun oneOfInputObject_withANonNullSelfReference_reportsOnlyTheOneOfProblem() {
		val schema = schemaOf("type Query { x(a: In): Int } input In @oneOf { a: In! }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("OneOf input field In.a must be nullable."),
		)
	}

	@Test
	fun cycleError_carriesTheOffendingNodes() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: In! }")

		assertTrue(schema.validate().single().nodes.isNotEmpty(), "expected the error to point at the fields forming the cycle")
	}
}
