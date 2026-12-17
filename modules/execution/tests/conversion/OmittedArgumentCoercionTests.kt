package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GFieldResolver
import io.fluidsonic.graphql.GSchema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// These tests deliberately use the `execute(document: GDocument)` overload, which does not validate,
// so that they exercise argument coercion itself rather than the validation rules.
//
// An argument or input object field that is not supplied, has no default value and accepts null must be
// *absent* from the coerced map rather than present as null or reported as missing.
// https://spec.graphql.org/draft/#sec-Coercing-Field-Arguments
// https://spec.graphql.org/draft/#CoerceArgumentValues()
// https://spec.graphql.org/draft/#sec-Input-Objects.Input-Coercion
class OmittedArgumentCoercionTests {

	@Test
	fun testNullableArgumentWithoutDefault_isOmitted() = runTest {
		assertEquals(actual = coerceArguments(document = "{ nullable }"), expected = emptyMap())
	}

	@Test
	fun testNullableArgumentWithDefault_usesDefault() = runTest {
		assertEquals(actual = coerceArguments(document = "{ defaulted }"), expected = mapOf("input" to 42))
	}

	@Test
	fun testNonNullArgumentWithoutDefault_isRejected() = runTest {
		val result = executor { }.execute(GDocument.parse("{ required }").valueOrThrow())

		assertErrors(
			expected = listOf(
				"""
					A value of type 'Int!' must be provided for argument 'input'.

					<document>:1:3
					1 | { required }
					  |   ^
				""",
			),
			actual = result.errors,
		)
	}

	@Test
	fun testOmittedNullableInputObjectField_isOmitted() = runTest {
		assertEquals(
			actual = coerceArguments(document = "{ object(input: { a: 1 }) }"),
			expected = mapOf("input" to mapOf("a" to 1)),
		)
	}

	// --- an argument bound to a variable the request did not provide ---

	// A variable the request did not provide leaves hasValue unset, so `CoerceArgumentValues()` reaches its
	// "if hasValue is not true and defaultValue does not exist, continue" step: the entry is absent, exactly as
	// for an omitted literal. graphql@17.0.2 answers `keys=[]` for the same input.
	// https://spec.graphql.org/draft/#CoerceArgumentValues()
	@Test
	fun testUnprovidedVariableForNullableArgumentWithoutDefault_isOmitted() = runTest {
		assertEquals(
			actual = coerceArguments(document = "query(\$x: Int) { nullableInt(input: \$x) }"),
			expected = emptyMap(),
		)
	}

	// The argument's own default applies once the unprovided variable contributes nothing.
	// graphql@17.0.2: `args={"input":42}`.
	// https://spec.graphql.org/draft/#CoerceArgumentValues()
	@Test
	fun testUnprovidedVariableForArgumentWithDefault_usesDefault() = runTest {
		assertEquals(
			actual = coerceArguments(document = "query(\$x: Int) { defaulted(input: \$x) }"),
			expected = mapOf("input" to 42),
		)
	}

	// An explicitly provided null sets hasValue, so the default must NOT win — the null is the value.
	// graphql@17.0.2: `args={"input":null}` with `hasInput=true`.
	// https://spec.graphql.org/draft/#CoerceArgumentValues()
	@Test
	fun testProvidedNullVariableOverridesDefault() = runTest {
		assertEquals(
			actual = coerceArguments(document = "query(\$x: Int) { defaulted(input: \$x) }", variableValues = mapOf("x" to null)),
			expected = mapOf("input" to null),
		)
	}

	// A default value of the literal `null` is a value, so the entry is *present* and null — the step's
	// "(including null)" parenthetical. The key assertion is what separates that from absence.
	// graphql@17.0.2: `args={"input":null}` with `hasInput=true`.
	// https://spec.graphql.org/draft/#CoerceArgumentValues()
	@Test
	fun testNullDefaultValueYieldsPresentNull() = runTest {
		val arguments = coerceArguments(document = "{ defaultedNull }")

		assertTrue(arguments.containsKey("input"), "expected the 'input' key to be present but got: $arguments")
		assertEquals(actual = arguments, expected = mapOf("input" to null))
	}

