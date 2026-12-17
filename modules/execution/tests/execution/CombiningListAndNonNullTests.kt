/*
 * §3.13's own table, as a 12-cell matrix: the four ways `List` and `Non-Null` combine over `Int`, each given the
 * three internal values the section distinguishes — a well-formed list, `null`, and a list containing `null`.
 *
 * The section's only prose sentence is "if the inner type of a Non-Null is a List then null is not accepted however
 * an empty list is accepted", and its normative content is "these types may be combined and wrapped in a recursive
 * fashion" — which the `is GListType ->` and `is GNonNullType ->` arms of `DefaultFieldSelectionExecutor.complete`
 * implement between them.
 *
 * graphql@17.0.2 answers identically for all 12 cells — same serialized `data`, same error count, same error path —
 * with the two message forms `Cannot return null for non-nullable field Query.<field>.`
 *
 * The table's four `[1, 2, Error]` rows are exercised for an OBJECT element type by
 * NullPropagationTests.testNonNullElementErrorNullifiesTheWholeListAndReportsEachSibling rather than here, because a
 * scalar element cannot fail independently in fluid: a list field resolves to one materialized Kotlin list, so there
 * is no per-element resolver that could throw.
 */
package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// https://spec.graphql.org/draft/#sec-Combining-List-and-Non-Null
class CombiningListAndNonNullTests {

	private fun schemaReturning(value: List<Int?>?): GSchema = GraphQL.schema {
		Query {
			field("nullableList" of List(Int)) { resolve { value } }
			field("nonNullList" of !List(Int)) { resolve { value } }
			field("listOfNonNull" of List(!Int)) { resolve { value } }
			field("nonNullListOfNonNull" of !List(!Int)) { resolve { value } }
		}
	}

	private suspend fun serialize(value: List<Int?>?, field: String): Map<String, Any?> {
		val executor = GExecutor.default(schema = schemaReturning(value))

		return executor.serializeResult(executor.execute("{ $field }"))
	}

	private fun assertNoErrors(result: Map<String, Any?>) {
		assertTrue("errors" !in result, "expected no errors but got: $result")
	}

	private fun assertOneErrorAt(result: Map<String, Any?>, path: List<Any>) {
		val errors = result["errors"] as List<*>

		assertEquals(actual = errors.size, expected = 1, message = "expected exactly one error but got: $result")
		assertEquals(actual = (errors.single() as Map<*, *>)["path"], expected = path)
	}

	// --- internal value [1, 2, 3]: every cell succeeds, whatever the wrappers ---

	@Test
	fun testWellFormedListSucceedsInEveryWrapping() = runTest {
		val wellFormed = listOf(1, 2, 3)

		for (field in listOf("nullableList", "nonNullList", "listOfNonNull", "nonNullListOfNonNull")) {
			val result = serialize(wellFormed, field)

			assertEquals(actual = result["data"], expected = mapOf(field to wellFormed), message = "field: $field")
			assertNoErrors(result)
		}
	}

	// --- internal value null ---

	@Test
	fun testNullIsAcceptedByANullableList() = runTest {
		val result = serialize(null, "nullableList")

		assertEquals(actual = result["data"], expected = mapOf("nullableList" to null))
		assertNoErrors(result)
	}

	@Test
	fun testNullIsRejectedByANonNullList() = runTest {
		val result = serialize(null, "nonNullList")

		assertTrue(result.containsKey("data"), "expected the 'data' key to be present but got: $result")
		assertEquals(actual = result["data"], expected = null)
		assertOneErrorAt(result, listOf("nonNullList"))
	}

	// The section's sentence read the other way round: `[Int!]` is a *nullable* list, so a null list is accepted even
	// though a null element would not be. Nothing pinned this before.
	@Test
	fun testNullIsAcceptedByANullableListOfNonNull() = runTest {
		val result = serialize(null, "listOfNonNull")

		assertEquals(actual = result["data"], expected = mapOf("listOfNonNull" to null))
		assertNoErrors(result)
	}

	@Test
	fun testNullIsRejectedByANonNullListOfNonNull() = runTest {
		val result = serialize(null, "nonNullListOfNonNull")

		assertEquals(actual = result["data"], expected = null)
		assertOneErrorAt(result, listOf("nonNullListOfNonNull"))
	}

	// --- internal value [1, 2, null] ---

	// A null ELEMENT is fine when the element type is nullable, regardless of the list's own nullability. Neither of
	// these two cells was pinned before.
	@Test
	fun testNullElementIsAcceptedWhenTheElementTypeIsNullable() = runTest {
		val withNull = listOf(1, 2, null)

		for (field in listOf("nullableList", "nonNullList")) {
			val result = serialize(withNull, field)

			assertEquals(actual = result["data"], expected = mapOf(field to withNull), message = "field: $field")
			assertNoErrors(result)
		}
	}

	// The recursion in action: the element frame refuses the null, and because the element type is non-null the error
	// cannot stop there — it propagates to the list, which is nullable, so the whole list becomes null. The path names
	// the element.
	@Test
	fun testNullElementNullifiesANullableListOfNonNull() = runTest {
		val result = serialize(listOf(1, 2, null), "listOfNonNull")

		assertEquals(actual = result["data"], expected = mapOf("listOfNonNull" to null))
		assertOneErrorAt(result, listOf("listOfNonNull", 2))
	}

	// One level further out: neither the element nor the list may be null, so `data` itself becomes null.
	@Test
	fun testNullElementNullifiesDataForANonNullListOfNonNull() = runTest {
		val result = serialize(listOf(1, 2, null), "nonNullListOfNonNull")

		assertEquals(actual = result["data"], expected = null)
		assertOneErrorAt(result, listOf("nonNullListOfNonNull", 2))
	}

	// The second half of the section's only prose sentence: "null is not accepted however an empty list is accepted".
	@Test
	fun testNonNullListAcceptsAnEmptyList() = runTest {
		val result = serialize(emptyList(), "nonNullList")

		assertEquals(actual = result["data"], expected = mapOf("nonNullList" to emptyList<Int>()))
		assertNoErrors(result)
	}
}
