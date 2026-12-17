package testing

import io.fluidsonic.graphql.GError
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.Object
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.type
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Gate AJ — an execution error on a non-null field nullifies the nearest nullable ancestor.
// §3.12.2 is what makes this file's central claim normative: #sec-Handling-Execution-Errors only says where the
// error stops, not that a null in a non-null position must raise one in the first place.
// https://spec.graphql.org/draft/#sec-Non-Null.Result-Coercion
// https://spec.graphql.org/draft/#sec-Handling-Execution-Errors
// Shapes ported from graphql-js `nonnull-test.ts` and re-verified against graphql@17.0.2.
class NullPropagationTests {

	private data class ParentData(val dummy: String = "")

	private fun schemaWith(nn: () -> String?, nestedNn: () -> String?, listOfNonNull: () -> List<String?>) = GraphQL.schema {
		val Parent by type

		Object<ParentData>(Parent) {
			field("nn" of !String) { resolve { nestedNn() } }
		}

		Query {
			field("nn" of !String) { resolve { nn() } }
			field("nullableParent" of Parent) { resolve { ParentData() } }
			field("listOfNN" of List(!String)) { resolve { listOfNonNull() } }
			field("nnListOfNN" of !List(!String)) { resolve { listOf("a", null, "c") } }
		}
	}

	private val returningNull = schemaWith(
		nn = { null },
		nestedNn = { null },
		listOfNonNull = { listOf("a", null, "c") },
	)

	private val throwing = schemaWith(
		nn = { GError(message = "boom").throwException() },
		nestedNn = { GError(message = "boom").throwException() },
		listOfNonNull = { listOf("a", GError(message = "boom").throwException(), "c") },
	)

	private suspend fun serialize(schema: GSchema, document: String): Map<String, Any?> {
		val executor = GExecutor.default(schema = schema)

		return executor.serializeResult(executor.execute(document))
	}

	private fun assertPaths(result: Map<String, Any?>, expected: List<Any>) {
		val errors = result["errors"] as List<*>
		assertTrue(errors.isNotEmpty(), "expected at least one error but got: $result")
		val firstError = errors.first() as Map<*, *>
		assertEquals(actual = firstError["path"], expected = expected)
	}

	// --- a non-null field whose *output coercion* fails is an execution error like any other.
	// The resolver returns fine; the value is rejected on the way out. Verified against graphql@17.0.2:
	// `{ nanFloat }` gives `data: null`, and `{ nested { nanFloat } }` gives `data: {"nested": null}`.

	private val coercionFailing = GraphQL.schema {
		val Parent by type

		Object<ParentData>(Parent) {
			field("nanFloat" of !Float) { resolve { Double.NaN } }
		}

		Query {
			field("nanFloat" of !Float) { resolve { Double.NaN } }
			field("nullableParent" of Parent) { resolve { ParentData() } }
		}
	}

	@Test
	fun testRootNonNullFailingOutputCoercion_nullifiesData() = runTest {
		val result = serialize(coercionFailing, "{ nanFloat }")

		assertTrue(result.containsKey("data"), "expected the 'data' key to be present but got: $result")
		assertEquals(actual = result["data"], expected = null)
		assertPaths(result, listOf("nanFloat"))
	}

	@Test
	fun testNestedNonNullFailingOutputCoercion_nullifiesNullableParent() = runTest {
		val result = serialize(coercionFailing, "{ nullableParent { nanFloat } }")

		assertEquals(actual = result["data"], expected = mapOf("nullableParent" to null))
		assertPaths(result, listOf("nullableParent", "nanFloat"))
	}

	// --- §3.11.1: "each item in the list must be coerced" — the ONE clause nothing pinned, because every existing
	// list case here fails by *propagating a child-field error* rather than by an item's own coercion failing.
	//
	// Verified against graphql@17.0.2: `[Float]` resolving `[1.0, NaN, 3.0]` gives `data={"floats":[1,null,3]}` with
	// 1 error at `path=["floats",1]`, and `[Float!]` gives `data={"nonNullFloats":null}` with 1 error at the same path.

	private val listItemCoercionFailing = GraphQL.schema {
		Query {
			field("floats" of List(Float)) { resolve { listOf(1.0, Double.NaN, 3.0) } }
			field("nonNullFloats" of List(!Float)) { resolve { listOf(1.0, Double.NaN, 3.0) } }
			field("ordered" of List(Int)) { resolve { listOf(3, 1, 2) } }
		}
	}