	// The same absence rule applies one level down, to an input object field bound to an unprovided variable.
	// graphql@17.0.2: `args={"input":{"b":2}}`.
	// https://spec.graphql.org/draft/#CoerceArgumentValues()
	// https://spec.graphql.org/draft/#sec-Input-Objects.Input-Coercion
	@Test
	fun testUnprovidedVariableForInputObjectField_isOmitted() = runTest {
		assertEquals(
			actual = coerceArguments(document = "query(\$x: Int) { object(input: { a: \$x, b: 2 }) }"),
			expected = mapOf("input" to mapOf("b" to 2)),
		)
	}

	// The guard on the absence rule: a *list element* has no name to be absent under, so an unprovided variable in
	// element position stays a null element rather than shrinking the list. graphql@17.0.2: `args={"nums":[null]}`.
	// https://spec.graphql.org/draft/#sec-List.Input-Coercion
	@Test
	fun testUnprovidedVariableForListElement_staysNull() = runTest {
		assertEquals(
			actual = coerceArguments(document = "query(\$x: Int) { list(nums: [\$x]) }"),
			expected = mapOf("nums" to listOf(null)),
		)
	}

	// --- a non-null position rejects BOTH omission and null ---

	// §3.12.1's two-part claim asserted in one place: "In addition to not accepting the value null, it also does not
	// accept omission." A change that made omission fall back to null would keep every other test here green.
	// https://spec.graphql.org/draft/#sec-Non-Null.Nullable-vs-Optional
	// §2's `NullValue` section states the same prohibition: null is not permitted where a non-null type is expected.
	// https://spec.graphql.org/draft/#sec-Null-Value
	@Test
	fun testNonNullArgumentRejectsBothOmissionAndNull() = runTest {
		val omitted = executor { }.execute("{ required }")

		assertTrue(omitted.errors.isNotEmpty(), "expected omission to be rejected")
		assertEquals(
			actual = omitted.errors.single().message,
			expected = "Selection of field 'required' is missing required argument 'input'.",
		)

		val explicitNull = executor { }.execute("{ required(input: null) }")

		assertTrue(explicitNull.errors.isNotEmpty(), "expected an explicit null to be rejected")
		assertEquals(actual = explicitNull.errors.single().message, expected = "Type 'Int' does not allow value 'null'.")

		assertEquals(actual = coerceArguments(document = "{ required(input: 1) }"), expected = mapOf("input" to 1))
	}

	// "If the value is null, throw a field error." A variable whose RUNTIME value is null is a null at a non-null
	// position just as a literal null is, so it must be rejected rather than passed through.
	//
	// graphql@17.0.2 answers `Argument "Query.fieldWithNonNullArg(nonNullArg:)" has invalid value: Expected variable
	// "$var" provided to non-null type "String!" not to be null.` with `data.fieldWithNonNullArg = null` — an
	// execution error, not a request error, per §6.4.1's "treated instead as an execution error".
	// https://spec.graphql.org/draft/#sec-Non-Null.Input-Coercion
	@Test
	fun testNullVariableForNonNullArgument_isRejected() = runTest {
		val result = executor { }.execute(
			document = GDocument.parse("query(\$x: Int) { required(input: \$x) }").valueOrThrow(),
			variableValues = mapOf("x" to null),
		)

		assertEquals(actual = result.errors.size, expected = 1, message = "expected exactly one error but got: ${result.errors}")
		assertEquals(actual = result.errors.single().isRequestError, expected = false)
		assertTrue(
			result.errors.single().message.lineSequence().first().let { "'input'" in it && "'Int!'" in it },
			"expected the message to name argument 'input' and type 'Int!' but got: ${result.errors.single().message}",
		)
	}

	// The already-correct half, which nothing pinned: an *unprovided* variable at a non-null position is rejected too.
	// https://spec.graphql.org/draft/#sec-Non-Null.Input-Coercion
	@Test
	fun testUnprovidedVariableForNonNullArgument_isRejected() = runTest {
		val result = executor { }.execute(GDocument.parse("query(\$x: Int) { required(input: \$x) }").valueOrThrow())

		assertEquals(actual = result.errors.size, expected = 1, message = "expected exactly one error but got: ${result.errors}")
		assertEquals(actual = result.errors.single().isRequestError, expected = false)
	}

