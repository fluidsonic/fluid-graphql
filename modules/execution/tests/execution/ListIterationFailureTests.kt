/*
 * What happens when the *iteration* of a list value throws, rather than the resolver that returned it.
 *
 * A `Sequence` body and a hand-written `iterator()` are caller-supplied code that runs while the list is
 * being completed, long after the resolver returned. graphql-js treats such a throw exactly like a resolver
 * throw: the value becomes an execution error at the position being completed, the `data` key stays, and the
 * enclosing nullable position absorbs it. Verified against graphql@17.0.2:
 *
 *   throwingGenerator     [String]   -> data { throwingGenerator: null },  path ['throwingGenerator']
 *   throwingGeneratorNonNull [String]! -> data null,                       path ['throwingGeneratorNonNull']
 *   throwingIterator      [String]   -> data { throwingIterator: null },   path ['throwingIterator']
 *   nestedThrowingGenerator [[String]] -> data { …: [null] },              path ['nestedThrowingGenerator', 0]
 *
 * fluid routes an arbitrary throwable to the configured `GExceptionHandler` rather than wrapping it itself —
 * see the `GExceptionHandler` seam — so these assert the handler is consulted with the throwable and its
 * `GError` lands at the completed position.
 *
 * https://spec.graphql.org/draft/#sec-Errors.Execution-Errors
 */
package testing

import io.fluidsonic.graphql.GError
import io.fluidsonic.graphql.GExceptionOrigin
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GPath
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class ThrowingIterable : Iterable<String> {

	override fun iterator(): Iterator<String> = error("boom in iterator()")
}

private fun throwingSequence() = sequence {
	yield("a")
	error("boom mid-iteration")
}

private val schema = GraphQL.schema {
	Query {
		field("throwingSequence" of List(String)) { resolve { throwingSequence() } }
		field("throwingSequenceNonNullList" of !List(String)) { resolve { throwingSequence() } }
		field("throwingSequenceOfNonNull" of List(!String)) { resolve { throwingSequence() } }
		field("throwingIterable" of List(String)) { resolve { ThrowingIterable() } }
		field("throwingIterableNonNullList" of !List(String)) { resolve { ThrowingIterable() } }
		field("nestedThrowingSequence" of List(List(String))) { resolve { listOf(throwingSequence()) } }
	}
}

private class Handled(val response: Map<String, Any?>, val exceptions: List<Throwable>, val origins: List<GExceptionOrigin>)

private suspend fun executeWithHandler(source: String): Handled {
	val exceptions = mutableListOf<Throwable>()
	val origins = mutableListOf<GExceptionOrigin>()

	val executor = GExecutor.default(
		schema = schema,
		exceptionHandler = { exception ->
			exceptions += exception
			origins += origin

			GError(message = "handled: ${exception.message}")
		},
	)

	return Handled(
		response = executor.serializeResult(executor.execute(source)),
		exceptions = exceptions,
		origins = origins,
	)
}

// `locations` and `path` are both stamped on afterwards when the handler's `GError` carries neither: the
// specification says an error should report where in the document it was raised, and a handler that wants a
// different position sets `nodes` or `origins` itself. A resolver throw is reported exactly the same way, which
// is the consistency that matters here, and it is what upstream answers too.
// Every document below is `{ <field> }`, so the field selection starts at line 1, column 3.
// https://spec.graphql.org/draft/#sec-Errors.Error-Result-Format
private fun expectedError(message: String, path: List<Any>) = mapOf(
	"message" to message,
	"locations" to listOf(mapOf("line" to 1, "column" to 3)),
	"path" to path,
)

class ListIterationFailureTests {

	@Test
	fun testThrowingSequenceIsAFieldError() = runTest {
		val handled = executeWithHandler("{ throwingSequence }")

		assertEquals(
			actual = handled.response,
			expected = mapOf(
				"data" to mapOf("throwingSequence" to null),
				"errors" to listOf(
					expectedError(message = "handled: boom mid-iteration", path = listOf("throwingSequence")),
				),
			),
		)
		assertEquals(actual = handled.exceptions.map { it.message }, expected = listOf("boom mid-iteration"))
	}

	@Test
	fun testThrowingSequenceIsAttributedToTheFieldResolver() = runTest {
		val handled = executeWithHandler("{ throwingSequence }")
		val origin = handled.origins.single()

		assertTrue(origin is GExceptionOrigin.FieldResolver, "expected a FieldResolver origin but got: $origin")
		assertEquals(actual = origin.path, expected = GPath.ofName("throwingSequence"))
	}

	@Test
	fun testThrowingSequenceInNonNullListNullifiesData() = runTest {
		val handled = executeWithHandler("{ throwingSequenceNonNullList }")

		assertTrue(handled.response.containsKey("data"), "expected the 'data' key to be present but got: ${handled.response}")
		assertEquals(
			actual = handled.response,
			expected = mapOf(
				"data" to null,
				"errors" to listOf(
					expectedError(message = "handled: boom mid-iteration", path = listOf("throwingSequenceNonNullList")),
				),
			),
		)
	}

	// The element type's nullability is irrelevant: iteration failed, so no element was ever completed and
	// the error belongs to the list field itself.
	@Test
	fun testThrowingSequenceOfNonNullIsAFieldError() = runTest {
		val handled = executeWithHandler("{ throwingSequenceOfNonNull }")

		assertEquals(
			actual = handled.response,
			expected = mapOf(
				"data" to mapOf("throwingSequenceOfNonNull" to null),
				"errors" to listOf(
					expectedError(message = "handled: boom mid-iteration", path = listOf("throwingSequenceOfNonNull")),
				),
			),
		)
	}

	@Test
	fun testThrowingIterableIsAFieldError() = runTest {
		val handled = executeWithHandler("{ throwingIterable }")

		assertEquals(
			actual = handled.response,
			expected = mapOf(
				"data" to mapOf("throwingIterable" to null),
				"errors" to listOf(
					expectedError(message = "handled: boom in iterator()", path = listOf("throwingIterable")),
				),
			),
		)
		assertEquals(actual = handled.exceptions.map { it.message }, expected = listOf("boom in iterator()"))
	}

	@Test
	fun testThrowingIterableInNonNullListNullifiesData() = runTest {
		val handled = executeWithHandler("{ throwingIterableNonNullList }")

		assertTrue(handled.response.containsKey("data"), "expected the 'data' key to be present but got: ${handled.response}")
		assertEquals(
			actual = handled.response,
			expected = mapOf(
				"data" to null,
				"errors" to listOf(
					expectedError(message = "handled: boom in iterator()", path = listOf("throwingIterableNonNullList")),
				),
			),
		)
	}

	// The failure belongs to the position being completed, not to the field: only the inner list is nulled.
	@Test
	fun testThrowingSequenceNestedInAListIsAnElementError() = runTest {
		val handled = executeWithHandler("{ nestedThrowingSequence }")

		assertEquals(
			actual = handled.response,
			expected = mapOf(
				"data" to mapOf("nestedThrowingSequence" to listOf(null)),
				"errors" to listOf(
					expectedError(message = "handled: boom mid-iteration", path = listOf("nestedThrowingSequence", 0)),
				),
			),
		)
	}

	// Without a handler an arbitrary throwable escapes `execute`, exactly as one thrown by a resolver does.
	@Test
	fun testThrowingSequenceWithoutAHandlerEscapes() = runTest {
		val executor = GExecutor.default(schema = schema)

		val thrown = kotlin.runCatching { executor.execute("{ throwingSequence }") }.exceptionOrNull()

		assertEquals(actual = thrown?.message, expected = "boom mid-iteration")
	}
}
