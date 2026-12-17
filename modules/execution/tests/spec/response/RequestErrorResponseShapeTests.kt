package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GError
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GResult
import io.fluidsonic.graphql.GRootResolver
import io.fluidsonic.graphql.GRootResolverContext
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.validate
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Gate A — a request error omits the "data" key entirely, an execution error keeps it.
// https://spec.graphql.org/draft/#sec-Response-Format
// https://spec.graphql.org/draft/#sec-Request-Error-Result
// https://spec.graphql.org/draft/#sec-Errors
// https://spec.graphql.org/draft/#sec-Errors.Request-Errors
class RequestErrorResponseShapeTests {

	private val querySchema = GraphQL.schema {
		Query {
			field("hello" of String) { resolve { "world" } }
			field("withArgument" of String) {
				argument("value" of Int)
				resolve { "ok" }
			}
		}
	}

	// --- Request error kind 1: parse failure.

	@Test
	fun testParseFailure_omitsDataKey() = runTest {
		val executor = GExecutor.default(schema = querySchema)
		val result = executor.serializeResult(executor.execute("{ { }"))

		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		assertTrue(result.containsKey("errors"))
	}

	// --- Request error kind 2: unknown operation name.

	@Test
	fun testUnknownOperationName_omitsDataKey() = runTest {
		val executor = GExecutor.default(schema = querySchema)
		val result = executor.serializeResult(executor.execute("query A { hello }", operationName = "B"))

		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		assertTrue(result.containsKey("errors"))
	}

	@Test
	fun testMissingAnonymousOperation_omitsDataKey() = runTest {
		val executor = GExecutor.default(schema = querySchema)
		val result = executor.serializeResult(executor.execute("query A { hello } query B { hello }"))

		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		assertTrue(result.containsKey("errors"))
	}

	// --- Request error kind 3: variable coercion failure.

	@Test
	fun testVariableCoercionFailure_omitsDataKey() = runTest {
		val executor = GExecutor.default(schema = querySchema)
		val result = executor.serializeResult(
			executor.execute(
				"query (\$value: Int) { withArgument(value: \$value) }",
				variableValues = mapOf("value" to "not an int"),
			),
		)

		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		assertTrue(result.containsKey("errors"))
	}

	// --- Request error kind 4: root resolution failure.

	@Test
	fun testRootResolutionFailure_omitsDataKey() = runTest {
		val executor = GExecutor.default(
			schema = querySchema,
			rootResolver = object : GRootResolver {

				// Deliberately a plain execution error — the executor must classify root resolution failures itself.
				override suspend fun GRootResolverContext.resolveRoot(): Any = GError(message = "cannot resolve the root").throwException()
			},
		)
		val result = executor.serializeResult(executor.execute("{ hello }"))

		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		assertTrue(result.containsKey("errors"))
	}

	// --- Request error kind 5: mutation against a query-only schema.

	@Test
	fun testMutationAgainstQueryOnlySchema_omitsDataKey() = runTest {
		val executor = GExecutor.default(schema = querySchema)
		val result = executor.serializeResult(executor.execute("mutation { hello }"))

		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		assertTrue(result.containsKey("errors"))
	}

