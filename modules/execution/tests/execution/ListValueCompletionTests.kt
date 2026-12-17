/*
 * What counts as a list when completing a list-typed field, and what happens to everything else.
 *
 * graphql-js decides this with `isIterableObject`: a value is a list if it is a JavaScript object (so a
 * primitive string is excluded even though strings are iterable) carrying a callable `Symbol.iterator`.
 * Arrays, typed arrays, `Set`s, generators and hand-written iterables all pass; strings, numbers,
 * booleans, plain objects and array-likes without an iterator do not, and are rejected with
 * `Expected Iterable, but did not find one for field "<Parent>.<field>".` as an execution error.
 *
 * Verified against graphql@17.0.2. The Kotlin analogue of that predicate is `Iterable`, `Sequence` and
 * the array types — see `listElementsOrNull` in `DefaultFieldSelectionExecutor`.
 *
 * That refusal is §3.11.1's own sentence — "if a non-list is returned, the coercion should fail" — which the whole
 * file exercises.
 *
 * https://spec.graphql.org/draft/#CompleteValue()
 * https://spec.graphql.org/draft/#sec-List.Result-Coercion
 */
// The unsigned array fixtures below are the point of those cases — `listElementsOrNull` accepts them because they
// implement `Collection` — so the opt-in is deliberate rather than something to work around.
@file:OptIn(ExperimentalUnsignedTypes::class)

package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class TwoElementIterable : Iterable<String> {

	override fun iterator(): Iterator<String> = listOf("a", "b").iterator()
}

private val schema = GraphQL.schema {
	Query {
		field("collectionList" of List(String)) { resolve { listOf("a", "b") } }
		field("iterableList" of List(String)) { resolve { TwoElementIterable() } }
		field("sequenceList" of List(String)) { resolve { sequenceOf("a", "b") } }
		field("objectArrayList" of List(String)) { resolve { arrayOf("a", "b") } }
		field("intArrayList" of List(Int)) { resolve { intArrayOf(1, 2) } }
		field("unsignedIntArrayList" of List(Int)) { resolve { uintArrayOf(1u, 2u) } }
		field("unsignedByteArrayList" of List(Int)) { resolve { ubyteArrayOf(1u, 2u) } }
		field("unsignedShortArrayList" of List(Int)) { resolve { ushortArrayOf(1u, 2u) } }
		field("unsignedLongArrayList" of List(Int)) { resolve { ulongArrayOf(1u, 2u) } }

		field("stringForList" of List(String)) { resolve { "abc" } }
		field("numberForList" of List(String)) { resolve { 42 } }
		field("mapForList" of List(String)) { resolve { mapOf("a" to "b") } }
		field("nullForList" of List(String)) { resolve { null } }

		field("stringForNonNullList" of !List(String)) { resolve { "abc" } }
		field("stringForListOfNonNull" of List(!String)) { resolve { "abc" } }
		field("nullForNonNullList" of !List(String)) { resolve { null } }
	}
}

private suspend fun serialize(source: String): Map<String, Any?> {
	val executor = GExecutor.default(schema = schema)

	return executor.serializeResult(executor.execute(source))
}

private fun expectedError(fieldName: String, path: List<Any>, column: Int) = mapOf(
	"message" to "Expected Iterable, but did not find one for field \"Query.$fieldName\".",
	"locations" to listOf(mapOf("line" to 1, "column" to column)),
	"path" to path,
)

class ListValueCompletionTests {

	// --- accepted: everything a Kotlin resolver can plausibly hand back for a list field.

	@Test
	fun testCollectionIsCompletedAsAList() = runTest {
		assertEquals(
			actual = serialize("{ collectionList }"),
			expected = mapOf("data" to mapOf("collectionList" to listOf("a", "b"))),
		)
	}

	@Test
	fun testIterableIsCompletedAsAList() = runTest {
		assertEquals(
			actual = serialize("{ iterableList }"),
			expected = mapOf("data" to mapOf("iterableList" to listOf("a", "b"))),
		)
	}

	@Test
	fun testSequenceIsCompletedAsAList() = runTest {
		assertEquals(
			actual = serialize("{ sequenceList }"),
			expected = mapOf("data" to mapOf("sequenceList" to listOf("a", "b"))),
		)
	}

	@Test
	fun testObjectArrayIsCompletedAsAList() = runTest {
		assertEquals(
			actual = serialize("{ objectArrayList }"),
			expected = mapOf("data" to mapOf("objectArrayList" to listOf("a", "b"))),
		)
	}

