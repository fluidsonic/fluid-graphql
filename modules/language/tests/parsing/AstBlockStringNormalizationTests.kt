package testing

import io.fluidsonic.graphql.GStringValue
import io.fluidsonic.graphql.GValue
import kotlin.test.Test
import kotlin.test.assertEquals

// https://github.com/graphql/graphql-js/blob/master/src/language/__tests__/blockString-test.js
// https://spec.graphql.org/draft/#sec-String-Value.Block-Strings
// https://spec.graphql.org/draft/#sec-String-Value.Static-Semantics
class AstBlockStringNormalizationTests {

	@Test
	fun testNormalizesValue() {
		val input = """
			|
			|    Hello,
			|      World!
			|
			|    Yours,
			|      GraphQL.
		""".toBlockString()

		val parsed = (GValue.parse(input).valueWithoutErrorsOrThrow() as GStringValue).value

		assertEquals(
			expected = listOf("Hello,", "  World!", "", "Yours,", "  GraphQL."),
			actual = parsed.split('\n'),
		)
	}

	@Test
	fun testRemovesEmptyLeadingAndTrailingLines() {
		val input = """
			|
			|
			|    Hello,
			|      World!
			|
			|    Yours,
			|      GraphQL.
			|
			|
		""".toBlockString()

		val parsed = (GValue.parse(input).valueWithoutErrorsOrThrow() as GStringValue).value

		assertEquals(
			expected = listOf("Hello,", "  World!", "", "Yours,", "  GraphQL."),
			actual = parsed.split('\n'),
		)
	}

	@Test
	fun testRemovesBlankLeadingAndTrailingLines() {
		val input = """
			|  
			|        
			|    Hello,
			|      World!
			|
			|    Yours,
			|      GraphQL.
			|        
			|  
		""".toBlockString()

		val parsed = (GValue.parse(input).valueWithoutErrorsOrThrow() as GStringValue).value

		assertEquals(
			expected = listOf("Hello,", "  World!", "", "Yours,", "  GraphQL."),
			actual = parsed.split('\n'),
		)
	}

	// `BlockStringValue()` computes `commonIndent` over every line *but the first*, so the first line — which starts
	// right after the opening `"""` and therefore carries no indentation of its own — keeps its leading spaces while
	// the rest are dedented by the common indent of lines 2..n. Byte-identical to graphql@17.0.2.
	// https://spec.graphql.org/draft/#sec-String-Value.Block-Strings
	@Test
	fun testRetainsIndentationFromFirstLine() {
		val input = """
			|    Hello,
			|      World!
			|
			|    Yours,
			|      GraphQL.
		""".toBlockString()

		val parsed = (GValue.parse(input).valueWithoutErrorsOrThrow() as GStringValue).value

		assertEquals(
			expected = listOf("    Hello,", "  World!", "", "Yours,", "  GraphQL."),
			actual = parsed.split('\n'),
		)
	}

	@Test
	fun testDoesNotAlterTrailingSpaces() {
		val input = """
			|               
			|    Hello,     
			|      World!   
			|               
			|    Yours,     
			|      GraphQL. 
			|               
		""".toBlockString()

		val parsed = (GValue.parse(input).valueWithoutErrorsOrThrow() as GStringValue).value

		assertEquals(
			expected = listOf(
				"Hello,     ",
				"  World!   ",
				"           ",
				"Yours,     ",
				"  GraphQL. ",
			),
			actual = parsed.split('\n'),
		)
	}

	@Test
	fun testConsidersMixedTabsAndSpacesAsIndentation() {
		val input = """
			|	
			|	    Hello,
			|	      World!
			|	
			|	    Yours,
			|	      GraphQL.
			|
		""".toBlockString()

		val parsed = (GValue.parse(input).valueWithoutErrorsOrThrow() as GStringValue).value

		assertEquals(
			expected = listOf("Hello,", "  World!", "", "Yours,", "  GraphQL."),
			actual = parsed.split('\n'),
		)
	}

	// A single-line block string is entirely its own first line, which `BlockStringValue()` excludes from both the
	// `commonIndent` computation and the dedent — so its leading indentation and its trailing spaces both survive
	// verbatim. Byte-identical to graphql@17.0.2.
	// https://spec.graphql.org/draft/#sec-String-Value.Block-Strings
	@Test
	fun testSingleLineBlockStringKeepsItsLeadingIndentation() {
		val input = """
			|	    Hello
		""".toBlockString()

		val parsed = (GValue.parse(input).valueWithoutErrorsOrThrow() as GStringValue).value

		assertEquals(
			expected = listOf("\t    Hello"),
			actual = parsed.split('\n'),
		)
	}

	// https://spec.graphql.org/draft/#sec-String-Value.Block-Strings
	@Test
	fun testFirstLineIsExcludedFromCommonIndentComputation() {
		assertEquals(
			expected = "abc\ndef",
			actual = parseBlockString("\"\"\"abc\n    def\"\"\""),
		)
	}

	// https://spec.graphql.org/draft/#sec-String-Value.Block-Strings
	@Test
	fun testFirstLineKeepsItsOwnIndentation() {
		assertEquals(
			expected = "    abc\ndef",
			actual = parseBlockString("\"\"\"    abc\n    def\"\"\""),
		)
	}

	// https://spec.graphql.org/draft/#sec-String-Value.Block-Strings
	@Test
	fun testSingleLineBlockStringKeepsSurroundingSpaces() {
		assertEquals(
			expected = "   hello   ",
			actual = parseBlockString("\"\"\"   hello   \"\"\""),
		)
	}

	// `BlockStringCharacter :: \"""` is the production's sole escape and denotes a literal `"""`.
	// https://spec.graphql.org/draft/#sec-String-Value.Block-Strings
	@Test
	fun testBlockStringEscapedTripleQuote() {
		assertEquals(
			expected = "a\"\"\"b",
			actual = parseBlockString("\"\"\"a\\\"\"\"b\"\"\""),
		)
	}

	// A blank line under `BlockStringValue()`'s leading/trailing-blank-line stripping is a line whose only characters
	// are `WhiteSpace` (Space U+0020, Horizontal Tab U+0009) per the grammar. Form Feed (code point 12) and Vertical
	// Tab (code point 11) are not `WhiteSpace` and so must not cause a line to be treated as blank, even though
	// Kotlin's `String.isBlank()` would consider both of them blank.
	// https://spec.graphql.org/draft/#BlockString
	// https://spec.graphql.org/draft/#sec-White-Space
	// https://spec.graphql.org/draft/#BlockStringValue()
	@Test
	fun testFormFeedAndVerticalTabOnlyLinesAreNotStrippedAsBlank() {
		val formFeed = 12.toChar()
		val verticalTab = 11.toChar()
		val input = "\"\"\"" + "\n" + formFeed + "\n" + "Hello" + "\n" + verticalTab + "\n" + "\"\"\""

		assertEquals(
			expected = "" + formFeed + "\n" + "Hello" + "\n" + verticalTab,
			actual = parseBlockString(input),
		)
	}

	private fun parseBlockString(literal: String) = (GValue.parse(literal).valueWithoutErrorsOrThrow() as GStringValue).value

	private fun String.toBlockString() = "\"\"\"${this.trimMargin()}\"\"\""
}
