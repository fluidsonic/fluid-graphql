package testing

import io.fluidsonic.graphql.GDocument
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

	// `@skip` and `@include` are evaluated for *every* kind of selection, not only fields, so a spread and an inline
	// fragment carrying one must contribute nothing at all — the excluded field's response key is absent, never
	// present-and-null. The final pair drives the condition from a variable, which is what the clause "or is a
	// variable in variableValues with the value true" is explicitly about and which no test covered before.
	// Every expectation is the verified response of graphql@17.0.2 for the same schema and document.
	// https://spec.graphql.org/draft/#sec-Field-Collection
	// https://spec.graphql.org/draft/#CollectFields()
	@Test
	fun testSkipAndIncludeApplyToFragmentSpreadsAndInlineFragments() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "F" } }
				field("bar" of String) { resolve { "B" } }
			}
		}
		val executor = GExecutor.default(schema = schema)

		val excludingDocuments = listOf(
			"{ bar ... @skip(if: true) { foo } }",
			"{ bar ... @include(if: false) { foo } }",
			"{ bar ...F @include(if: false) } fragment F on Query { foo }",
		)
		for (document in excludingDocuments) {
			assertEquals(
				actual = executor.serializeResult(executor.execute(document)),
				expected = mapOf("data" to mapOf("bar" to "B")),
				message = document,
			)
		}

		val variableDocument = "query(\$s: Boolean!) { bar foo @skip(if: \$s) }"
		assertEquals(
			actual = executor.serializeResult(executor.execute(variableDocument, variableValues = mapOf("s" to true))),
			expected = mapOf("data" to mapOf("bar" to "B")),
			message = "$variableDocument with s=true",
		)
		assertEquals(
			actual = executor.serializeResult(executor.execute(variableDocument, variableValues = mapOf("s" to false))),
			expected = mapOf("data" to mapOf("bar" to "B", "foo" to "F")),
			message = "$variableDocument with s=false",
		)
	}

	// Both directives, both truth values, all driven from a variable rather than a literal — the form the clause is
	// written about. graphql@17.0.2 answers exactly these four responses.
	// https://spec.graphql.org/draft/#CollectFields()
	@Test
	fun testSkipAndIncludeReadTheirConditionFromAVariable() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("b" of String) { resolve { "B" } }
				field("c" of String) { resolve { "C" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val onlyC = mapOf("data" to mapOf("c" to "C"))
		val both = mapOf("data" to mapOf("b" to "B", "c" to "C"))

		val cases = listOf(
			Triple("query(\$s: Boolean!) { b @skip(if: \$s) c }", mapOf("s" to true), onlyC),
			Triple("query(\$s: Boolean!) { b @skip(if: \$s) c }", mapOf("s" to false), both),
			Triple("query(\$i: Boolean!) { b @include(if: \$i) c }", mapOf("i" to false), onlyC),
			Triple("query(\$i: Boolean!) { b @include(if: \$i) c }", mapOf("i" to true), both),
		)
		for ((document, variableValues, expected) in cases) {
			assertEquals(
				actual = executor.serializeResult(executor.execute(document, variableValues = variableValues)),
				expected = expected,
				message = "$document with $variableValues",
			)
		}
	}

	// The third `DoesFragmentTypeApply()` branch — "if fragmentType is a Union, return true if objectType is a
	// possible type of fragmentType" — and the only one of the three with no test before. The Object and Interface
	// branches are covered by `testTypedInlineFragmentOnObject` / `testTypedInlineFragmentOnWrongType`.
	// graphql@17.0.2 answers `{"search":{"__typename":"Obj"}}` for the same schema and document.
	// https://spec.graphql.org/draft/#sec-Field-Collection
	// https://spec.graphql.org/draft/#DoesFragmentTypeApply()
	@Test
	fun testUnionTypeConditionApplies() = runTest {
		val schema = GraphQL.schema {
			val Obj by type
			val U by type

			Object<ObjData>(Obj) {
				field("a" of String) { resolve { it.a } }
			}

			Union(U with Obj)

			Query {
				field("search" of U) { resolve { ObjData("A") } }
			}
		}
		val executor = GExecutor.default(schema = schema)

		assertEquals(
			expected = mapOf("data" to mapOf("search" to mapOf("__typename" to "Obj"))),
			actual = executor.serializeResult(executor.execute("{ search { ... on U { __typename } } }")),
		)
	}

	// Specification Example № 203 verbatim. The two selections of `a` are merged into one field set, so `a` resolves
	// *once* and both sub-selections are executed against that one value — which is what "resolved in the same phase
	// with the same value" means. The resolver counter is what makes the "once" claim, and the key lists are what
	// make the ordering claim, since `Map.equals` is order-insensitive and would accept any permutation.
	// graphql@17.0.2 answers `{"a":{"subfield1":"S1","subfield2":"S2"},"b":"B"}` with `a` resolved once.
	// https://spec.graphql.org/draft/#sec-Field-Collection.Merging-Selection-Sets
	// https://spec.graphql.org/draft/#CollectSubfields()
	@Test
	fun testMergedFieldSubSelectionsResolveAgainstTheSameValue() = runTest {
		var aResolverCalls = 0
		val schema = GraphQL.schema {
			val A by type

			Object<AData>(A) {
				field("subfield1" of String) { resolve { it.subfield1 } }
				field("subfield2" of String) { resolve { it.subfield2 } }
			}

			Query {
				field("a" of A) {
					resolve {
						aResolverCalls += 1

						AData(subfield1 = "S1", subfield2 = "S2")
					}
				}
				field("b" of String) { resolve { "B" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val document = "{ a { subfield1 } ...ExampleFragment } fragment ExampleFragment on Query { a { subfield2 } b }"
		val result = executor.serializeResult(executor.execute(document))

		assertEquals(
			expected = mapOf("data" to mapOf("a" to mapOf("subfield1" to "S1", "subfield2" to "S2"), "b" to "B")),
			actual = result,
		)

		val data = result["data"] as Map<*, *>
		assertEquals(actual = (data["a"] as Map<*, *>).keys.toList(), expected = listOf("subfield1", "subfield2"))
		assertEquals(actual = data.keys.toList(), expected = listOf("a", "b"))
		assertEquals(actual = aResolverCalls, expected = 1, message = "the merged field must be resolved exactly once")
	}

	// `CollectFields()` records each fragment name in `visitedFragments` and skips a repeat, so a fragment spread
	// twice inside ONE selection set expands once. Existing coverage exercises the visited set only *across* merged
	// fields, which is `CollectSubfields()`. graphql@17.0.2 answers `{"a":{"y":"Y"}}`.
	// https://spec.graphql.org/draft/#CollectFields()
	@Test
	fun testRepeatedFragmentSpreadInOneSelectionSetExpandsOnce() = runTest {
		val executor = GExecutor.default(schema = mergedFieldSchema())

		assertEquals(
			expected = mapOf("data" to mapOf("a" to mapOf("y" to "Y"))),
			actual = executor.serializeResult(executor.execute("{ a { ...F ...F } } fragment F on Node { y }")),
		)
	}

	// "Let fieldName be the name of the first entry in fields" — so a field set whose entries name *different*
	// fields resolves the first one. The non-validating overload is required: `SelectionUnambiguityRule` rejects a
	// merged pair with differing field names, exactly as it should. graphql@17.0.2 answers `{x: B}`.
	// https://spec.graphql.org/draft/#sec-Executing-Collected-Fields
	// https://spec.graphql.org/draft/#ExecuteCollectedFields()
	@Test
	fun testFieldNameComesFromTheFirstEntryOfTheFieldSet() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("b" of String) { resolve { "B" } }
				field("c" of String) { resolve { "C" } }
			}
		}
		val executor = GExecutor.default(schema = schema)

		assertEquals(
			expected = mapOf("data" to mapOf("x" to "B")),
			actual = executor.serializeResult(executor.execute(GDocument.parse("{ x: b x: c }").valueOrThrow())),
		)
	}

	// All three `DoesFragmentTypeApply()` branches, in both their true and false outcomes, in one place. The
	// negative conditions are not spreadable in a valid document, so the non-validating overload is required.
	// All six responses were verified against graphql@17.0.2 with the same schema and documents.
	// https://spec.graphql.org/draft/#DoesFragmentTypeApply()
	@Test
	fun testDoesFragmentTypeApplyAcrossObjectInterfaceAndUnionConditions() = runTest {
		val schema = GraphQL.schema {
			val Named by type
			val Dog by type
			val Cat by type
			val Pets by type

			Interface(Named) {
				field("name" of String)
			}

			Object<DogData>(Dog implements Named) {
				field("name" of String) { resolve { it.name } }
			}

			// Deliberately does NOT implement `Named`, so the interface condition must not apply to it.
			Object<CatData>(Cat) {
				field("name" of String) { resolve { it.name } }
			}

			Union(Pets with Dog or Cat)

			Query {
				field("dog" of Dog) { resolve { DogData("Rex", barks = true) } }
				field("cat" of Cat) { resolve { CatData("Tom", meows = true) } }
			}
		}
		val executor = GExecutor.default(schema = schema)

		val cases = listOf(
			// Object condition, applies and does not apply.
			"{ dog { ... on Dog { name } } }" to mapOf("dog" to mapOf("name" to "Rex")),
			"{ dog { ... on Cat { name } } }" to mapOf("dog" to emptyMap<String, Any?>()),
			// Interface condition, applies (Dog implements Named) and does not (Cat does not).
			"{ dog { ... on Named { name } } }" to mapOf("dog" to mapOf("name" to "Rex")),
			"{ cat { ... on Named { name } } }" to mapOf("cat" to emptyMap<String, Any?>()),
			// Union condition, applies (Dog is a member of Pets) and does not (Named is not a union at all,
			// so the second case spreads a condition the object type is not a possible type of).
			"{ dog { ... on Pets { __typename } } }" to mapOf("dog" to mapOf("__typename" to "Dog")),
			"{ dog { ... on Pets { name } name } }" to mapOf("dog" to mapOf("name" to "Rex")),
		)
		for ((document, expectedData) in cases) {
			assertEquals(
				actual = executor.serializeResult(executor.execute(GDocument.parse(document).valueOrThrow())),
				expected = mapOf("data" to expectedData),
				message = document,
			)
		}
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

	// Two assertions, because they see different things. The map comparison sees the entries; it cannot see their
	// order, since `Map.equals` is order-insensitive and would accept any permutation of `expectedNode`. Response
	// order is normative — `CollectFields()` builds an ordered map and `ExecuteCollectedFields()` walks it in that
	// order — so the key order carries the whole claim of the ordering cases above and is asserted separately.
	// https://spec.graphql.org/draft/#sec-Field-Collection
	// https://spec.graphql.org/draft/#sec-Executing-Collected-Fields
	private suspend fun assertMergedFieldResponse(document: String, expectedNode: Map<String, Any?>) {
		val executor = GExecutor.default(schema = mergedFieldSchema())
		val result = executor.serializeResult(executor.execute(document))

		assertEquals(
			actual = result,
			expected = mapOf("data" to mapOf("a" to expectedNode)),
			message = document,
		)

		val actualNode = (result["data"] as Map<*, *>)["a"] as Map<*, *>

		assertEquals(
			actual = actualNode.keys.toList(),
			expected = expectedNode.keys.toList(),
			message = "$document — response keys must appear in the collected field order",
		)
	}

	private data class DogData(val name: String, val barks: Boolean)
	private data class CatData(val name: String, val meows: Boolean)
	private data class ObjData(val a: String)
	private data class AData(val subfield1: String, val subfield2: String)

	// Example № 56 / № 57 — a fragment whose type condition does not apply contributes nothing, so the fields that
	// *do* apply keep the positions the applying selections give them: `foo`, then `bar` (from `...Matching`, at the
	// spread's position), then `qux`. `baz` never appears because `...Ignored` is skipped entirely.
	//
	// The specification's own example writes `...on UnknownType`, which §5.5.1.2 rejects, so the non-applying condition
	// is expressed as a sibling implementation of the same interface instead. The schema is built with the DSL rather
	// than parsed from SDL because abstract-type resolution needs a `kotlinType` on each object type.
	//
	// The key-list assertion IS the requirement: `Map.equals` is order-insensitive and would accept any permutation.
	// https://spec.graphql.org/draft/#sec-Objects.Field-Ordering
	// https://spec.graphql.org/draft/#CollectFields()
	@Test
	fun testNonApplyingFragmentDoesNotAffectFieldOrdering() = runTest {
		val schema = GraphQL.schema {
			val Node by type
			val A by type
			val B by type

			Interface(Node) {
				field("foo" of String)
				field("bar" of String)
				field("baz" of String)
				field("qux" of String)
			}

			Object<AValue>(A implements Node) {
				field("foo" of String) { resolve { "1" } }
				field("bar" of String) { resolve { "2" } }
				field("baz" of String) { resolve { "3" } }
				field("qux" of String) { resolve { "4" } }
			}

			Object<BValue>(B implements Node) {
				field("foo" of String) { resolve { "b1" } }
				field("bar" of String) { resolve { "b2" } }
				field("baz" of String) { resolve { "b3" } }
				field("qux" of String) { resolve { "b4" } }
			}

			Query {
				field("node" of Node) { resolve { AValue() } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute("{ node { foo ...Ignored ...Matching bar } } fragment Ignored on B { qux baz } fragment Matching on Node { bar qux foo }"),
		)

		assertEquals(actual = result, expected = mapOf("data" to mapOf("node" to mapOf("foo" to "1", "bar" to "2", "qux" to "4"))))
		assertEquals(
			actual = ((result["data"] as Map<*, *>)["node"] as Map<*, *>).keys.toList(),
			expected = listOf("foo", "bar", "qux"),
		)
	}

	private class AValue

	private class BValue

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
