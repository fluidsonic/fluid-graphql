package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GNode
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GOperationType
import io.fluidsonic.graphql.GSelectionSet
import io.fluidsonic.graphql.Visit
import io.fluidsonic.graphql.Visitor
import io.fluidsonic.graphql.accept
import io.fluidsonic.graphql.parallelize
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Depth parity — a traversal must clear whatever nesting the parser can produce, on both paths.
 *
 * The parser is recursive descent and stays that way, which makes it the pipeline's binding depth limit; a traversal
 * that gives out earlier moves the limit somewhere nobody expects it. Measured on a default JVM stack, the parser
 * handled 3750 levels of selection nesting and overflowed at 4000, so [nestingDepth] sits more than an order of
 * magnitude above any document that can reach a visitor at all.
 *
 * The tree is built rather than parsed on purpose: parsing a document this deep is the very thing that cannot work,
 * so a parsed fixture would measure the parser instead of the traversal.
 */
class VisitNestingDepthTest {

	private val nestingDepth = 100_000

	// One node per level per kind: the selection set, the field selection nested in it, and that field's name.
	private val expectedNodeCount = 2 + 3 * (nestingDepth + 1)

	@Test
	fun testTraversesADeeplyNestedTreeWithASingleVisitor() {
		val visitor = CountingVisitor()

		nestedDocument(depth = nestingDepth).accept(visitor)

		assertEquals(actual = visitor.nodeCount, expected = expectedNodeCount)
	}

	@Test
	fun testTraversesADeeplyNestedTreeInParallel() {
		val visitors = List(3) { CountingVisitor() }

		nestedDocument(depth = nestingDepth).accept(visitors.parallelize(), data = null)

		for (visitor in visitors) {
			assertEquals(actual = visitor.nodeCount, expected = expectedNodeCount)
		}
	}

	/** Counts nodes rather than recording them: a recording of this many nodes would measure the recorder. */
	private class CountingVisitor : Visitor<Nothing?>() {

		var nodeCount = 0
			private set

		override fun onNode(node: GNode, data: Nothing?, visit: Visit) {
			nodeCount += 1
		}
	}
}

private fun nestedDocument(depth: Int): GDocument {
	var selectionSet = GSelectionSet(selections = listOf(GFieldSelection(name = "id")))
	repeat(depth) {
		selectionSet = GSelectionSet(selections = listOf(GFieldSelection(name = "deeper", selectionSet = selectionSet)))
	}

	return GDocument(definitions = listOf(GOperationDefinition(type = GOperationType.query, selectionSet = selectionSet)))
}