	// --- Request error kind 6: a subscription operation.
	//
	// fluid never answers a *response stream*. A subscription is refused with a request error result by decision
	// (see the `GExecutor` KDoc), which is the only §7.1 shape it can take. The schema below declares a
	// Subscription root type on purpose: a schema without one is refused earlier, by
	// "Schema is not configured for subscription operations.", and would pin the wrong branch.
	// https://spec.graphql.org/draft/#sec-Response-Format
	// https://spec.graphql.org/draft/#sec-Response-Format.Response-Stream
	@Test
	fun testSubscriptionAgainstSchemaWithSubscriptionRoot_omitsDataKey() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("hello" of String) { resolve { "world" } }
			}

			Subscription {
				field("ticks" of Int) { resolve { 1 } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("subscription { ticks }"))

		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		val errors = result["errors"] as List<*>
		assertEquals(actual = errors.size, expected = 1)
		assertEquals(actual = (errors.single() as Map<*, *>)["message"], expected = "Subscription operations are not yet supported.")
	}

	// --- Request error kind 7: validation failure.

	@Test
	fun testValidationErrorsAreRequestErrors() {
		val document = GDocument.parse("{ thisFieldDoesNotExist }").valueOrThrow()
		val errors = document.validate(querySchema)

		assertTrue(errors.isNotEmpty(), "expected validation to report errors")
		for (error in errors) {
			assertTrue(error.isRequestError, "expected a request error but got: $error")
		}
	}

	@Test
	fun testSerializedValidationFailure_omitsDataKey() {
		val document = GDocument.parse("{ thisFieldDoesNotExist }").valueOrThrow()
		val errors = document.validate(querySchema)
		val executor = GExecutor.default(schema = querySchema)

		val result = executor.serializeResult(GResult.failure(errors))

		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		assertTrue(result.containsKey("errors"))
	}

	// --- The other direction: an execution error keeps the "data" key, set to null.

	@Test
	fun testRootNonNullFieldError_keepsDataKeyAsNull() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("required" of !String) {
					resolve { GError(message = "non-null root error").throwException() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ required }"))

		assertTrue(result.containsKey("data"), "expected the 'data' key to be present but got: $result")
		assertNull(result["data"])
		assertTrue(result.containsKey("errors"))
	}

	@Test
	fun testRootNonNullFieldResolvingToNull_keepsDataKeyAsNull() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("required" of !String) { resolve { null } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ required }"))

		assertTrue(result.containsKey("data"), "expected the 'data' key to be present but got: $result")
		assertNull(result["data"])
		assertTrue(result.containsKey("errors"))
	}

	// --- serializeResult exercised from outside the executor, as a server front-end does when it builds a
	// failure itself rather than getting one back from `execute`.

	@Test
	fun testSerializeResult_withExternallyBuiltRequestError_omitsDataKey() {
		val executor = GExecutor.default(schema = querySchema)
		val result = executor.serializeResult(
			GResult.failure(GError(message = "built by the caller", isRequestError = true)),
		)

		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		assertTrue(result.containsKey("errors"))
	}

	@Test
	fun testSerializeResult_withExternallyBuiltFieldError_keepsDataKeyAsNull() {
		val executor = GExecutor.default(schema = querySchema)
		val result = executor.serializeResult(
			GResult.failure(GError(message = "built by the caller")),
		)

		assertTrue(result.containsKey("data"), "expected the 'data' key to be present but got: $result")
		assertNull(result["data"])
		assertTrue(result.containsKey("errors"))
	}

	// --- The request error result's own shape: "errors" is the only *required* entry, it must not be empty, and
	// the map "must not contain a `data` entry". The key-set equality pins all three at once.
	// https://spec.graphql.org/draft/#sec-Request-Error-Result
	@Test
	fun testParseFailure_errorsListIsNonEmpty() = runTest {
		val executor = GExecutor.default(schema = querySchema)
		val result = executor.serializeResult(executor.execute("{ { }"))

		assertEquals(actual = result.keys, expected = setOf("errors"))
		val errors = result["errors"] as List<*>
		assertTrue(errors.isNotEmpty())

		for (error in errors) {
			val entries = error as Map<*, *>
			assertTrue((entries["message"] as String).isNotBlank(), "every error must describe itself: $entries")
		}
	}

	// "prevents execution from beginning" — nothing may be resolved once validation has reported a violation.
	// https://spec.graphql.org/draft/#sec-Errors.Request-Errors
	@Test
	fun testValidationFailure_haltsExecution() = runTest {
		var resolverCalls = 0
		val schema = GraphQL.schema {
			Query {
				field("hello" of String) {
					resolve {
						resolverCalls += 1
						"world"
					}
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		// The `documentSource` overload validates, and `unknownField` is not defined on Query.
		val result = executor.serializeResult(executor.execute("{ hello unknownField }"))

		assertEquals(actual = resolverCalls, expected = 0, message = "no field may be resolved once validation failed")
		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		assertTrue(result.containsKey("errors"))
	}

	// "If variable coercion fails, the operation fails without execution." The absent "data" key alone does not say
	// that: a run that executed everything and then discarded the data would look identical. The resolver counter is
	// what makes the "without execution" claim.
	// https://spec.graphql.org/draft/#sec-Coercing-Variable-Values
	// https://spec.graphql.org/draft/#CoerceVariableValues()
	@Test
	fun testVariableCoercionFailureHaltsExecution() = runTest {
		var resolverCalls = 0
		val schema = GraphQL.schema {
			Query {
				field("echoInt" of String) {
					argument("value" of Int)
					resolve {
						resolverCalls += 1

						"echoed"
					}
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute("query(\$v: Int) { echoInt(value: \$v) }", variableValues = mapOf("v" to "not-an-int")),
		)

		assertEquals(actual = resolverCalls, expected = 0, message = "no field may be resolved once variable coercion failed")
		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		assertTrue(result.containsKey("errors"))
	}

	@Test
	fun testSerializeResult_withMixedErrors_omitsDataKey() {
		val executor = GExecutor.default(schema = querySchema)
		val result = executor.serializeResult(
			GResult.failure(
				listOf(
					GError(message = "a field error"),
					GError(message = "a request error", isRequestError = true),
				),
			),
		)

		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
	}
}
