package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GExecutorContextExtensionKey
import io.fluidsonic.graphql.GExecutorContextExtensionSet
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.arguments
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.validate
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull

// GraphQL Spec — Executing Requests
// https://spec.graphql.org/draft/#sec-Executing-Requests
// https://spec.graphql.org/draft/#ExecuteRequest()
// https://spec.graphql.org/draft/#GetOperation()
class ExecutingRequestsTests {

	@Test
	fun testParseErrorReturnsErrorWithNoData() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "bar" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ {"))
		// A parse failure is a request error, so the "data" key is absent entirely.
		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		assertNotNull(result["errors"])
	}

	// The document goes through the executor itself rather than through a hand-built failed `GResult`, so that the
	// executor's own validation step is what is pinned: "If the document is invalid the request must fail without
	// execution". Feeding a pre-failed result would still serialize correctly with validation deleted outright.
	// https://spec.graphql.org/draft/#sec-Validating-Requests
	@Test
	fun testValidationErrorOmitsData() = runTest {
		var resolverWasCalled = false
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) {
					resolve {
						resolverWasCalled = true
						"bar"
					}
				}
			}
		}
		val executor = GExecutor.default(schema = schema)

		// `unknownField` is not defined on `Query`, so the document fails validation while parsing cleanly.
		val result = executor.serializeResult(executor.execute("{ foo unknownField }"))

		// A validation failure is a request error, so the "data" key is absent entirely.
		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		assertNotNull(result["errors"])
		assertFalse(resolverWasCalled, "the request must fail without execution, but a field resolver ran")
	}

	@Test
	fun testSuccessfulExecution() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("hello" of String) { resolve { "world" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ hello }"))
		assertEquals(
			expected = mapOf("data" to mapOf("hello" to "world")),
			actual = result,
		)
	}

	@Test
	fun testSelectingByOperationName() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "foo-value" } }
				field("bar" of String) { resolve { "bar-value" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val document = """
			query OpFoo { foo }
			query OpBar { bar }
		""".trimIndent()
		val result = executor.serializeResult(executor.execute(document, operationName = "OpBar"))
		assertEquals(
			expected = mapOf("data" to mapOf("bar" to "bar-value")),
			actual = result,
		)
	}

	// GetOperation has three distinct outcomes and every one of them must say which it is. All three go through the
	// pre-parsed `execute(GDocument)` overload on purpose: on the `documentSource` overloads `DocumentExecutabilityRule`
	// and `AnonymousOperationExclusivityRule` both fire first and answer instead (observed: `validation errors: 2 … at
	// least one operation definition …` for the fragment-only document, and `validation errors: 1 The document must not
	// contain more than one operation …` for the anonymous-plus-named one), so the executor's own GetOperation would
	// never be reached.
	//
	// graphql@17.0.2 answers the same three-way split for the same documents, with its own wording:
	//   `query A { echo } query B { echo }` -> `Must provide operation name if query contains multiple operations.`
	//   `{ echo } query B { echo }`         -> `Must provide operation name if query contains multiple operations.`
	//   `fragment F on Query { echo }`      -> `Must provide an operation.`
	//   `query A { echo }` with name `Nope` -> `Unknown operation named "Nope".`
	// https://spec.graphql.org/draft/#GetOperation()
	@Test
	fun testErrorWhenNoOperationNameWithMultipleOps() = runTest {
		assertRequestError(
			documentSource = "query OpA { foo } query OpB { foo }",
			expectedMessage = "An operation name must be provided because the document contains multiple operations.",
		)
	}

	// The same message, and deliberately so: the document *does* contain an anonymous operation, so an error claiming
	// the absence of one would be plainly wrong. What is missing is the name that would pick one of the two.
	// https://spec.graphql.org/draft/#GetOperation()
	@Test
	fun testErrorWhenNoOperationNameWithAnonymousAndNamedOps() = runTest {
		assertRequestError(
			documentSource = "{ foo } query OpB { foo }",
			expectedMessage = "An operation name must be provided because the document contains multiple operations.",
		)
	}

	// Zero operations is a different failure from "more than one", and must not be reported as either that or as a
	// missing *anonymous* operation.
	// https://spec.graphql.org/draft/#GetOperation()
	@Test
	fun testErrorWhenDocumentContainsNoOperation() = runTest {
		assertRequestError(
			documentSource = "fragment F on Query { foo }",
			expectedMessage = "There is no operation in the document.",
		)
	}

	// https://spec.graphql.org/draft/#GetOperation()
	@Test
	fun testErrorWhenOperationNameDoesNotMatch() = runTest {
		assertRequestError(
			documentSource = "query MyOp { foo }",
			operationName = "WrongName",
			expectedMessage = "There is no operation named 'WrongName' in the document.",
		)
	}

	// GetOperation is step 1 of ExecuteRequest and CoerceVariableValues is step 2, so an unknown operation name must be
	// answered *before* any variable is looked at — one error, not two. graphql@17.0.2 answers the same for the same
	// input: `error count: 1  Unknown operation named "Wrong".`
	// https://spec.graphql.org/draft/#ExecuteRequest()
	@Test
	fun testGetOperationPrecedesVariableCoercion() = runTest {
		assertRequestError(
			documentSource = "query A(\$v: Int) { echoInt(value: \$v) } query B(\$v: Int) { echoInt(value: \$v) }",
			operationName = "Wrong",
			variableValues = mapOf("v" to "not-an-int"),
			expectedMessage = "There is no operation named 'Wrong' in the document.",
		)
	}

	// `CoerceVariableValues` is ExecuteRequest step 2, while the "assert: schema defines a root type for this
	// operation" step lives inside ExecuteQuery/ExecuteMutation — i.e. after it. So a document that fails both
	// must answer the variable error, not the root-type one. The schema here declares only a Query root type, and
	// `NoSuchType` names no type at all, so both failures apply.
	//
	// The document is pre-parsed: the `documentSource` overloads run `VariableDefinitionTypeValidityRule` (and the
	// operation-type rules) first, so the unusable variable type would never reach variable coercion.
	//
	// graphql@17.0.2 answers the variable error for the same input:
	//   `Variable "$v" expected value of type "NoSuchType" which cannot be used as an input type.`
	// https://spec.graphql.org/draft/#ExecuteRequest()
	@Test
	fun testVariableCoercionPrecedesRootTypeLookup() = runTest {
		assertRequestError(
			documentSource = "mutation (\$v: NoSuchType) { foo }",
			expectedMessage = "Variable \"\$v\" expected value of type \"NoSuchType\" which cannot be used as an input type.",
		)
	}

	// Asserts the exact message of the *single* error, and that the "data" key is absent — the latter is what pins the
	// request-error classification, which is otherwise invisible.
	private suspend fun assertRequestError(
		documentSource: String,
		operationName: String? = null,
		variableValues: Map<String, Any?> = emptyMap(),
		expectedMessage: String,
	) {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "foo-value" } }
				field("echoInt" of String) {
					argument("value" of Int)
					resolve { "echoed" }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				document = GDocument.parse(documentSource).valueOrThrow(),
				operationName = operationName,
				variableValues = variableValues,
			),
		)

		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")

		val errors = assertNotNull(result["errors"]) as List<*>
		assertEquals(actual = errors.size, expected = 1, message = "expected exactly one error but got: $result")
		assertEquals(actual = (errors.single() as Map<*, *>)["message"], expected = expectedMessage)
	}

	// A description and a comment are "ignored descriptions" and "ignored tokens" respectively: neither is part of
	// the executable definition, so attaching one anywhere in a request must leave both the validity of the
	// document and the response untouched. The validation assertion is what makes the claim about *validity*
	// rather than merely about the response.
	//
	// graphql@17.0.2 reports no validation errors and answers `echo=was-d` for the first document and
	// `echo=was-x` for the fragment one.
	// https://spec.graphql.org/draft/#sec-Execution
	@Test
	fun testDescriptionsAndCommentsDoNotAffectExecution() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of String) {
					argument("value" of String)
					resolve { "was-${arguments["value"]}" }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)

		val describedOperation =
			"\"an operation description\" query A(\"a variable description\" \$v: String = \"d\") { echo(value: \$v) # trailing comment\n }"
		assertEquals(
			expected = mapOf("data" to mapOf("echo" to "was-d")),
			actual = executor.serializeResult(executor.execute(describedOperation)),
		)
		assertEquals(
			expected = emptyList(),
			actual = GDocument.parse(describedOperation).valueOrThrow().validate(schema).map { it.message },
		)

		val describedFragment = "{ ...F } \"a fragment description\" fragment F on Query { echo(value: \"x\") }"
		assertEquals(
			expected = mapOf("data" to mapOf("echo" to "was-x")),
			actual = executor.serializeResult(executor.execute(describedFragment)),
		)
		assertEquals(
			expected = emptyList(),
			actual = GDocument.parse(describedFragment).valueOrThrow().validate(schema).map { it.message },
		)
	}

	// The specification reserves a request's `extensions` map for implementation-specific inputs and says nothing
	// about what an implementation puts in it. fluid supplies it as the typed `GExecutorContextExtensionSet`; this
	// pins that the slot is actually wired end to end, from the `execute` parameter through to a field resolver.
	// https://spec.graphql.org/draft/#sec-Execution
	@Test
	fun testRequestExtensionsReachResolvers() = runTest {
		var observed: String? = null
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) {
					resolve {
						observed = execution.extensions[TestExtensionKey]

						"foo-value"
					}
				}
			}
		}
		val executor = GExecutor.default(schema = schema)

		val result = executor.serializeResult(
			executor.execute("{ foo }", extensions = GExecutorContextExtensionSet { set(TestExtensionKey, "v") }),
		)

		assertEquals(expected = mapOf("data" to mapOf("foo" to "foo-value")), actual = result)
		assertEquals(expected = "v", actual = observed)
	}

	private object TestExtensionKey : GExecutorContextExtensionKey<String>

	@Test
	fun testNullOperationNameWithSingleOp() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "foo-value" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		// Single named operation with null operationName — should use the one operation
		val result = executor.serializeResult(executor.execute("query MyOp { foo }", operationName = null))
		assertEquals(
			expected = mapOf("data" to mapOf("foo" to "foo-value")),
			actual = result,
		)
	}
}
