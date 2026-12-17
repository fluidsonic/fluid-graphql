/*
 * What a client is told when a value fails on the way *out*.
 *
 * An output coercion failure happens at a known response position, so unlike a validation error it must
 * carry a `path`. And an attached coercer's structured error must survive the trip, the same way it now
 * does on the input side.
 */
package testing

import io.fluidsonic.graphql.GError
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.Object
import io.fluidsonic.graphql.coerceOutputValue
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.type
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

private val outputExtensions = mapOf<String, Any?>("code" to "BAD_OUTPUT")

private data class WrapData(val dummy: String = "")

@Suppress("UNCHECKED_CAST")
private suspend fun singleError(schema: GSchema, source: String): Map<String, Any?> {
	val executor = GExecutor.default(schema = schema)
	val result = executor.serializeResult(executor.execute(source))
	val errors = assertNotNull(result["errors"] as? List<*>, "expected errors but got: $result")

	return errors.single() as Map<String, Any?>
}

class OutputCoercionErrorShapeTests {

	// A built-in scalar rejecting a resolved value: the converter enriches the scalar's bare message, and
	// the response position it was rejected at has to come along.
	@Test
	fun builtinOutputCoercionFailure_carriesThePath() = runTest {
		val schema = GraphQL.schema {
			val Wrap by type

			Object<WrapData>(Wrap) {
				field("nanFloat" of Float) { resolve { Double.NaN } }
			}

			Query {
				field("nested" of Wrap) { resolve { WrapData() } }
			}
		}

		val error = singleError(schema, "{ nested { nanFloat } }")

		assertEquals(actual = error["path"], expected = listOf("nested", "nanFloat"))
	}

	// An attached output coercer raising a structured error: both the path and the extensions must survive.
	@Test
	fun attachedOutputCoercerFailure_carriesThePathAndTheExtensions() = runTest {
		val schema = GraphQL.schema {
			val Custom by type
			val Wrap by type

			Scalar(Custom) {
				coerceOutputValue { GError(message = "cannot serialise", extensions = outputExtensions).throwException() }
			}

			Object<WrapData>(Wrap) {
				field("custom" of Custom) { resolve { "anything" } }
			}

			Query {
				field("nested" of Wrap) { resolve { WrapData() } }
			}
		}

		val error = singleError(schema, "{ nested { custom } }")

		assertEquals(actual = error["message"], expected = "cannot serialise")
		assertEquals(actual = error["path"], expected = listOf("nested", "custom"))
		assertEquals(actual = error["extensions"], expected = outputExtensions)
	}

	// §3.5's "if the result … cannot be coerced, then a field error must be raised" — a *field* error, so `data` stays
	// present, and it must propagate through a non-null field the way any field error does. The matrix table cannot see
	// either half: it only records the message.
	//
	// graphql@17.0.2 returns `data: { i: null }` plus `Int cannot represent non-integer value: 1.5 @ ["i"]` for the
	// nullable field, and `data: null` plus the same message at `["iNonNull"]` for the non-null one.
	// https://spec.graphql.org/draft/#sec-Scalars.Result-Coercion-and-Serialization
	@Test
	fun resultCoercionFailure_isAnExecutionErrorAndPropagatesThroughNonNull() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("nullable" of Int) { resolve { 1.5 } }
				field("nonNull" of !Int) { resolve { 1.5 } }
			}
		}
		val executor = GExecutor.default(schema = schema)

		val nullableResult = executor.serializeResult(executor.execute("{ nullable }"))

		assertTrue(nullableResult.containsKey("data"), "a result-coercion failure is a field error, so `data` must be present")
		assertEquals(actual = nullableResult["data"], expected = mapOf("nullable" to null))
		assertEquals(actual = (nullableResult["errors"] as List<*>).size, expected = 1)
		assertEquals(actual = ((nullableResult["errors"] as List<*>).single() as Map<*, *>)["path"], expected = listOf("nullable"))

		val nonNullResult = executor.serializeResult(executor.execute("{ nonNull }"))

		assertTrue(nonNullResult.containsKey("data"), "a result-coercion failure is a field error, so `data` must be present")
		assertNull(nonNullResult["data"], "the error must propagate out of the non-null field to the root")
		assertEquals(actual = (nonNullResult["errors"] as List<*>).size, expected = 1)
		assertEquals(actual = ((nonNullResult["errors"] as List<*>).single() as Map<*, *>)["path"], expected = listOf("nonNull"))
	}

	// The same contract for a *custom* scalar's coercer: raising a `GError` becomes this field's execution error, at its
	// own path, and does not abort the request.
	// https://spec.graphql.org/draft/#sec-Scalars.Result-Coercion-and-Serialization
	@Test
	fun customScalarCoercerFailure_becomesAnExecutionError() = runTest {
		val schema = GraphQL.schema {
			val Failing by type

			Scalar(Failing) {
				coerceOutputValue { GError(message = "boom from coercer").throwException() }
			}

			Query {
				field("f" of Failing) { resolve { "anything" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ f }"))

		assertEquals(actual = result["data"], expected = mapOf("f" to null))

		val error = (result["errors"] as List<*>).single() as Map<*, *>

		assertEquals(actual = error["message"], expected = "boom from coercer")
		assertEquals(actual = error["path"], expected = listOf("f"))
	}
}
