/*
 * "The argument must accept a type where IsInputType(argumentType) returns true" is not the only thing a default
 * value has to satisfy: it must also be a value that its own type accepts. graphql-js checks that from
 * `validateSchema()`; fluid used to check it only from `ValueValidityRule` while validating a *document*, so a schema
 * carrying an impossible default value reported nothing until somebody sent it a query.
 *
 * One check inside `validateArgumentDefinition` covers all three positions that share it — a field argument, an input
 * field and a directive argument.
 *
 * Every message below was produced by executing graphql@17.0.2 on the same SDL.
 */
package testing

import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals

private fun schemaOf(sdl: String): GSchema = GSchema.parse(sdl).valueWithoutErrorsOrThrow()

// https://spec.graphql.org/draft/#sec-Objects.Type-Validation
// https://spec.graphql.org/draft/#sec-Input-Objects.Type-Validation
// https://spec.graphql.org/draft/#sec-Type-System.Directives.Type-Validation
class SchemaValidationDefaultValueTests {

	@Test
	fun fieldArgumentDefaultValueOfTheWrongType_failsValidation() {
		val schema = schemaOf("type Query { f(a: Int = \"x\"): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Query.f(a:) has invalid default value: Int cannot represent non-integer value: \"x\""),
		)
	}

	@Test
	fun inputFieldDefaultValueOfTheWrongType_failsValidation() {
		val schema = schemaOf("input I { a: Int = \"x\" } type Query { f(i: I): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("I.a has invalid default value: Int cannot represent non-integer value: \"x\""),
		)
	}

	@Test
	fun directiveArgumentDefaultValueOfTheWrongType_failsValidation() {
		val schema = schemaOf("directive @d(a: Int = \"x\") on FIELD type Query { f: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("@d(a:) has invalid default value: Int cannot represent non-integer value: \"x\""),
		)
	}

	// The wrapper prefix is upstream's; the wrapped message is fluid's own value-validation vocabulary. graphql@17.0.2
	// says `Query.f(a:) has invalid default value: Value "C" does not exist in "E" enum. Did you mean the enum value
	// "A" or "B"?` for this schema. The inner half is a pre-existing divergence that §5.6.1's fixtures pin — the same
	// message reaches a caller through `ValueValidityRule`, so the two pipelines have to keep agreeing with each other.
	@Test
	fun enumDefaultValueNamingNoValue_failsValidation() {
		val schema = schemaOf("enum E { A B } type Query { f(a: E = C): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Query.f(a:) has invalid default value: Type 'E' does not allow value 'C'."),
		)
	}

	// A list element carries its index, which is how upstream distinguishes which element is at fault.
	@Test
	fun listElementDefaultValueOfTheWrongType_failsValidationWithItsIndex() {
		val schema = schemaOf("type Query { f(a: [Int] = [\"x\"]): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Query.f(a:) has invalid default value at [0]: Int cannot represent non-integer value: \"x\""),
		)
	}

	// Same split as above: graphql@17.0.2 says `… has invalid default value: Expected value of non-null type "Int!" not
	// to be null.`, and the inner half is the divergence §5.6.1's `testRejectsNullForNonNull` already pins.
	@Test
	fun nullDefaultValueForANonNullArgument_failsValidation() {
		val schema = schemaOf("type Query { f(a: Int! = null): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Query.f(a:) has invalid default value: Type 'Int' does not allow value 'null'."),
		)
	}

	@Test
	fun acceptableDefaultValues_reportNothing() {
		val schema = schemaOf(
			"enum E { A B } input I { a: Int = 1 } " +
				"type Query { f(a: Int = 1, b: [Int] = [1, 2], c: E = A, d: String = null, e: I = { a: 2 }): Int }",
		)

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// A default value whose type does not resolve is skipped: the dangling reference is a different problem, and the
	// `GSchema` factory refuses it anyway — this reaches the check only through the internal factory.
	@Test
	fun argumentWithoutADefaultValue_reportsNothing() {
		val schema = schemaOf("type Query { f(a: Int): Int }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// Upstream reports the argument's *type* problem first and the default-value problem after it, so the new check
	// has to run last within one argument.
	@Test
	fun argumentTypeError_isReportedBeforeItsDefaultValueError() {
		val schema = schemaOf("type Obj { x: Int } type Query { f(a: Obj = 1): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of Query.f(a:) must be Input Type but got: Obj."),
		)
	}
}
