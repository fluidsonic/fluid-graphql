package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GFieldResolver
import io.fluidsonic.graphql.GSchema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// These tests deliberately use the `execute(document: GDocument)` overload, which does not validate,
// so that they exercise input coercion itself rather than the validation rules.
//
// Note: `singleOneOf` takes a OneOf Input Object that declares a single field. That is a leftover from
// when `NodeInputConverter` rejected every omitted nullable input field; both coercion paths now drop
// absent fields, so a two-field type would serve the accepting cases just as well.
// https://spec.graphql.org/draft/#sec-OneOf-Input-Objects.Input-Coercion
class OneOfDirectiveCoercionTests {

	@Test
	fun testLiteral_rejectsMultipleFields() = runTest {
		assertCoercionError(
			document = "{ field(input: { a: 1, b: 2 }) }",
			expectedError = """
				Within OneOf Input Object type "OneOfInput", exactly one field must be specified, and the value for that field must be non-null.

				<document>:1:16
				1 | { field(input: { a: 1, b: 2 }) }
				  |                ^
			""",
		)
	}

	@Test
	fun testLiteral_rejectsNoField() = runTest {
		assertCoercionError(
			document = "{ singleOneOf(input: {}) }",
			expectedError = """
				Within OneOf Input Object type "SingleOneOfInput", exactly one field must be specified, and the value for that field must be non-null.

				<document>:1:22
				1 | { singleOneOf(input: {}) }
				  |                      ^
			""",
		)
	}

	@Test
	fun testLiteral_rejectsNullField() = runTest {
		assertCoercionError(
			document = "{ singleOneOf(input: { a: null }) }",
			expectedError = """
				Within OneOf Input Object type "SingleOneOfInput", exactly one field must be specified, and the value for that field must be non-null.

				<document>:1:22
				1 | { singleOneOf(input: { a: null }) }
				  |                      ^
			""",
		)
	}

	// The single field is present syntactically, so only its runtime value can violate the constraint.
	@Test
	fun testLiteral_rejectsFieldWhoseVariableIsNull() = runTest {
		assertCoercionError(
			document = "query someQuery(${'$'}a: Int) { singleOneOf(input: { a: ${'$'}a }) }",
			variableValues = mapOf("a" to null),
			expectedError = """
				Expected variable "${'$'}a" provided to field "a" for OneOf Input Object type "SingleOneOfInput" not to be null.

				<document>:1:47
				1 | query someQuery(${'$'}a: Int) { singleOneOf(input: { a: ${'$'}a }) }
				  |                                               ^
			""",
		)
	}

	@Test
	fun testLiteral_rejectsFieldWhoseVariableIsAbsent() = runTest {
		assertCoercionError(
			document = "query someQuery(${'$'}a: Int) { singleOneOf(input: { a: ${'$'}a }) }",
			expectedError = """
				Expected variable "${'$'}a" provided to field "a" for OneOf Input Object type "SingleOneOfInput" to provide a runtime value.

				<document>:1:47
				1 | query someQuery(${'$'}a: Int) { singleOneOf(input: { a: ${'$'}a }) }
				  |                                               ^
			""",
		)
	}

	@Test
	fun testLiteral_acceptsExactlyOneNonNullField() = runTest {
		assertCoercionSuccess(document = "{ singleOneOf(input: { a: 1 }) }", expected = mapOf("singleOneOf" to "resolved"))
	}

	@Test
	fun testVariable_rejectsMultipleFields() = runTest {
		assertCoercionError(
			document = "query someQuery(${'$'}input: OneOfInput) { field(input: ${'$'}input) }",
			variableValues = mapOf("input" to mapOf("a" to 1, "b" to 2)),
			expectedError = """
				Within OneOf Input Object type "OneOfInput", exactly one field must be specified, and the value for that field must be non-null.

				<document>:1:17
				1 | query someQuery(${'$'}input: OneOfInput) { field(input: ${'$'}input) }
				  |                 ^
			""",
		)
	}

	@Test
	fun testVariable_rejectsNoField() = runTest {
		assertCoercionError(
			document = "query someQuery(${'$'}input: OneOfInput) { field(input: ${'$'}input) }",
			variableValues = mapOf("input" to emptyMap<String, Any?>()),
			expectedError = """
				Within OneOf Input Object type "OneOfInput", exactly one field must be specified, and the value for that field must be non-null.

				<document>:1:17
				1 | query someQuery(${'$'}input: OneOfInput) { field(input: ${'$'}input) }
				  |                 ^
			""",
		)
	}

	@Test
	fun testVariable_rejectsNullField() = runTest {
		assertCoercionError(
			document = "query someQuery(${'$'}input: OneOfInput) { field(input: ${'$'}input) }",
			variableValues = mapOf("input" to mapOf("a" to null)),
			expectedError = """
				Within OneOf Input Object type "OneOfInput", exactly one field must be specified, and the value for that field must be non-null.

				<document>:1:17
				1 | query someQuery(${'$'}input: OneOfInput) { field(input: ${'$'}input) }
				  |                 ^
			""",
		)
	}

	@Test
	fun testVariable_acceptsExactlyOneNonNullField() = runTest {
		assertCoercionSuccess(
			document = "query someQuery(${'$'}input: OneOfInput) { field(input: ${'$'}input) }",
			variableValues = mapOf("input" to mapOf("a" to 1)),
			expected = mapOf("field" to "resolved"),
		)
	}

	@Test
	fun testPlainInputObject_acceptsMultipleFields() = runTest {
		assertCoercionSuccess(document = "{ plain(input: { a: 1, b: 2 }) }", expected = mapOf("plain" to "resolved"))
	}