	@Test
	fun testPrimitiveArrayIsCompletedAsAList() = runTest {
		assertEquals(
			actual = serialize("{ intArrayList }"),
			expected = mapOf("data" to mapOf("intArrayList" to listOf(1, 2))),
		)
	}

	// The unsigned array types implement `Collection`, so they need no arm of their own in
	// `listElementsOrNull` — `is Iterable<*>` already matches them.
	@Test
	fun testUnsignedArraysAreCompletedAsLists() = runTest {
		assertEquals(
			actual = serialize("{ unsignedIntArrayList unsignedByteArrayList unsignedShortArrayList unsignedLongArrayList }"),
			expected = mapOf(
				"data" to mapOf(
					"unsignedIntArrayList" to listOf(1, 2),
					"unsignedByteArrayList" to listOf(1, 2),
					"unsignedShortArrayList" to listOf(1, 2),
					"unsignedLongArrayList" to listOf(1, 2),
				),
			),
		)
	}

	// --- rejected: a nullable list field becomes null and collects an execution error.

	@Test
	fun testStringForListFieldIsAFieldError() = runTest {
		assertEquals(
			actual = serialize("{ stringForList }"),
			expected = mapOf(
				"data" to mapOf("stringForList" to null),
				"errors" to listOf(expectedError(fieldName = "stringForList", path = listOf("stringForList"), column = 3)),
			),
		)
	}

	@Test
	fun testNumberForListFieldIsAFieldError() = runTest {
		assertEquals(
			actual = serialize("{ numberForList }"),
			expected = mapOf(
				"data" to mapOf("numberForList" to null),
				"errors" to listOf(expectedError(fieldName = "numberForList", path = listOf("numberForList"), column = 3)),
			),
		)
	}

	// A Kotlin `Map` is not `Iterable`, so it is rejected here. graphql-js iterates a JavaScript `Map` into its
	// `[key, value]` entries instead and then fails on each entry — `String cannot represent value: ["a", "b"]`
	// at path `['mapForList', 0]`, leaving the list as `[null]`. An execution error either way, but a different
	// message, path and shape. Reproducing the entry iteration would mean inventing a list from a map, which no
	// Kotlin resolver could sensibly have meant; recorded in the README's divergence register.
	@Test
	fun testMapForListFieldIsAFieldError() = runTest {
		assertEquals(
			actual = serialize("{ mapForList }"),
			expected = mapOf(
				"data" to mapOf("mapForList" to null),
				"errors" to listOf(expectedError(fieldName = "mapForList", path = listOf("mapForList"), column = 3)),
			),
		)
	}

	@Test
	fun testNullForListFieldIsNotAnError() = runTest {
		assertEquals(
			actual = serialize("{ nullForList }"),
			expected = mapOf("data" to mapOf("nullForList" to null)),
		)
	}

	// --- rejected in a non-null position: the execution error propagates outwards instead of stopping here.

	@Test
	fun testStringForNonNullListFieldNullifiesData() = runTest {
		val result = serialize("{ stringForNonNullList }")

		assertTrue(result.containsKey("data"), "expected the 'data' key to be present but got: $result")
		assertEquals(
			actual = result,
			expected = mapOf(
				"data" to null,
				"errors" to listOf(
					expectedError(fieldName = "stringForNonNullList", path = listOf("stringForNonNullList"), column = 3),
				),
			),
		)
	}

	// The element type's nullability is irrelevant: the value never becomes a list, so no element is
	// ever completed and the error lands on the list field itself.
	@Test
	fun testStringForListOfNonNullFieldIsAFieldError() = runTest {
		assertEquals(
			actual = serialize("{ stringForListOfNonNull }"),
			expected = mapOf(
				"data" to mapOf("stringForListOfNonNull" to null),
				"errors" to listOf(
					expectedError(fieldName = "stringForListOfNonNull", path = listOf("stringForListOfNonNull"), column = 3),
				),
			),
		)
	}

	// `null` for `[String]!` stays the existing non-null message, not the new iterable one.
	@Test
	fun testNullForNonNullListFieldReportsTheNonNullMessage() = runTest {
		val result = serialize("{ nullForNonNullList }")
		val errors = result["errors"] as List<*>
		val error = errors.single() as Map<*, *>

		assertEquals(actual = result["data"], expected = null)
		assertEquals(
			actual = error["message"],
			expected = "Field 'Query.nullForNonNullList' of type '[String]!' resolved to null.",
		)
	}
}
