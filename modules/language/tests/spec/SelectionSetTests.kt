package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GFragmentSelection
import io.fluidsonic.graphql.GInlineFragmentSelection
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GSelectionSet
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// GraphQL Spec — Selection Sets
// https://spec.graphql.org/draft/#sec-Selection-Sets
// https://spec.graphql.org/draft/#SelectionSet
class SelectionSetTests {

	// `SelectionSet : { Selection+ }` — the `+` is the requirement, so `{ }` cannot parse.
	@Test
	fun testRejectsEmptySelectionSet() {
		val error = GDocument.parse("{ }").errors.single()

		assertEquals(actual = error.message, expected = "Syntax Error: Expected Name, found \"}\".")
		assertEquals(actual = error.origins.single().line, expected = 1)
		assertEquals(actual = error.origins.single().column, expected = 3)
	}

	// `Selection : Field | FragmentSpread | InlineFragment`.
	@Test
	fun testAllThreeSelectionAlternativesParse() {
		val selections = parseSelectionSet("{ f ...F ... on T { g } }").selections

		assertEquals(actual = selections.size, expected = 3)
		assertTrue(selections[0] is GFieldSelection, "First selection must be a field.")
		assertTrue(selections[1] is GFragmentSelection, "Second selection must be a fragment spread.")
		assertTrue(selections[2] is GInlineFragmentSelection, "Third selection must be an inline fragment.")
	}

	// "an ordered set of selections" — source order is preserved and is not normalised away.
	@Test
	fun testSelectionsPreserveSourceOrder() {
		assertEquals(
			actual = parseSelectionSet("{ z y x }").selections.map { (it as GFieldSelection).name },
			expected = listOf("z", "y", "x"),
		)
	}

	@Test
	fun testExample6() {
		assertEquals(
			actual = parseSelectionSet("{\n  id\n  firstName\n  lastName\n}").selections.map { (it as GFieldSelection).name },
			expected = listOf("id", "firstName", "lastName"),
		)
	}

	private fun parseSelectionSet(source: String): GSelectionSet = (
		GDocument.parse(source).valueWithoutErrorsOrThrow().definitions.single() as GOperationDefinition
		).selectionSet
}
