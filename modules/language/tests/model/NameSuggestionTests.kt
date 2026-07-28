/*
 * The `Did you mean …?` clause graphql-js appends to an unknown-name message, ported from its `suggestionList`,
 * `didYouMean` and `naturalCompare`.
 *
 * Every expectation below was produced by *executing* graphql@17.0.2 — `suggestionList`, `didYouMean` and
 * `naturalCompare` imported from `graphql/jsutils/` — rather than read from its source.
 */
package testing

import io.fluidsonic.graphql.didYouMean
import io.fluidsonic.graphql.suggestionList
import kotlin.test.Test
import kotlin.test.assertEquals

class NameSuggestionTests {

	@Test
	fun closestName_isSuggested() {
		assertEquals(actual = suggestionList(input = "Two", options = listOf("Foo")), expected = listOf("Foo"))
		assertEquals(actual = suggestionList(input = "Type", options = listOf("__Type")), expected = listOf("__Type"))
		assertEquals(actual = suggestionList(input = "Strin", options = listOf("String", "Int")), expected = listOf("String"))
	}

	// A name too far from every option yields no suggestion at all.
	@Test
	fun distantName_isNotSuggested() {
		assertEquals(
			actual = suggestionList(input = "Missing", options = listOf("Query", "Int", "String", "Boolean", "Float", "ID")),
			expected = emptyList(),
		)
		assertEquals(actual = suggestionList(input = "Two", options = listOf("Foobar")), expected = emptyList())
		assertEquals(actual = suggestionList(input = "Query", options = listOf("Mutation")), expected = emptyList())
		assertEquals(actual = suggestionList(input = "Int", options = listOf("Float")), expected = emptyList())
	}

	// The threshold is `floor(input.length * 0.4) + 1` and is read from the *input* only, so the relation is not
	// symmetric: `abcd` suggests `ab` but `ab` does not suggest `abcd`.
	@Test
	fun threshold_dependsOnTheInputLengthAlone() {
		assertEquals(actual = suggestionList(input = "abcd", options = listOf("ab")), expected = listOf("ab"))
		assertEquals(actual = suggestionList(input = "ab", options = listOf("abcd")), expected = emptyList())
		assertEquals(actual = suggestionList(input = "abc", options = listOf("a")), expected = listOf("a"))
		assertEquals(actual = suggestionList(input = "a", options = listOf("abc")), expected = emptyList())
	}

	// Length 1 and 2 admit a distance of 1, length 3 and 4 a distance of 2, length 5 to 7 a distance of 3, and
	// length 10 a distance of 5.
	@Test
	fun thresholdBoundary_admitsExactlyTheMeasuredDistances() {
		assertEquals(actual = suggestionList(input = "X", options = listOf("Y")), expected = listOf("Y"))
		assertEquals(actual = suggestionList(input = "X", options = listOf("YZ")), expected = emptyList())
		assertEquals(actual = suggestionList(input = "ab", options = listOf("cd")), expected = emptyList())
		assertEquals(actual = suggestionList(input = "abcd", options = listOf("abXY")), expected = listOf("abXY"))
		assertEquals(actual = suggestionList(input = "abcd", options = listOf("aWXY")), expected = emptyList())
		assertEquals(actual = suggestionList(input = "abcde", options = listOf("abXYZ")), expected = listOf("abXYZ"))
		assertEquals(actual = suggestionList(input = "abcde", options = listOf("aWXYZ")), expected = emptyList())
		assertEquals(actual = suggestionList(input = "abcdefghij", options = listOf("abcdeVWXYZ")), expected = listOf("abcdeVWXYZ"))
		assertEquals(actual = suggestionList(input = "abcdefghij", options = listOf("abcdUVWXYZ")), expected = emptyList())
	}

	// A transposition costs one edit, not two — the distance is Damerau-Levenshtein rather than Levenshtein.
	@Test
	fun transposition_costsOneEdit() {
		assertEquals(actual = suggestionList(input = "ab", options = listOf("ba")), expected = listOf("ba"))
		assertEquals(actual = suggestionList(input = "abcd", options = listOf("badc")), expected = listOf("badc"))
		assertEquals(actual = suggestionList(input = "abcdef", options = listOf("bacdfe")), expected = listOf("bacdfe"))
	}