	// The same rule one level down, at a non-null input object *field*.
	// https://spec.graphql.org/draft/#sec-Non-Null.Input-Coercion
	@Test
	fun testNullVariableForNonNullInputObjectField_isRejected() = runTest {
		val result = executor { }.execute(
			document = GDocument.parse("query(\$x: Int) { objectRequired(input: { a: \$x }) }").valueOrThrow(),
			variableValues = mapOf("x" to null),
		)

		assertEquals(actual = result.errors.size, expected = 1, message = "expected exactly one error but got: ${result.errors}")
		assertEquals(actual = result.errors.single().isRequestError, expected = false)
		assertTrue(
			result.errors.single().message.lineSequence().first().let { "'a'" in it && "'Int!'" in it },
			"expected the message to name field 'a' and type 'Int!' but got: ${result.errors.single().message}",
		)
	}

	// https://spec.graphql.org/draft/#sec-Non-Null.Input-Coercion
	@Test
	fun testUnprovidedVariableForNonNullInputObjectField_isRejected() = runTest {
		val result = executor { }.execute(GDocument.parse("query(\$x: Int) { objectRequired(input: { a: \$x }) }").valueOrThrow())

		assertEquals(actual = result.errors.size, expected = 1, message = "expected exactly one error but got: ${result.errors}")
		assertEquals(actual = result.errors.single().isRequestError, expected = false)
	}

	// §3.12.2's second sentence: a non-null type coerces with the type it wraps, so both the accepting and the
	// rejecting answer come from `Int` rather than from `Int!`.
	// https://spec.graphql.org/draft/#sec-Non-Null.Input-Coercion
	@Test
	fun testNonNullArgumentCoercesWithTheWrappedType() = runTest {
		assertEquals(actual = coerceArguments(document = "{ required(input: 5) }"), expected = mapOf("input" to 5))

		val result = executor { }.execute(GDocument.parse("""{ required(input: "nope") }""").valueOrThrow())

		assertEquals(
			actual = result.errors.single().message.lineSequence().first(),
			expected = """String value is not valid for type 'Int' in argument 'input' with type 'Int!' """ +
				"""(Int cannot represent non-integer value: "nope").""",
		)
	}

	// --- literals that cannot be coerced ---

	// https://spec.graphql.org/draft/#CoerceArgumentValues()
	@Test
	fun testNullLiteralForNonNullArgument_isRejected() = runTest {
		val result = executor { }.execute(GDocument.parse("{ required(input: null) }").valueOrThrow())

		assertErrors(
			expected = listOf(
				"""
					Null value is not valid for argument 'input' with type 'Int!'.
					The invalid value is: null

					<document>:1:19
					1 | { required(input: null) }
					  |                   ^
				""",
			),
			actual = result.errors,
		)
	}

	// "Any request error raised as a result of input coercion during CoerceArgumentValues() should be treated
	// instead as an execution error" — so the field becomes null and the sibling still resolves, rather than the
	// whole request failing. graphql@17.0.2 answers `data: {"defaulted":null}` with one error at `path=["defaulted"]`.
	// https://spec.graphql.org/draft/#sec-Coercing-Field-Arguments
	// https://spec.graphql.org/draft/#CoerceArgumentValues()
	@Test
	fun testUncoercibleLiteral_isAnExecutionError() = runTest {
		val executor = executor { }
		val result = executor.execute(GDocument.parse("""{ nullable defaulted(input: "nope") }""").valueOrThrow())
		val serialized = executor.serializeResult(result)

		assertEquals(
			actual = serialized["data"],
			expected = mapOf("nullable" to "resolved", "defaulted" to null),
		)
		assertEquals(actual = result.errors.size, expected = 1, message = "expected exactly one error but got: ${result.errors}")
		assertEquals(actual = result.errors.single().isRequestError, expected = false)
		assertEquals(
			actual = result.errors.single().message.lineSequence().first(),
			expected = """String value is not valid for argument 'input' with type 'Int' (Int cannot represent non-integer value: "nope").""",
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
			|input Input {
			|   a: Int
			|   b: Int
			|}
			|
			|# A separate type rather than a non-null field on `Input`: the absence tests above deliberately omit
			|# `Input.a`, so making it non-null would invalidate their subject rather than extend coverage.
			|input RequiredInput {
			|   a: Int!
			|}
			|
			|type Query {
			|   nullable(input: Input): String
			|   nullableInt(input: Int): String
			|   defaulted(input: Int = 42): String
			|   defaultedNull(input: Int = null): String
			|   list(nums: [Int]): String
			|   object(input: Input): String
			|   objectRequired(input: RequiredInput): String
			|   required(input: Int!): String
			|}
			""".trimMargin(),
		).valueOrThrow()
	}
}