	// https://spec.graphql.org/draft/#sec-List.Result-Coercion
	@Test
	fun testItemCoercionFailureInNullableListYieldsNullAtThatPosition() = runTest {
		val result = serialize(listItemCoercionFailing, "{ floats }")

		assertEquals(actual = result["data"], expected = mapOf("floats" to listOf(1.0, null, 3.0)))
		assertEquals(actual = (result["errors"] as List<*>).size, expected = 1)
		assertPaths(result, listOf("floats", 1))
	}

	// https://spec.graphql.org/draft/#sec-List.Result-Coercion
	@Test
	fun testItemCoercionFailureInNonNullElementListNullifiesTheWholeList() = runTest {
		val result = serialize(listItemCoercionFailing, "{ nonNullFloats }")

		assertEquals(actual = result["data"], expected = mapOf("nonNullFloats" to null))
		assertEquals(actual = (result["errors"] as List<*>).size, expected = 1)
		assertPaths(result, listOf("nonNullFloats", 1))
	}

	// "must return an ordered list" — asserted with a list whose order differs from its sorted order, so a completion
	// that reordered or set-ified the items would fail.
	// https://spec.graphql.org/draft/#sec-List.Result-Coercion
	@Test
	fun testListOrderIsPreserved() = runTest {
		val result = serialize(listItemCoercionFailing, "{ ordered }")

		assertEquals(actual = result["data"], expected = mapOf("ordered" to listOf(3, 1, 2)))
	}

	// --- `{ nn }` where nn is String! and resolves to null -> data present and null.

	// The error COUNT is part of §3.12.2's "an execution error must be raised" — exactly one, not one per frame the
	// null propagated through. graphql@17.0.2 answers `errorCount=1`.
	// https://spec.graphql.org/draft/#sec-Non-Null.Result-Coercion
	@Test
	fun testRootNonNullReturningNull_nullifiesData() = runTest {
		val result = serialize(returningNull, "{ nn }")

		assertTrue(result.containsKey("data"), "expected the 'data' key to be present but got: $result")
		assertEquals(actual = result["data"], expected = null)
		assertEquals(actual = (result["errors"] as List<*>).size, expected = 1)
		assertPaths(result, listOf("nn"))
	}

	@Test
	fun testRootNonNullThrowing_nullifiesData() = runTest {
		val result = serialize(throwing, "{ nn }")

		assertTrue(result.containsKey("data"), "expected the 'data' key to be present but got: $result")
		assertEquals(actual = result["data"], expected = null)
		assertPaths(result, listOf("nn"))
	}

	// --- `{ nullableParent { nn } }` -> the nullable parent absorbs the null.

	@Test
	fun testNestedNonNullReturningNull_nullifiesNullableParent() = runTest {
		val result = serialize(returningNull, "{ nullableParent { nn } }")

		assertEquals(actual = result["data"], expected = mapOf("nullableParent" to null))
		assertPaths(result, listOf("nullableParent", "nn"))
	}

	@Test
	fun testNestedNonNullThrowing_nullifiesNullableParent() = runTest {
		val result = serialize(throwing, "{ nullableParent { nn } }")

		assertEquals(actual = result["data"], expected = mapOf("nullableParent" to null))
		assertPaths(result, listOf("nullableParent", "nn"))
	}

	// --- `[String!]` with a null at index 1 -> the whole list becomes null, path carries the index.

	@Test
	fun testNullInListOfNonNull_nullifiesWholeList() = runTest {
		val result = serialize(returningNull, "{ listOfNN }")

		assertEquals(actual = result["data"], expected = mapOf("listOfNN" to null))
		assertPaths(result, listOf("listOfNN", 1))
	}

	// The list resolver itself throwing nullifies the same (nullable) list field.
	// A per-element throw is not representable here: fluid resolves a list field to a materialized
	// Kotlin list, so there is no per-element resolver that could fail independently.
	@Test
	fun testThrowingListResolver_nullifiesWholeList() = runTest {
		val result = serialize(throwing, "{ listOfNN }")

		assertEquals(actual = result["data"], expected = mapOf("listOfNN" to null))
		assertPaths(result, listOf("listOfNN"))
	}

	// `[String!]!` — the list itself cannot be null either, so the null at index 1 nullifies `data`. The path names
	// the *element*, not the list. Verified against graphql@17.0.2: `data === null` with
	// `Cannot return null for non-nullable field Query.nnListOfNN.` at `path=["nnListOfNN", 1]`.
	// https://spec.graphql.org/draft/#sec-Executing-Collected-Fields.Errors-and-Non-Null-Types
	@Test
	fun testNonNullListOfNonNullNullifiesData() = runTest {
		val result = serialize(returningNull, "{ nnListOfNN }")

		assertTrue(result.containsKey("data"), "expected the 'data' key to be present but got: $result")
		assertEquals(actual = result["data"], expected = null)
		assertEquals(actual = (result["errors"] as List<*>).size, expected = 1)
		assertPaths(result, listOf("nnListOfNN", 1))
	}

