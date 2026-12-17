/*
 * §3.10.4's own worked shape — `input ExampleInputObject { a: String b: Int! }` from Example № 86 — walked row by
 * row over both the literal and the variable path.
 *
 * Every test uses the non-validating `execute(document: GDocument)` overload so that it exercises input coercion
 * itself rather than the validation rules that would refuse most of these documents first.
 *
 * The section's requirements, numbered as they are stated:
 *   R1 a non-object value in an input object position is a coercion failure
 *   R2 a field present with the literal `null` stays present and null
 *   R3 an omitted field with a default value takes that default
 *   R4 a whole-object variable value missing a required field fails
 *   R5 an omitted field with no default and a non-null type fails
 *   R6 a variable's own default value wins over the input field's default
 *   R7 the literal `null` at a non-null field fails
 *   R8 a field value the field's type rejects fails
 */
package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GFieldResolver
import io.fluidsonic.graphql.GSchema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// https://spec.graphql.org/draft/#sec-Input-Objects.Input-Coercion
class InputObjectCoercionTableTests {

	// R2 — "a field present with the value null" is a *present* null, not an absence. The key assertion is what
	// separates the two; the coerced map alone would not.
	@Test
	fun testPresentNullFieldStaysPresent() = runTest {
		val arguments = coerceArguments("""{ f(input: { a: null, b: 123 }) }""")

		@Suppress("UNCHECKED_CAST")
		val input = assertNotNull(arguments["input"]) as Map<String, Any?>

		assertTrue(input.containsKey("a"), "expected the 'a' key to be present but got: $input")
		assertEquals(actual = arguments, expected = mapOf("input" to mapOf("a" to null, "b" to 123)))
	}

	// R8 — the value is of the wrong type for the field it is written for.
	@Test
	fun testMistypedFieldValueIsAnExecutionError() = runTest {
		val executor = executor { }
		val result = executor.execute(GDocument.parse("""{ f(input: { a: "abc", b: "123" }) }""").valueOrThrow())

		assertEquals(actual = result.errors.size, expected = 1, message = "expected exactly one error but got: ${result.errors}")
		assertEquals(actual = result.errors.single().isRequestError, expected = false)
		assertEquals(
			actual = result.errors.single().message.lineSequence().first(),
			expected = """String value is not valid for type 'Int' in argument 'b' with type 'Int!' """ +
				"""(Int cannot represent non-integer value: "123").""",
		)
		assertEquals(actual = executor.serializeResult(result)["data"], expected = mapOf("f" to null))
	}

	// R5 — a required field omitted entirely.
	@Test
	fun testMissingRequiredFieldIsAnExecutionError() = runTest {
		val result = executor { }.execute(GDocument.parse("""{ f(input: { a: "abc" }) }""").valueOrThrow())

		assertEquals(actual = result.errors.size, expected = 1, message = "expected exactly one error but got: ${result.errors}")
		assertEquals(actual = result.errors.single().isRequestError, expected = false)
		assertEquals(
			actual = result.errors.single().message.lineSequence().first(),
			expected = "A value of type 'Int!' must be provided for argument 'b'.",
		)
	}

	// R7 — the literal `null` at a non-null field.
	@Test
	fun testNullLiteralForRequiredFieldIsAnExecutionError() = runTest {
		val result = executor { }.execute(GDocument.parse("""{ f(input: { a: "abc", b: null }) }""").valueOrThrow())

		assertEquals(actual = result.errors.size, expected = 1, message = "expected exactly one error but got: ${result.errors}")
		assertEquals(actual = result.errors.single().isRequestError, expected = false)
		assertEquals(
			actual = result.errors.single().message.lineSequence().first(),
			expected = "Null value is not valid for argument 'b' with type 'Int!'.",
		)
	}

	// R1, literal — a scalar literal where an input object belongs. An execution error, since the failure happens
	// while coercing a field's arguments.
	@Test
	fun testNonObjectLiteralIsAnExecutionError() = runTest {
		val result = executor { }.execute(GDocument.parse("""{ f(input: "abc123") }""").valueOrThrow())

		assertEquals(actual = result.errors.size, expected = 1, message = "expected exactly one error but got: ${result.errors}")
		assertEquals(actual = result.errors.single().isRequestError, expected = false)
		assertEquals(
			actual = result.errors.single().message.lineSequence().first(),
			expected = "String value is not valid for argument 'input' with type 'ExampleInputObject'.",
		)
	}