	// A difference in case alone counts as a single edit, whatever its extent.
	@Test
	fun caseDifference_costsOneEdit() {
		assertEquals(actual = suggestionList(input = "string", options = listOf("String")), expected = listOf("String"))
		assertEquals(actual = suggestionList(input = "STRING", options = listOf("String")), expected = listOf("String"))
		assertEquals(actual = suggestionList(input = "Foo", options = listOf("Foo", "foo", "FOO")), expected = listOf("Foo", "FOO", "foo"))
	}

	// Sorted by distance first and then by `naturalCompare`, which is why the option order does not matter.
	@Test
	fun suggestions_areSortedByDistanceThenNaturally() {
		assertEquals(
			actual = suggestionList(input = "Nope", options = listOf("Note", "Node", "Nope2", "Rope", "Hope")),
			expected = listOf("Hope", "Node", "Nope2", "Note", "Rope"),
		)
		assertEquals(actual = suggestionList(input = "Foo", options = listOf("Fooc", "Foob", "Fooa")), expected = listOf("Fooa", "Foob", "Fooc"))
		assertEquals(actual = suggestionList(input = "Foo", options = listOf("Fooab", "Fooa", "Fo")), expected = listOf("Fo", "Fooa", "Fooab"))
	}

	// `naturalCompare` reads a run of digits as a number, so `Foo9` sorts before `Foo10`.
	@Test
	fun equallyCloseNames_areSortedNumerically() {
		assertEquals(actual = suggestionList(input = "Foo", options = listOf("Foo10", "Foo9")), expected = listOf("Foo9", "Foo10"))
		assertEquals(actual = suggestionList(input = "Fooz", options = listOf("Foo10", "Foo9", "Foo2")), expected = listOf("Foo2", "Foo9", "Foo10"))
		assertEquals(actual = suggestionList(input = "A", options = listOf("a", "A2", "a1")), expected = listOf("A2", "a", "a1"))
	}

	// A digit run that starts with `0` is not read as a number at all, so `a01` sorts before `a1`.
	@Test
	fun leadingZero_stopsTheNumericRun() {
		assertEquals(actual = suggestionList(input = "abc", options = listOf("a1", "a01")), expected = listOf("a01", "a1"))
		assertEquals(actual = suggestionList(input = "abc", options = listOf("a2", "a02")), expected = listOf("a02", "a2"))
	}

	// `suggestionList` itself is uncapped; the cap belongs to `didYouMean`.
	@Test
	fun suggestionList_isUncapped() {
		assertEquals(
			actual = suggestionList(input = "Foo", options = listOf("Foa", "Fob", "Foc", "Fod", "Foe", "Fof", "Fog", "Foh")),
			expected = listOf("Foa", "Fob", "Foc", "Fod", "Foe", "Fof", "Fog", "Foh"),
		)
	}

	@Test
	fun didYouMean_formatsWithALeadingSpaceAndASerialComma() {
		assertEquals(actual = didYouMean(emptyList()), expected = "")
		assertEquals(actual = didYouMean(listOf("A")), expected = " Did you mean \"A\"?")
		assertEquals(actual = didYouMean(listOf("A", "B")), expected = " Did you mean \"A\" or \"B\"?")
		assertEquals(actual = didYouMean(listOf("A", "B", "C")), expected = " Did you mean \"A\", \"B\", or \"C\"?")
		assertEquals(actual = didYouMean(listOf("A", "B", "C", "D")), expected = " Did you mean \"A\", \"B\", \"C\", or \"D\"?")
	}

	// At most five suggestions are named, however many were found.
	@Test
	fun didYouMean_namesAtMostFiveSuggestions() {
		assertEquals(
			actual = didYouMean(listOf("A", "B", "C", "D", "E")),
			expected = " Did you mean \"A\", \"B\", \"C\", \"D\", or \"E\"?",
		)
		assertEquals(
			actual = didYouMean(listOf("A", "B", "C", "D", "E", "F")),
			expected = " Did you mean \"A\", \"B\", \"C\", \"D\", or \"E\"?",
		)
	}
}
