package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GNode
import io.fluidsonic.graphql.GSelectionSet
import io.fluidsonic.graphql.Visitor
import io.fluidsonic.graphql.accept
import io.fluidsonic.graphql.parallelize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue

/**
 * Gate U — the properties every traversal must have, derived from the tree rather than from a recording.
 *
 * Unlike the golden of [VisitTraversalGoldenTest] these assertions do not pin *which* traversal a coordinator
 * produces, only that whichever it produces enters every reachable node exactly once per visitor and pairs its enters
 * with leaves in LIFO order. A coordinator that reordered the corpus consistently would satisfy this and fail the
 * golden; one that dropped or double-visited a subtree fails here whatever the recording says.
 */
class VisitTraversalPropertiesTest {

	@Test
	fun testEntersEveryReachableNodeExactlyOnce() {
		for ((name, root) in propertyCorpus) {
			val target = StackCollectingVisitor.Target()

			root.accept(StackCollectingVisitor(target = target), data = StackCollectingVisitor.Data())

			assertEquals(
				actual = target.enteredIdentities,
				expected = reachableIdentities(root),
				message = "Corpus entry '$name' was not entered node for node.",
			)
		}
	}

	@Test
	fun testEntersEveryReachableNodeExactlyOnce_parallel() {
		for ((name, root) in propertyCorpus) {
			val target = StackCollectingVisitor.Target()

			root.accept(propertyVisitors(target).parallelize(), data = StackCollectingVisitor.Data())

			for (suffix in propertyVisitorSuffixes) {
				assertEquals(
					actual = target.enteredIdentitiesOf(suffix),
					expected = reachableIdentities(root),
					message = "Corpus entry '$name' was not entered node for node by visitor '$suffix'.",
				)
			}
		}
	}

	@Test
	fun testLeavesEveryEnteredNodeOnceInLifoOrder() {
		for ((name, root) in propertyCorpus) {
			val target = StackCollectingVisitor.Target()

			root.accept(StackCollectingVisitor(target = target), data = StackCollectingVisitor.Data())

			assertLifoPairing(target = target, suffix = "", corpusName = name)
		}
	}

	@Test
	fun testLeavesEveryEnteredNodeOnceInLifoOrder_parallel() {
		for ((name, root) in propertyCorpus) {
			val target = StackCollectingVisitor.Target()

			root.accept(propertyVisitors(target).parallelize(), data = StackCollectingVisitor.Data())

			for (suffix in propertyVisitorSuffixes) {
				assertLifoPairing(target = target, suffix = suffix, corpusName = name)
			}
		}
	}

	@Test
	fun testEntersNoNodeBelowASkippedAncestor() {
		val skipsChildren = { node: GNode -> node is GSelectionSet }

		for ((name, root) in propertyCorpus) {
			val target = StackCollectingVisitor.Target()

			root.accept(StackCollectingVisitor(target = target, skipsChildrenInNode = skipsChildren), data = StackCollectingVisitor.Data())

			assertEquals(
				actual = target.enteredIdentities,
				expected = reachableIdentities(root, descendsInto = { node -> !skipsChildren(node) }),
				message = "Corpus entry '$name' was not entered down to, and no further than, its skipped selection sets.",
			)
		}
	}

	// A skip is per visitor: the nodes one visitor hides from itself are still due to every other visitor.
	@Test
	fun testEntersNoNodeBelowASkippedAncestor_parallel() {
		val skipsChildren = { node: GNode -> node is GSelectionSet }
		val skippingSuffix = propertyVisitorSuffixes.last()

		for ((name, root) in propertyCorpus) {
			val target = StackCollectingVisitor.Target()
			val visitors = propertyVisitorSuffixes.map { suffix ->
				StackCollectingVisitor(
					suffix = suffix,
					target = target,
					skipsChildrenInNode = { node -> suffix == skippingSuffix && skipsChildren(node) },
				)
			}

			root.accept(visitors.parallelize(), data = StackCollectingVisitor.Data())

			for (suffix in propertyVisitorSuffixes) {
				val descendsInto = { node: GNode -> suffix != skippingSuffix || !skipsChildren(node) }

				assertEquals(
					actual = target.enteredIdentitiesOf(suffix),
					expected = reachableIdentities(root, descendsInto = descendsInto),
					message = "Corpus entry '$name' was not entered as visitor '$suffix' expects with visitor '$skippingSuffix' skipping.",
				)
			}
		}
	}

	private fun assertLifoPairing(target: StackCollectingVisitor.Target, suffix: String, corpusName: String) {
		val open = mutableListOf<StackCollectingVisitor.Target.Entry>()

		for (event in target.events.filter { it.entry.suffix == suffix }) {
			if (event.isEnter) {
				open += event.entry
			} else {
				assertTrue(open.isNotEmpty(), "Visitor '$suffix' left '${event.entry.label}' of '$corpusName' without having entered anything.")
				assertSame(
					actual = open.removeLast(),
					expected = event.entry,
					message = "Visitor '$suffix' left '${event.entry.label}' of '$corpusName' out of LIFO order.",
				)
			}
		}

		assertTrue(open.isEmpty(), "Visitor '$suffix' never left ${open.map { it.label }} of '$corpusName'.")
	}
}

private val propertyVisitorSuffixes = listOf(".A", ".B")

private fun propertyVisitors(target: StackCollectingVisitor.Target) = propertyVisitorSuffixes.map { suffix ->
	StackCollectingVisitor(suffix = suffix, target = target) as Visitor<StackCollectingVisitor.Data>
}

/**
 * Every identity a traversal of [root] must enter, in the order a pre-order traversal reaches them.
 *
 * Derived from `GNode.children()` alone, so it is independent of how any coordinator descends. [descendsInto]
 * models a visitor skipping a node's children: the node itself is still reached, nothing below it is.
 */
private fun reachableIdentities(root: GNode, descendsInto: (node: GNode) -> Boolean = { true }): List<String> {
	val identities = mutableListOf<String>()

	fun collect(node: GNode, identity: String) {
		identities += identity

		if (descendsInto(node)) {
			node.children().forEachIndexed { index, child -> collect(node = child, identity = "$identity[$index]") }
		}
	}

	collect(node = root, identity = "root")

	return identities
}

private val propertyCorpus: List<Pair<String, GNode>> = listOf(
	"query" to GDocument.parse(kitchenSinkQuery.trimMargin()).valueWithoutErrorsOrThrow(),
	"schema" to GDocument.parse(kitchenSinkSchema.trimMargin()).valueWithoutErrorsOrThrow(),
	"repeatedSiblings" to GDocument.parse("query { field { inner } field { inner } }").valueWithoutErrorsOrThrow(),
	"singleField" to GDocument.parse("{ field }").valueWithoutErrorsOrThrow(),
	"detachedSelectionSet" to GSelectionSet(selections = listOf(GFieldSelection(name = "field"))),
	"sharedNodeObject" to sharedNodeObjectSelectionSet(),
)

/**
 * A tree in which one node object sits at two positions under the same parent — a shape no parsed document produces,
 * and the only one in which the identity scheme and this test's numbering could disagree.
 *
 * The traversal enters that object once per position, so both positions must be numbered, which is what the two
 * `sharedNodeObject` positions here pin.
 */
private fun sharedNodeObjectSelectionSet(): GSelectionSet {
	val shared = GFieldSelection(name = "shared")

	return GSelectionSet(selections = listOf(shared, GFieldSelection(name = "other"), shared))
}