	// R1, variable — the same shape reached through a variable value instead, which is a REQUEST error: coercing
	// variable values happens before execution begins, so there is no `data` key at all.
	@Test
	fun testNonObjectVariableValueIsARequestError() = runTest {
		val executor = executor { }
		val result = executor.execute(
			document = GDocument.parse("query q(\$v: ExampleInputObject) { f(input: \$v) }").valueOrThrow(),
			variableValues = mapOf("v" to "abc123"),
		)

		assertFalse(executor.serializeResult(result).containsKey("data"), "expected no 'data' key")
		assertEquals(actual = result.errors.size, expected = 1, message = "expected exactly one error but got: ${result.errors}")
		assertEquals(actual = result.errors.single().isRequestError, expected = true)
		assertEquals(
			actual = result.errors.single().message.lineSequence().first(),
			expected = "String value is not valid for variable 'v' with type 'ExampleInputObject'.",
		)
	}

	// R4 — a whole-object variable value that omits a required field.
	@Test
	fun testWholeVariableMissingRequiredFieldIsARequestError() = runTest {
		val executor = executor { }
		val result = executor.execute(
			document = GDocument.parse("query q(\$v: ExampleInputObject) { f(input: \$v) }").valueOrThrow(),
			variableValues = mapOf("v" to mapOf("a" to "abc")),
		)

		assertFalse(executor.serializeResult(result).containsKey("data"), "expected no 'data' key")
		assertEquals(actual = result.errors.size, expected = 1, message = "expected exactly one error but got: ${result.errors}")
		assertEquals(actual = result.errors.single().isRequestError, expected = true)
		assertEquals(
			actual = result.errors.single().message.lineSequence().first(),
			expected = "A value must be provided for variable 'v.b' of type 'Int!'.",
		)
	}

	// "The unordered map must not contain any entries with names not defined by a field of this input object type,
	// otherwise a request error must be raised." Stated of the coerced input, so it holds for a *literal* just as it
	// does for a variable's runtime map — `VariableInputConverter` has always enforced it on its own path.
	@Test
	fun testUnknownLiteralFieldIsAnError() = runTest {
		val result = executor { }.execute(GDocument.parse("""{ f(input: { b: 123, c: "xyz" }) }""").valueOrThrow())

		assertTrue(result.errors.isNotEmpty(), "expected the unknown field 'c' to be rejected")
		assertTrue(
			result.errors.any { "'c'" in it.message },
			"expected an error naming the unknown field 'c' but got: ${result.errors.map { it.message }}",
		)
	}

	// A null runtime value bound to a non-null input object field. Regression guard for the `containsKey` arm of
	// `coerceVariableValue`, which used to pass such a null straight through.
	// https://spec.graphql.org/draft/#sec-Non-Null.Input-Coercion
	@Test
	fun testNullVariableForRequiredFieldIsAnError() = runTest {
		val result = executor { }.execute(
			document = GDocument.parse("query q(\$v: Int) { f(input: { b: \$v }) }").valueOrThrow(),
			variableValues = mapOf("v" to null),
		)

		assertTrue(result.errors.isNotEmpty(), "expected a null variable at a non-null field to be rejected")
	}

	// R3 — an omitted field with a default value takes that default.
	@Test
	fun testOmittedFieldTakesItsDefaultValue() = runTest {
		assertEquals(
			actual = coerceArguments("""{ d(input: { c: "x" }) }"""),
			expected = mapOf("input" to mapOf("b" to 9, "c" to "x")),
		)
	}

	// R6 — the *variable's* default value wins when the variable definition has one …
	@Test
	fun testVariableDefaultValueWinsOverTheFieldDefault() = runTest {
		assertEquals(
			actual = coerceArguments("query q(\$v: Int = 5) { d(input: { b: \$v }) }"),
			expected = mapOf("input" to mapOf("b" to 5)),
		)
	}

	// … and the input field's default applies when it does not.
	@Test
	fun testFieldDefaultAppliesWhenTheVariableHasNoDefault() = runTest {
		assertEquals(
			actual = coerceArguments("query q(\$v: Int) { d(input: { b: \$v }) }"),
			expected = mapOf("input" to mapOf("b" to 9)),
		)
	}

	private suspend fun coerceArguments(document: String, variableValues: Map<String, Any?> = emptyMap()): Map<String, Any?> {
		var arguments: Map<String, Any?>? = null
		val result = executor { arguments = it }.execute(
			document = GDocument.parse(document).valueOrThrow(),
			variableValues = variableValues,
		)

		assertErrors(expected = emptyList(), actual = result.errors)

		return assertNotNull(arguments, "The field resolver was not invoked.")
	}

	private fun executor(captureArguments: (Map<String, Any?>) -> Unit): GExecutor = GExecutor.default(
		schema = schema,
		fieldResolver = GFieldResolver<Any> {
			captureArguments(arguments)

			"resolved"
		},
	)

	private companion object {

		val schema: GSchema = GSchema.parse(
			"""
			|input ExampleInputObject {
			|   a: String
			|   b: Int!
			|}
			|
			|input Defaulted {
			|   b: Int = 9
			|   c: String
			|}
			|
			|type Query {
			|   f(input: ExampleInputObject): String
			|   d(input: Defaulted): String
			|}
			""".trimMargin(),
		).valueOrThrow()
	}
}
