package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.Object
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.type
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// GraphQL Spec — Executing Selection Sets
// https://spec.graphql.org/draft/#sec-Executing-Selection-Sets
class ExecutingSelectionSetsTests {

	@Test
	fun testFlatSelectionSet() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("a" of String) { resolve { "aValue" } }
				field("b" of String) { resolve { "bValue" } }
				field("c" of String) { resolve { "cValue" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ a b c }"))
		assertEquals(
			expected = mapOf("data" to mapOf("a" to "aValue", "b" to "bValue", "c" to "cValue")),
			actual = result,
		)
	}

	@Test
	fun testFragmentSpreadMerging() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "fooValue" } }
				field("bar" of String) { resolve { "barValue" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val document = """
			{ foo ...F }
			fragment F on Query { bar }
		""".trimIndent()
		val result = executor.serializeResult(executor.execute(document))
		assertEquals(
			expected = mapOf("data" to mapOf("foo" to "fooValue", "bar" to "barValue")),
			actual = result,
		)
	}

	@Test
	fun testInlineFragmentMerging() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "fooValue" } }
				field("bar" of String) { resolve { "barValue" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val document = """
			{ foo ... { bar } }
		""".trimIndent()
		val result = executor.serializeResult(executor.execute(document))
		assertEquals(
			expected = mapOf("data" to mapOf("foo" to "fooValue", "bar" to "barValue")),
			actual = result,
		)
	}

	@Test
	fun testSameResponseNameMerging() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "fooValue" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		// Two aliases with same name selecting the same field — result should contain key once
		val result = executor.serializeResult(executor.execute("{ x: foo x: foo }"))
		val data = result["data"] as Map<*, *>
		assertEquals(expected = 1, actual = data.size)
		assertEquals(expected = "fooValue", actual = data["x"])
	}

	@Test
	fun testSkipDirectiveExcludesField() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("included" of String) { resolve { "yes" } }
				field("excluded" of String) { resolve { "no" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ included excluded @skip(if: true) }"))
		val data = result["data"] as Map<*, *>
		assertTrue("excluded" !in data)
		assertEquals(expected = "yes", actual = data["included"])
	}

	@Test
	fun testSkipFalseIncludesField() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "fooValue" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ foo @skip(if: false) }"))
		val data = result["data"] as Map<*, *>
		assertEquals(expected = "fooValue", actual = data["foo"])
	}

	@Test
	fun testIncludeDirectiveIncludesField() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "fooValue" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ foo @include(if: true) }"))
		val data = result["data"] as Map<*, *>
		assertEquals(expected = "fooValue", actual = data["foo"])
	}

	@Test
	fun testIncludeFalseExcludesField() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "fooValue" } }
				field("bar" of String) { resolve { "barValue" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ foo @include(if: false) bar }"))
		val data = result["data"] as Map<*, *>
		assertTrue("foo" !in data)
		assertEquals(expected = "barValue", actual = data["bar"])
	}

	@Test
	fun testTypedInlineFragmentOnObject() = runTest {
		val schema = GraphQL.schema {
			val Dog by type

			Object<DogData>(Dog) {
				field("name" of String) { resolve { it.name } }
				field("barks" of Boolean) { resolve { it.barks } }
			}

			Query {
				field("dog" of Dog) {
					resolve { DogData("Rex", barks = true) }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val document = """
			{ dog { name ... on Dog { barks } } }
		""".trimIndent()
		val result = executor.serializeResult(executor.execute(document))
		assertEquals(
			expected = mapOf("data" to mapOf("dog" to mapOf("name" to "Rex", "barks" to true))),
			actual = result,
		)
	}

	// The field is typed as the `Pet` interface rather than as `Dog` on purpose: spreading `... on Cat`
	// directly inside a selection on `Dog` is not a valid document at all, because the two object types
	// are disjoint. Verified against graphql@17.0.2 — for `type Dog`/`type Cat` and `type Query { dog: Dog }`,
	// `validate(schema, parse('{ dog { name ... on Cat { meows } } }'))` reports:
	//   Fragment cannot be spread here as objects of type "Dog" can never be of type "Cat".
	// Spreading it through a shared interface is valid and still exercises the behaviour under test.
	@Test
	fun testTypedInlineFragmentOnWrongType() = runTest {
		val schema = GraphQL.schema {
			val Pet by type
			val Dog by type
			val Cat by type

			Interface(Pet) {
				field("name" of String)
			}

			Object<DogData>(Dog implements Pet) {
				field("name" of String) { resolve { it.name } }
				field("barks" of Boolean) { resolve { it.barks } }
			}

			Object<CatData>(Cat implements Pet) {
				field("name" of String) { resolve { it.name } }
				field("meows" of Boolean) { resolve { it.meows } }
			}

			Query {
				field("dog" of Pet) {
					resolve { DogData("Rex", barks = true) }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		// Inline fragment on Cat — should not be included since the value is a Dog
		val document = """
			{ dog { name ... on Cat { meows } } }
		""".trimIndent()
		val result = executor.serializeResult(executor.execute(document))
		val dogData = (result["data"] as Map<*, *>)["dog"] as Map<*, *>
		assertTrue("meows" !in dogData)
		assertEquals(expected = "Rex", actual = dogData["name"])
	}

	// `CollectSubfields()` concatenates the sub-selections of all merged fields and collects them in a single pass
	// sharing one `visitedFragments` set, so a fragment spread under two merged fields expands only once — the same
	// choice graphql-js `collectSubfields` makes, and one the draft's per-field formulation cannot distinguish. These
	// are the shapes where a differing visited-set scope would surface if it were observable at all; every expectation
	// below is the response of graphql@17.0.2 for the same schema and document.
	// https://spec.graphql.org/draft/#CollectSubfields()
	@Test
	fun testCollectSubfieldsSharesVisitedFragmentsAcrossMergedFields() = runTest {
		// A shared fragment beside a sibling selection contributes its field once, ahead of the sibling.
		assertMergedFieldResponse(
			document = "{ a { ...F } a { x } } fragment F on Node { y }",
			expectedNode = mapOf("y" to "Y", "x" to "X"),
		)

		// A fragment nested inside the shared fragment is expanded in place.
		assertMergedFieldResponse(
			document = "{ a { ...F } a { x } } fragment F on Node { y ...G } fragment G on Node { z }",
			expectedNode = mapOf("y" to "Y", "z" to "Z", "x" to "X"),
		)

		// The second spread is reached through two inline fragments rather than directly.
		assertMergedFieldResponse(
			document = "{ a { ...F } a { ... on Node { ... on Node { ...F } } } } fragment F on Node { y }",
			expectedNode = mapOf("y" to "Y"),
		)

		// Both spreads sit under type conditions that apply — the object type and an interface it implements.
		assertMergedFieldResponse(
			document = "{ a { ... on Node { ...F } } a { ... on Named { ...F } } } fragment F on Node { y }",
			expectedNode = mapOf("y" to "Y"),
		)

		// One spread is inside an inline fragment, the other is named.
		assertMergedFieldResponse(
			document = "{ a { ... on Node { ...F } } a { ...F } } fragment F on Node { y }",
			expectedNode = mapOf("y" to "Y"),
		)

		// The very same spread under both merged fields.
		assertMergedFieldResponse(
			document = "{ a { ...F } a { ...F } } fragment F on Node { y }",
			expectedNode = mapOf("y" to "Y"),
		)

		// A spread between two plain selections keeps the operation's field order.
		assertMergedFieldResponse(
			document = "{ a { x } a { ...F } a { z } } fragment F on Node { y }",
			expectedNode = mapOf("x" to "X", "y" to "Y", "z" to "Z"),
		)

		// The first spread is skipped, so the second must still expand.
		assertMergedFieldResponse(
			document = "{ a { ...F @skip(if: true) } a { ...F } } fragment F on Node { y }",
			expectedNode = mapOf("y" to "Y"),
		)

		// The type condition never applies, so neither spread contributes.
		assertMergedFieldResponse(
			document = "{ a { ...F } a { x } } fragment F on Named { x }",
			expectedNode = mapOf("x" to "X"),
		)

		// Two fragments each spreading the same inner fragment — the inner one expands once, in first position.
		assertMergedFieldResponse(
			document = "{ a { ...F } a { ...G } } fragment F on Node { y ...H } fragment G on Node { z ...H } fragment H on Node { w }",
			expectedNode = mapOf("y" to "Y", "w" to "W", "z" to "Z"),
		)
	}

	// A shared fragment spread under merged fields at differing nesting depth reaches a different parent each time,
	// so the visited set must not suppress the deeper expansion.
	@Test
	fun testCollectSubfieldsExpandsSharedFragmentAtDifferingDepths() = runTest {
		assertMergedFieldResponse(
			document = "{ a { next { ...F } } a { ...F } } fragment F on Node { y }",
			expectedNode = mapOf("next" to mapOf("y" to "nextY"), "y" to "Y"),
		)
	}

	private suspend fun assertMergedFieldResponse(document: String, expectedNode: Map<String, Any?>) {
		val executor = GExecutor.default(schema = mergedFieldSchema())

		assertEquals(
			actual = executor.serializeResult(executor.execute(document)),
			expected = mapOf("data" to mapOf("a" to expectedNode)),
			message = document,
		)
	}

	private data class DogData(val name: String, val barks: Boolean)
	private data class CatData(val name: String, val meows: Boolean)

	private data class NodeData(val x: String, val y: String, val z: String, val w: String, val next: NodeData?)

	private companion object {

		private val rootNode = NodeData(
			x = "X",
			y = "Y",
			z = "Z",
			w = "W",
			next = NodeData(x = "nextX", y = "nextY", z = "nextZ", w = "nextW", next = null),
		)

		private fun mergedFieldSchema() = GraphQL.schema {
			val Named by type
			val Node by type

			Interface(Named) {
				field("x" of String)
			}

			Object<NodeData>(Node implements Named) {
				field("x" of String) { resolve { it.x } }
				field("y" of String) { resolve { it.y } }
				field("z" of String) { resolve { it.z } }
				field("w" of String) { resolve { it.w } }
				field("next" of Node) { resolve { it.next } }
			}

			Query {
				field("a" of Node) { resolve { rootNode } }
			}
		}
	}
}