	// §3.10's inherited clause, which a `@oneOf` type is not exempt from: an entry naming no field of the type is an
	// error. Before `NodeInputConverter.rejectUnknownFields` landed the literal path silently dropped it and answered
	// `data={field=resolved}` with a coerced `{input={}}` — the red was observed on the equivalent plain-input shape
	// in InputObjectCoercionTableTests, which is the same code path.
	// https://spec.graphql.org/draft/#sec-Input-Objects.Input-Coercion
	@Test
	fun testLiteral_rejectsOnlyUnknownField() = runTest {
		val result = executor().execute(GDocument.parse("{ field(input: { zzz: 1 }) }").valueOrThrow())

		assertEquals(actual = result.errors.size, expected = 1, message = "expected exactly one error but got: ${result.errors}")
		assertEquals(actual = result.errors.single().isRequestError, expected = false)
		assertTrue(
			"'zzz'" in result.errors.single().message,
			"expected the message to name the unknown field 'zzz' but got: ${result.errors.single().message}",
		)
	}

	// Example № 87's `{ a: 456, b: "xyz" }` row. Exactly ONE error, and it is the OneOf message rather than the
	// mistyped-field one: §3.10.4.1 orders the exactly-one check "prior to construction of the coerced map", so the
	// violation is found before `a`'s value is ever coerced.
	//
	// graphql@17.0.2's coercion instead reports `at .a: String cannot represent a non string value: 456` first;
	// fluid follows the specification's own table here. Regression pin against reordering the two checks.
	@Test
	fun testLiteral_rejectsTwoFieldsWithWrongTypes() = runTest {
		assertCoercionError(
			document = """{ typed(input: { a: 456, b: "xyz" }) }""",
			expectedError = """
				Within OneOf Input Object type "TypedOneOfInput", exactly one field must be specified, and the value for that field must be non-null.

				<document>:1:16
				1 | { typed(input: { a: 456, b: "xyz" }) }
				  |                ^
			""",
		)
	}

	@Test
	fun testLiteral_rejectsOneFieldPlusExplicitNull() = runTest {
		assertCoercionError(
			document = """{ typed(input: { a: "abc", b: null }) }""",
			expectedError = """
				Within OneOf Input Object type "TypedOneOfInput", exactly one field must be specified, and the value for that field must be non-null.

				<document>:1:16
				1 | { typed(input: { a: "abc", b: null }) }
				  |                ^
			""",
		)
	}

	// Two entries are written, so the exactly-one check fails on the *literal* before either value is looked at —
	// which is why this is the shared OneOf message and not the variable-runtime-value wording upstream emits here.
	@Test
	fun testLiteral_rejectsOneFieldPlusUnprovidedVariable() = runTest {
		assertCoercionError(
			document = "query q(${'$'}b: Int) { typed(input: { a: \"abc\", b: ${'$'}b }) }",
			expectedError = """
				Within OneOf Input Object type "TypedOneOfInput", exactly one field must be specified, and the value for that field must be non-null.

				<document>:1:33
				1 | query q(${'$'}b: Int) { typed(input: { a: "abc", b: ${'$'}b }) }
				  |                                 ^
			""",
		)
	}

	@Test
	fun testLiteral_rejectsTwoVariablesWithOneProvided() = runTest {
		assertCoercionError(
			document = "query q(${'$'}a: String, ${'$'}b: Int) { typed(input: { a: ${'$'}a, b: ${'$'}b }) }",
			variableValues = mapOf("a" to "abc"),
			expectedError = """
				Within OneOf Input Object type "TypedOneOfInput", exactly one field must be specified, and the value for that field must be non-null.

				<document>:1:45
				1 | query q(${'$'}a: String, ${'$'}b: Int) { typed(input: { a: ${'$'}a, b: ${'$'}b }) }
				  |                                             ^
			""",
		)
	}

	private suspend fun assertCoercionError(document: String, variableValues: Map<String, Any?> = emptyMap(), expectedError: String) {
		val result = executor().execute(GDocument.parse(document).valueOrThrow(), variableValues = variableValues)

		assertErrors(expected = listOf(expectedError), actual = result.errors)
	}

	private suspend fun assertCoercionSuccess(document: String, variableValues: Map<String, Any?> = emptyMap(), expected: Map<String, Any?>) {
		val executor = executor()
		val result = executor.serializeResult(
			executor.execute(GDocument.parse(document).valueOrThrow(), variableValues = variableValues),
		)

		assertEquals(actual = result, expected = mapOf("data" to expected))
	}

	private fun executor(): GExecutor = GExecutor.default(
		schema = schema,
		fieldResolver = GFieldResolver<Any> { "resolved" },
	)

	private companion object {

		val schema: GSchema = GSchema.parse(
			"""
			|input OneOfInput @oneOf {
			|   a: Int
			|   b: Int
			|}
			|
			|input SingleOneOfInput @oneOf {
			|   a: Int
			|}
			|
			|# A separately typed OneOf input so that the mistyped-value rows are expressible without touching the
			|# message-exact fixtures above.
			|input TypedOneOfInput @oneOf {
			|   a: String
			|   b: Int
			|}
			|
			|input PlainInput {
			|   a: Int
			|   b: Int
			|}
			|
			|type Query {
			|   field(input: OneOfInput): String
			|   singleOneOf(input: SingleOneOfInput): String
			|   typed(input: TypedOneOfInput): String
			|   plain(input: PlainInput): String
			|}
			""".trimMargin(),
		).valueOrThrow()
	}
}