	// "Only one error should be added to the errors list per response position." The error count is the whole claim
	// and nothing asserted it before: an implementation that reported the error once at `nn` and again at the
	// nullified `nullableParent` would have satisfied every other assertion in this file.
	// graphql@17.0.2 answers `error count: 1` for the same shape.
	// https://spec.graphql.org/draft/#sec-Handling-Execution-Errors
	@Test
	fun testOnlyOneErrorPerResponsePosition() = runTest {
		val result = serialize(throwing, "{ nullableParent { nn } }")

		assertEquals(actual = result["data"], expected = mapOf("nullableParent" to null))
		assertPaths(result, listOf("nullableParent", "nn"))
		assertEquals(
			actual = (result["errors"] as List<*>).size,
			expected = 1,
			message = "the error must be reported once, at the position it happened, not again where it was absorbed",
		)
	}

	// The "entire list in the case of a list position" clause, at both list shapes — and here the null is a
	// *propagated child error* rather than a resolver-returned null, which `testNullInListOfNonNull_nullifiesWholeList`
	// does not cover. `[Obj]` absorbs each element's error into a null element; `[Obj!]` cannot, so the whole list
	// goes; `[Obj!]!` cannot hold that null either, so `data` goes.
	//
	// THE ERROR COUNTS ARE A RECORDED DIVERGENCE, not conformance. The section says the remaining fields "may be
	// cancelled to avoid unnecessary work", so both answers conform and the oracle is not binding.
	//
	// Measured: fluid reports 2 errors for all three shapes — it completes every element and reports each. Upstream
	// (graphql@17.0.2) reports 2 for `[Obj]` but only **1** for `[Obj!]` and `[Obj!]!`, because once the first
	// element's error nullifies the whole list it stops completing the rest. The response *data* is identical in
	// every case; only the error count differs.
	//
	// The counts are asserted rather than left loose precisely because this is the divergence: a future change to
	// sibling cancellation must be a deliberate decision that updates this test and the register, not a silent
	// drift. Recorded in README.md's "Deliberate Divergences from graphql-js" table.
	// https://spec.graphql.org/draft/#sec-Executing-Collected-Fields.Errors-and-Non-Null-Types
	@Test
	fun testNonNullElementErrorNullifiesTheWholeListAndReportsEachSibling() = runTest {
		val schema = GraphQL.schema {
			val Obj by type

			Object<ParentData>(Obj) {
				field("value" of !String) { resolve { GError(message = "value boom").throwException() } }
			}

			Query {
				field("nullableList" of List(Obj)) { resolve { listOf(ParentData(), ParentData()) } }
				field("nonNullElementList" of List(!Obj)) { resolve { listOf(ParentData(), ParentData()) } }
				field("nonNullList" of !List(!Obj)) { resolve { listOf(ParentData(), ParentData()) } }
			}
		}

		// Each element is nullable, so each absorbs its own child's error — two nulls and two errors.
		val nullable = serialize(schema, "{ nullableList { value } }")
		assertEquals(actual = nullable["data"], expected = mapOf("nullableList" to listOf(null, null)))
		assertEquals(actual = (nullable["errors"] as List<*>).size, expected = 2)
		assertPaths(nullable, listOf("nullableList", 0, "value"))

		// A non-null element cannot hold the null, so the *entire list* becomes null.
		val nonNullElement = serialize(schema, "{ nonNullElementList { value } }")
		assertEquals(actual = nonNullElement["data"], expected = mapOf("nonNullElementList" to null))
		assertEquals(actual = (nonNullElement["errors"] as List<*>).size, expected = 2)
		assertPaths(nonNullElement, listOf("nonNullElementList", 0, "value"))

		// The list position is non-null too, so the null keeps travelling and reaches `data`.
		val nonNullList = serialize(schema, "{ nonNullList { value } }")
		assertTrue(nonNullList.containsKey("data"), "expected the 'data' key to be present but got: $nonNullList")
		assertEquals(actual = nonNullList["data"], expected = null)
		assertEquals(actual = (nonNullList["errors"] as List<*>).size, expected = 2)
		assertPaths(nonNullList, listOf("nonNullList", 0, "value"))
	}
}
