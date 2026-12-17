/*
 * An input object field whose default value is an object literal that omits a field falls back to *that* field's
 * default — so a chain of omissions can close a loop no value could ever be built from. Distinct from the
 * required-field cycles: here the types are perfectly satisfiable and only the defaults are circular.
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

// https://spec.graphql.org/draft/#InputObjectDefaultValueHasCycle()
// https://spec.graphql.org/draft/#InputFieldDefaultValueHasCycle()
// https://spec.graphql.org/draft/#sec-Input-Objects.Type-Validation
class SchemaValidationDefaultValueCycleTests {

	@Test
	fun selfReferencingDefaultValue_failsValidation() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: In = {} }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Invalid circular reference. The default value of Input Object field In.a references itself."),
		)
	}

	@Test
	fun twoStepDefaultValueCycle_failsValidation() {
		val schema = schemaOf("type Query { x(a: A): Int } input A { b: B = {} } input B { a: A = {} }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Invalid circular reference. The default value of Input Object field A.b references itself via the default values of: B.a.",
			),
		)
	}

	@Test
	fun threeStepDefaultValueCycle_failsValidation() {
		val schema = schemaOf("type Query { x(a: A): Int } input A { b: B = {} } input B { c: C = {} } input C { a: A = {} }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Invalid circular reference. The default value of Input Object field A.b references itself via the default values of: B.c, C.a.",
			),
		)
	}

	// Spelling the field out in the literal stops the fall-back to its own default, which is what closed the loop.
	@Test
	fun defaultValueSpellingOutTheField_isValid() {
		val schema = schemaOf("type Query { x(a: A): Int } input A { b: B = { a: null } } input B { a: A = {} }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun fieldWithoutADefaultValue_isValid() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: In }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun scalarDefaultValue_isValid() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: Int = 1 }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// A list literal is descended into, so an object inside one closes the loop just as a bare object would.
	@Test
	fun defaultValueCycleThroughAListLiteral_failsValidation() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: [In] = [{}] }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Invalid circular reference. The default value of Input Object field In.a references itself."),
		)
	}

	// The walk carries its path across input objects, so the cycle is named where it closes rather than where the
	// walk started.
	@Test
	fun defaultValueCycleThroughANestedLiteral_isNamedWhereItCloses() {
		val schema = schemaOf("type Query { x(a: A): Int } input A { b: B = { c: {} } } input B { c: C = {} } input C { b: B = {} }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Invalid circular reference. The default value of Input Object field C.b references itself via the default values of: B.c.",
			),
		)
	}

	// Checked per input object, right after that type's own input fields and before any later type.
	@Test
	fun defaultValueCycle_isReportedAfterTheInputFieldProblemsOfItsOwnType() {
		val schema = schemaOf("type Query { x(a: A): Int } input A { __b: B = {} } input B { a: A = {} }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Name \"__b\" must not begin with \"__\", which is reserved by GraphQL introspection.",
				"Invalid circular reference. The default value of Input Object field A.__b references itself via the default values of: B.a.",
			),
		)
	}

	@Test
	fun defaultValueCycle_isReportedBeforeALaterTypeProblem() {
		val schema = schemaOf("type Query { x(a: A): Int } input A { b: B = {} } input B { a: A = {} } type Z { __z: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Invalid circular reference. The default value of Input Object field A.b references itself via the default values of: B.a.",
				"Name \"__z\" must not begin with \"__\", which is reserved by GraphQL introspection.",
			),
		)
	}

	// The two cycle rules are independent: a non-null self reference carrying a default violates both.
	@Test
	fun defaultValueCycle_andFiniteValueCycle_areBothReported() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: In! = {} }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Invalid circular reference. The default value of Input Object field In.a references itself.",
				"Input Object In cannot be provided a finite value because it references itself through fields: In.a.",
			),
		)
	}

	@Test
	fun defaultValueCycleError_carriesTheOffendingNodes() {
		val schema = schemaOf("type Query { x(a: In): Int } input In { a: In = {} }")

		assertTrue(schema.validate().single().nodes.isNotEmpty(), "expected the error to point at the offending default values")
	}

	// The algorithm's first step asks whether the *value supplied for the field* has a cycle, and an explicit `null` is a
	// supplied value: it breaks the chain of omissions rather than falling back to `B.a`'s own default. graphql@17.0.2
	// accepts this schema too.
	// https://spec.graphql.org/draft/#InputObjectDefaultValueHasCycle()
	@Test
	fun topLevelNullDefaultValue_isValid() {
		val schema = schemaOf("type Query { x(a: A): Int } input A { b: B = null } input B { a: A = {} }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// The "underlying named type" step of `InputFieldDefaultValueHasCycle()` unwraps *every* list and non-null wrapper,
	// not just one, and the matching literal is unwrapped in step with it. graphql@17.0.2 reports the identical message.
	// https://spec.graphql.org/draft/#InputFieldDefaultValueHasCycle()
	@Test
	fun defaultValueCycleThroughNestedListLiterals_failsValidation() {
		val schema = schemaOf("type Query { x(a: A): Int } input A { b: [[B]] = [[{}]] } input B { a: A = {} }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Invalid circular reference. The default value of Input Object field A.b references itself via the " +
					"default values of: B.a.",
			),
		)
	}
}
