package testing

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.test.fail

/**
 * Gate — every normative element of the GraphQL specification is referenced from the code that implements it.
 *
 * The specification's element index is pinned in `tests/spec/SpecIndex.tsv`; `tests/spec/SpecIndex.md` explains its
 * shape and how to refresh it. Nothing here reaches the network: a build that fetched the draft would change meaning
 * whenever the draft did, silently and without a commit.
 *
 * Three assertions, and they bite in both directions:
 *
 * - every in-scope element is cited by at least one `.kt` file under any module's `sources` or `tests` directory;
 * - every citation names an element the index actually contains, which is what catches an anchor the draft renamed
 *   (`sec-Type-Kinds` became `sec-The-__Type-Type`) — a rename is otherwise silent, because some old identifiers
 *   survive as a legacy `<a name>` alias that still scrolls correctly in a browser;
 * - every excluded element carries a reason, so that an exclusion is a recorded decision rather than a silence.
 *
 * **This gate cannot judge whether a citation is *apt*.** It proves that a reference to an element exists somewhere,
 * never that the citing file implements what that element specifies. Five validation rules once headed with
 * `#sec-Fragment-Name-Uniqueness` while implementing something else entirely, and every assertion here would have
 * stayed green. Aptness is established by reading the section against the citing site, and pinned by the per-section
 * tests under `tests/spec/`, not by this class.
 */
class SpecCoverageTest {

	@Test
	fun testEveryInScopeElementIsCited() {
		val uncited = specIndex.filter { it.exclusionReason.isEmpty() && it.anchor !in citations }

		assertTrue(
			uncited.isEmpty(),
			"${uncited.size} in-scope specification elements are not cited anywhere under modules/*/sources or " +
				"modules/*/tests. Each needs `https://spec.graphql.org/draft/#<anchor>` at the site that implements " +
				"it — or, if it is not something this library implements, a row in SpecIndex.tsv recording why:\n" +
				uncited.joinToString("\n") { "  §${it.chapter} ${it.kind} ${it.anchor} — ${it.title}" },
		)
	}

	@Test
	fun testEveryCitationNamesAKnownElement() {
		val known = specIndex.mapTo(mutableSetOf()) { it.anchor }
		val unknown = citations.filterKeys { it !in known }

		assertTrue(
			unknown.isEmpty(),
			"Citations name ${unknown.size} anchors that the pinned draft does not contain. Either the draft renamed " +
				"or removed them — resolve each against the draft's current `id` attributes — or SpecIndex.tsv is " +
				"stale and needs regenerating:\n" +
				unknown.entries.joinToString("\n") { (anchor, files) -> "  $anchor — cited by ${files.joinToString(", ")}" },
		)
	}

	@Test
	fun testEveryExclusionCarriesAReason() {
		// An element is excluded exactly when it has a reason, so this can only fail if the index is hand-edited or
		// the generator grows a scope rule that forgets to state one.
		val blank = specIndex.filter { it.exclusionReason.isBlank() && it.anchor !in inScopeAnchors }

		assertTrue(blank.isEmpty(), "Excluded without a recorded reason: ${blank.map { it.anchor }}")
	}

	@Test
	fun testTheIndexIsWellFormed() {
		assertTrue(specIndex.size > 400, "SpecIndex.tsv looks truncated: only ${specIndex.size} rows.")

		val duplicates = specIndex.groupBy { it.anchor }.filterValues { it.size > 1 }.keys
		assertTrue(duplicates.isEmpty(), "SpecIndex.tsv lists these anchors more than once: $duplicates")

		assertEquals(
			actual = specIndex.mapTo(mutableSetOf()) { it.kind },
			expected = setOf("section", "algorithm", "production"),
			message = "SpecIndex.tsv contains an unexpected element kind.",
		)
	}
}

private class SpecElement(val kind: String, val anchor: String, val chapter: String, val title: String, val exclusionReason: String)

// `tests/…` and `..` are relative to the module directory, which is the working directory of `jvmTest`.
private val indexFile = File("tests/spec/SpecIndex.tsv")
private val modulesDirectory = File("..")

private val specIndex: List<SpecElement> = indexFile
	.also { if (!it.exists()) fail("Cannot find ${it.absolutePath}. Tests must run with the module directory as the working directory.") }
	.readLines()
	.filterNot { it.startsWith("#") || it.isBlank() }
	.map { line ->
		val columns = line.split('\t')
		require(columns.size == 6) { "Malformed row in ${indexFile.path}, expected 6 tab-separated columns: $line" }

		SpecElement(kind = columns[0], anchor = columns[1], chapter = columns[2], title = columns[4], exclusionReason = columns[5])
	}

private val inScopeAnchors: Set<String> = specIndex.filter { it.exclusionReason.isNotEmpty() }.mapTo(mutableSetOf()) { it.anchor }.let { excluded ->
	specIndex.mapNotNull { it.anchor.takeIf { anchor -> anchor !in excluded } }.toSet()
}

// A fragment identifier is a dot-separated run of anchor segments, optionally an algorithm's `()`. Matching dots only
// *between* segments is what keeps a sentence-ending period out of the anchor: `…#ExecuteCollectedFields().` cites
// `ExecuteCollectedFields()`, not `ExecuteCollectedFields().`.
private val citationPattern = Regex("""spec\.graphql\.org/draft/#([A-Za-z0-9_-]+(?:\.[A-Za-z0-9_-]+)*(?:\(\))?)""")

/** Every cited anchor, mapped to the module-relative paths of the files citing it. */
private val citations: Map<String, List<String>> = modulesDirectory
	.listFiles()
	.orEmpty()
	.flatMap { module -> listOf(File(module, "sources"), File(module, "tests")) }
	.filter { it.isDirectory }
	.flatMap { it.walkTopDown().filter { file -> file.isFile && file.extension == "kt" } }
	.flatMap { file -> citationPattern.findAll(file.readText()).map { it.groupValues[1] to file.invariantSeparatorsPath } }
	.groupBy({ it.first }, { it.second.substringAfter("../") })
