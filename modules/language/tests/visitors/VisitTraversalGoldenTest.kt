package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GNode
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GOperationType
import io.fluidsonic.graphql.GSelectionSet
import io.fluidsonic.graphql.accept
import io.fluidsonic.graphql.parallelize
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Gate S — the traversal every coordinator produces for a fixed corpus, recorded once and replayed on every run.
 *
 * The recorded stream is one line per event: the corpus entry, the traversal path, `enter` or `leave`, the visited
 * node's identity, and the index of the visitor the event belongs to. It deliberately leaves the visitors' data out:
 * how data is threaded is not part of the traversal's shape, so including it would make this gate fail for a change
 * that reorders nothing.
 *
 * The identity is the node's child path within the traversed tree, never an ordinal handed out in traversal order —
 * an ordinal renumbers two swapped sibling subtrees symmetrically and leaves the stream byte-identical, which is the
 * one defect this gate exists to catch. Both traversal paths are recorded so that a divergence between them shows up
 * here rather than only in whichever path a later test happens to exercise.
 *
 * A failure means the traversal changed, not that the recording went stale: fix the traversal rather than re-recording
 * the golden. The actual stream is written next to the build output so it can be diffed against the golden.
 */
class VisitTraversalGoldenTest {

	@Test
	fun testTraversesTheCorpusAsRecorded() {
		val actual = recordVisitTraversalCorpus().joinToString("\n")
		val expected = goldenFile.readText().trimEnd('\n')

		if (actual != expected) {
			actualFile.parentFile.mkdirs()
			actualFile.writeText(actual + "\n")
		}

		assertEquals(
			actual = actual,
			expected = expected,
			message = "The recorded traversal changed. Diff '${goldenFile.path}' against '${actualFile.path}' — and fix the traversal, not the golden.",
		)
	}

	private val actualFile = File("build/VisitTraversalGolden.actual.txt")
	private val goldenFile = File("tests/visitors/VisitTraversalGolden.txt")
}

/** The suffixes the recorder gives its visitors — they double as the visitor index in the recorded stream. */
private val recordedVisitorIndices = listOf("0", "1", "2")

/** Replays the whole corpus through both traversal paths and returns one line per traversal event. */
private fun recordVisitTraversalCorpus(): List<String> = visitTraversalCorpus.flatMap { (name, root) ->
	record(name = name, root = root, isParallel = false) + record(name = name, root = root, isParallel = true)
}

private fun record(name: String, root: GNode, isParallel: Boolean): List<String> {
	val target = StackCollectingVisitor.Target()
	val path = if (isParallel) "parallel" else "single"

	if (isParallel) {
		val visitors = recordedVisitorIndices.map { index -> StackCollectingVisitor(suffix = index, target = target) }
		root.accept(visitors.parallelize(), data = StackCollectingVisitor.Data())
	} else {
		root.accept(StackCollectingVisitor(suffix = recordedVisitorIndices.first(), target = target), data = StackCollectingVisitor.Data())
	}

	return target.events.map { event ->
		"$name $path ${if (event.isEnter) "enter" else "leave"} ${event.entry.nodeIdentity} #${event.entry.suffix}"
	}
}

/** Breadth from the two kitchen-sink fixtures, depth from a nested query no fixture provides. */
private val visitTraversalCorpus: List<Pair<String, GNode>> = listOf(
	"query" to GDocument.parse(kitchenSinkQuery.trimMargin()).valueWithoutErrorsOrThrow(),
	"schema" to GDocument.parse(kitchenSinkSchema.trimMargin()).valueWithoutErrorsOrThrow(),
	"nested" to nestedQueryDocument(depth = 8),
)

private fun nestedQueryDocument(depth: Int): GDocument {
	var selectionSet = GSelectionSet(selections = listOf(GFieldSelection(name = "id")))
	repeat(depth) {
		selectionSet = GSelectionSet(
			selections = listOf(
				GFieldSelection(name = "deeper", selectionSet = selectionSet),
				GFieldSelection(name = "sibling"),
			),
		)
	}

	return GDocument(definitions = listOf(GOperationDefinition(type = GOperationType.query, selectionSet = selectionSet)))
}
