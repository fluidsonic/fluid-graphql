package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GFloatValue
import io.fluidsonic.graphql.GIntValue
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GStringValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// Lexer-level conformance with https://spec.graphql.org/draft/#sec-String-Value.Escape-Sequences
// https://spec.graphql.org/draft/#sec-String-Value
// https://spec.graphql.org/draft/#sec-String-Value.Static-Semantics
// Behaviour pinned against graphql-js 17.0.2.
class LexerTests {

	// -- Gate AA: Unicode escapes, both syntaxes named --

	@Test
	fun testUnicodeEscape_bracedFixedAndLiteralFormsAllYieldSameCharacter() {
		val emoji = "\uD83D\uDE00"

		assertEquals(actual = parseStringArgument("\"\\u{1F600}\""), expected = emoji)
		assertEquals(actual = parseStringArgument("\"\\uD83D\\uDE00\""), expected = emoji)
		assertEquals(actual = parseStringArgument("\"$emoji\""), expected = emoji)
	}

	@Test
	fun testUnicodeEscape_bracedFormAcceptsAsciiAndLeadingZeros() {
		assertEquals(actual = parseStringArgument("\"\\u{41}\""), expected = "A")
		assertEquals(actual = parseStringArgument("\"\\u{0041}\""), expected = "A")
		assertEquals(actual = parseStringArgument("\"\\u{00000041}\""), expected = "A")
		assertEquals(actual = parseStringArgument("\"\\u{1f600}\""), expected = "\uD83D\uDE00")
		assertEquals(actual = parseStringArgument("\"\\u{10FFFF}\""), expected = "\uDBFF\uDFFF")
	}

	@Test
	fun testUnicodeEscape_rejectsCodePointAboveMaximum() {
		assertEquals(
			actual = parseError("{ f(x: \"\\u{110000}\") }"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\u{110000}\".",
		)
	}

	@Test
	fun testUnicodeEscape_rejectsEmptyBraces() {
		assertEquals(
			actual = parseError("{ f(x: \"\\u{}\") }"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\u{}\".",
		)
	}

	@Test
	fun testUnicodeEscape_rejectsOverlongHexRun() {
		assertEquals(
			actual = parseError("{ f(x: \"\\u{FFFFFFFFFFFF}\") }"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\u{FFFFFFFF\".",
		)
	}

	@Test
	fun testUnicodeEscape_rejectsNonHexDigits() {
		assertEquals(
			actual = parseError("{ f(x: \"\\u{ZZ}\") }"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\u{Z\".",
		)
	}

	@Test
	fun testUnicodeEscape_rejectsUnterminatedBraces() {
		assertEquals(
			actual = parseError("{ f(x: \"\\u{41\") }"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\u{41\"\".",
		)
	}

	@Test
	fun testUnicodeEscape_rejectsLoneSurrogateInFixedForm() {
		assertEquals(
			actual = parseError("{ f(x: \"\\uD83D\") }"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\uD83D\".",
		)
	}

	@Test
	fun testUnicodeEscape_rejectsLoneSurrogateInBracedForm() {
		assertEquals(
			actual = parseError("{ f(x: \"\\u{D83D}\") }"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\u{D83D}\".",
		)
	}

	@Test
	fun testUnicodeEscape_rejectsTrailingSurrogateWithoutLeadingSurrogate() {
		assertEquals(
			actual = parseError("{ f(x: \"\\uDE00\\uD83D\") }"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\uDE00\".",
		)
	}

	// The SurrogatePair production is defined over the fixed-width form only, so a pair may
	// never be assembled from a braced half. All three mixed spellings must be rejected.
	@Test
	fun testUnicodeEscape_rejectsSurrogatePairingInvolvingBracedForm() {
		assertEquals(
			actual = parseError("{ f(x: \"\\u{D83D}\\u{DE00}\") }"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\u{D83D}\".",
		)
		assertEquals(
			actual = parseError("{ f(x: \"\\u{D83D}\\uDE00\") }"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\u{D83D}\".",
		)
		assertEquals(
			actual = parseError("{ f(x: \"\\uD83D\\u{DE00}\") }"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\uD83D\".",
		)
	}

	@Test
	fun testBlockString_doesNotProcessEscapeSequences() {
		val value = parseStringArgument("\"\"\"\\u{1F600}\"\"\"")

		assertEquals(actual = value, expected = "\\u{1F600}")
		assertEquals(actual = value.length, expected = 9)
	}

	// -- Step 10a: truncated escapes are syntax errors, not crashes --

	@Test
	fun testStringEscape_rejectsTruncatedBackslashAtEndOfInput() {
		assertEquals(
			actual = parseError("{ f(x: \"\\"),
			expected = "Syntax Error: Invalid character escape sequence: \"\\\".",
		)
	}

	@Test
	fun testUnicodeEscape_rejectsTruncatedSequencesAtEndOfInput() {
		assertEquals(
			actual = parseError("{ f(x: \"\\u"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\u\".",
		)
		assertEquals(
			actual = parseError("{ f(x: \"\\u{"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\u{\".",
		)
		assertEquals(
			actual = parseError("{ f(x: \"\\u{41"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\u{41\".",
		)
		assertEquals(
			actual = parseError("{ f(x: \"\\uD8"),
			expected = "Syntax Error: Invalid Unicode escape sequence: \"\\uD8\".",
		)
	}

	@Test
	fun testStringEscape_rejectsUnknownEscapeCharacter() {
		assertEquals(
			actual = parseError("{ f(x: \"\\q\") }"),
			expected = "Syntax Error: Invalid character escape sequence: \"\\q\".",
		)
	}

	// -- Step 10c / gate B: a non-finite float is a syntax error rather than a crash --

	@Test
	fun testFloatValue_rejectsMagnitudeExceedingDoublePrecisionRange() {
		assertEquals(
			actual = parseError("{ f(x: 1e400) }"),
			expected = "Syntax Error: Invalid Float value '1e400'.",
		)
		assertEquals(
			actual = parseError("{ f(x: -1e400) }"),
			expected = "Syntax Error: Invalid Float value '-1e400'.",
		)
	}

	// An integer literal beyond 32 bits is NOT a syntax error: `IntValue` carries no range limit, and the 32-bit bound
	// is `Int`'s input-coercion rule (§3.5.1), reported as a request error by the scalar itself —
	// `LiteralInputCoercionMatrixTests.testIntRefusesAnIntegerLiteralBeyond32Bits` pins that. Refusing it here would
	// also keep it away from `Float`, whose input coercion must accept an integer input value.
	//
	// Nor is a magnitude beyond `Long` refused: `GIntValue` stores the literal's raw digit string rather than a
	// fixed-width number, matching graphql@17.0.2, which keeps the source text and never rejects any integer literal
	// lexically — there is no ceiling left to hit.
	// https://spec.graphql.org/draft/#IntValue
	// https://spec.graphql.org/draft/#sec-Int.Input-Coercion
	@Test
	fun testIntValue_acceptsAnyMagnitude() {
		assertNull(parseErrorOrNull("{ f(x: 2147483648) }"))
		assertNull(parseErrorOrNull("{ f(x: -2147483649) }"))
		assertNull(parseErrorOrNull("{ f(x: 9223372036854775807) }"))
		assertNull(parseErrorOrNull("{ f(x: 9223372036854775808) }"))
		assertNull(parseErrorOrNull("{ f(x: -9223372036854775809) }"))

		// Forty digits: an order of magnitude past `Long.MAX_VALUE` (19 digits), where a `Long`-backed literal could
		// never have parsed at all.
		assertNull(parseErrorOrNull("{ f(x: 1234567890123456789012345678901234567890) }"))
		assertNull(parseErrorOrNull("{ f(x: -1234567890123456789012345678901234567890) }"))
	}

	// `ExponentPart :: ExponentIndicator Sign? Digit+` — the `Digit+` requires at least one digit, so an indicator (or
	// an indicator plus a bare sign) with nothing following it is a syntax error rather than a truncated FloatValue.
	// https://spec.graphql.org/draft/#ExponentPart
	@Test
	fun testExponentPartRequiresAtLeastOneDigit() {
		assertTrue(GDocument.parse("{ f(a: 1e) }").errors.isNotEmpty())
		assertTrue(GDocument.parse("{ f(a: 1e+) }").errors.isNotEmpty())
	}

	// -- Gate AB: token limit --

	@Test
	fun testMaxTokens_abortsOnTheTokenAfterTheLimit() {
		// `{ f }` is exactly three tokens: `{`, `f`, `}`.
		assertEquals(actual = parseErrorWithTokenLimit("{ f }", maxTokens = 3), expected = null)
		assertEquals(
			actual = parseErrorWithTokenLimit("{ f }", maxTokens = 2),
			expected = "Syntax Error: Document contains more than 2 tokens. Parsing aborted.",
		)
	}

	@Test
	fun testMaxTokens_zeroAbortsImmediately() {
		assertEquals(
			actual = parseErrorWithTokenLimit("{ f }", maxTokens = 0),
			expected = "Syntax Error: Document contains more than 0 tokens. Parsing aborted.",
		)
	}

	@Test
	fun testMaxTokens_doesNotCountWhitespaceCommasCommentsOrEndOfInput() {
		// Still exactly the same three tokens as `{ f }`.
		val content = "# leading\n{ f }  ,,, \n# trailing"

		assertEquals(actual = parseErrorWithTokenLimit(content, maxTokens = 3), expected = null)
		assertEquals(
			actual = parseErrorWithTokenLimit(content, maxTokens = 2),
			expected = "Syntax Error: Document contains more than 2 tokens. Parsing aborted.",
		)
	}

	@Test
	fun testMaxTokens_countsBlockStringAsSingleToken() {
		// `{`, `f`, `(`, `x`, `:`, the block string, `)` and `}` — eight tokens.
		val content = "{ f(x: \"\"\"a\nb\"\"\") }"

		assertEquals(actual = parseErrorWithTokenLimit(content, maxTokens = 8), expected = null)
		assertEquals(
			actual = parseErrorWithTokenLimit(content, maxTokens = 7),
			expected = "Syntax Error: Document contains more than 7 tokens. Parsing aborted.",
		)
	}

	@Test
	fun testMaxTokens_unsetPermitsLargeDocument() {
		val content = (1..5_000).joinToString(separator = " ", prefix = "{ ", postfix = " }") { "f$it" }
		val document = GDocument.parse(content).valueWithoutErrorsOrThrow()

		assertEquals(actual = document.definitions.size, expected = 1)
	}

	// -- Gate AC: StringCharacter and BlockStringCharacter --
	//
	// `StringCharacter :: SourceCharacter but not " or \ or LineTerminator`, so every C0 control belongs to a string's
	// value and only an unpaired surrogate is refused. Messages match graphql@17.0.2.
	// https://spec.graphql.org/draft/#sec-String-Value

	@Test
	fun testStringValue_acceptsRawNonPrintableControlCharacter() {
		assertEquals(actual = parseStringArgument("\"a\u0007b\""), expected = "a\u0007b")
	}

	@Test
	fun testBlockString_acceptsRawNonPrintableControlCharacter() {
		assertEquals(actual = parseStringArgument("\"\"\"a\u0007b\"\"\""), expected = "a\u0007b")
	}

	@Test
	fun testStringValue_rejectsUnpairedSurrogate() {
		assertEquals(actual = parseError("{ f(x: \"\uD83D\") }"), expected = "Syntax Error: Invalid character within String: U+D83D.")
		assertEquals(actual = parseError("{ f(x: \"\uDE00\") }"), expected = "Syntax Error: Invalid character within String: U+DE00.")
	}

	@Test
	fun testBlockString_rejectsUnpairedSurrogate() {
		assertEquals(actual = parseError("{ f(x: \"\"\"\uD83D\"\"\") }"), expected = "Syntax Error: Invalid character within String: U+D83D.")
		assertEquals(actual = parseError("{ f(x: \"\"\"\uDE00\"\"\") }"), expected = "Syntax Error: Invalid character within String: U+DE00.")
	}

	@Test
	fun testStringValue_rejectsRawLineTerminator() {
		assertEquals(actual = parseError("{ f(x: \"a\nb\") }"), expected = "Syntax Error: Unterminated string.")
	}

	// The specification's own worked counter-example: six quotes are one empty `BlockString`, not two empty `String`s,
	// and four quotes leave the block string unterminated.
	// https://spec.graphql.org/draft/#sec-String-Value
	@Test
	fun testEmptyStringFollowedByQuoteIsOneEmptyBlockString() {
		val value = GDocument.parse("{ f(x: \"\"\"\"\"\") }")
			.valueWithoutErrorsOrThrow()
			.definitions.single()
			.let { it as GOperationDefinition }
			.selectionSet.selections.single()
			.let { it as GFieldSelection }
			.arguments.single()
			.value
			.let { it as GStringValue }

		assertEquals(actual = value.value, expected = "")
		assertTrue(value.isBlock, "Six quotes must lex as a single empty BlockString.")

		assertEquals(actual = parseError("{ f(x: \"\"\"\") }"), expected = "Syntax Error: Unterminated string.")
	}

	// -- Gate AD: EscapedCharacter and the escaped-character table --
	//
	// https://spec.graphql.org/draft/#sec-String-Value.Escape-Sequences
	// https://spec.graphql.org/draft/#sec-String-Value.Static-Semantics

	@Test
	fun testEscapedCharacterTable_mapsAllEightRows() {
		assertEquals(
			actual = parseStringArgument("\"\\\" \\\\ \\/ \\b \\f \\n \\r \\t\"").map { it.code },
			expected = listOf(0x22, 0x20, 0x5C, 0x20, 0x2F, 0x20, 0x08, 0x20, 0x0C, 0x20, 0x0A, 0x20, 0x0D, 0x20, 0x09),
		)
	}

	@Test
	fun testStringValue_emptyStringYieldsEmptySequence() {
		val value = GDocument.parse("{ f(x: \"\") }")
			.valueWithoutErrorsOrThrow()
			.definitions.single()
			.let { it as GOperationDefinition }
			.selectionSet.selections.single()
			.let { it as GFieldSelection }
			.arguments.single()
			.value
			.let { it as GStringValue }

		assertEquals(actual = value.value, expected = "")
		assertFalse(value.isBlock, "A two-quote literal must not be a BlockString.")
	}

	// The `Otherwise` branch of the `SurrogatePair` clause: two adjacent fixed-width escapes that are not a leading
	// and a trailing surrogate denote two separate characters.
	// https://spec.graphql.org/draft/#sec-String-Value.Static-Semantics
	@Test
	fun testUnicodeEscape_twoNonSurrogateFixedEscapesYieldTwoCharacters() {
		assertEquals(actual = parseStringArgument("\"\\u0041\\u0042\""), expected = "AB")
	}

	@Test
	fun testEscapeSequence_isNotSignificantInsideAComment() {
		val document = GDocument.parse("# \\u0041\n{ f }").valueWithoutErrorsOrThrow()
		val operation = document.definitions.single() as GOperationDefinition

		assertEquals(actual = (operation.selectionSet.selections.single() as GFieldSelection).name, expected = "f")
	}

	@Test
	fun testEscapeSequence_mayNotAppearOutsideAString() {
		assertTrue(GDocument.parse("{ f(x: \\u0041) }").errors.isNotEmpty(), "An escape sequence outside a String is not a Token.")
	}

	// -- Gate: sec-Float-Value — leading zero, trailing Digit/./NameStart, and the worked-example values --
	// https://spec.graphql.org/draft/#sec-Float-Value

	@Test
	fun testFloatValue_rejectsInvalidLexicalForms() {
		// `01.5`/`01e5` — like IntValue, a FloatValue must not have a leading 0.
		assertTrue(GDocument.parse("{ f(x: 01.5) }").errors.isNotEmpty(), "'01.5' has a leading zero and must not parse.")
		assertTrue(GDocument.parse("{ f(x: 01e5) }").errors.isNotEmpty(), "'01e5' has a leading zero and must not parse.")

		// `1.5abc`/`1e10abc` — a FloatValue must not be followed by a NameStart.
		assertTrue(GDocument.parse("{ f(x: 1.5abc) }").errors.isNotEmpty(), "'1.5abc' is followed by a NameStart and must not parse.")
		assertTrue(GDocument.parse("{ f(x: 1e10abc) }").errors.isNotEmpty(), "'1e10abc' is followed by a NameStart and must not parse.")

		// `0x1.2p3` — the spec's own worked counter-example: no valid lexical representation.
		assertTrue(GDocument.parse("{ f(x: 0x1.2p3) }").errors.isNotEmpty(), "'0x1.2p3' has no valid lexical representation.")

		// `1.23.4` — a FloatValue must not be followed by a `.`; the source cannot split into `1.2` and `3.4`.
		assertTrue(GDocument.parse("{ f(x: 1.23.4) }").errors.isNotEmpty(), "'1.23.4' must not split into two FloatValue tokens.")
	}

	@Test
	fun testFloatValue_acceptsDecimalPointOrExponentOrBoth() {
		assertEquals(actual = parseFloatArgument("1.0"), expected = 1.0)
		assertEquals(actual = parseFloatArgument("1e50"), expected = 1e50)
		assertEquals(actual = parseFloatArgument("6.0221413e23"), expected = 6.0221413e23)
		assertEquals(actual = parseFloatArgument("1.2e-5"), expected = 1.2e-5)
		assertEquals(actual = parseFloatArgument("1.2e+5"), expected = 1.2e+5)
	}

	// -- Gate: sec-Int-Value — leading zero and trailing `.`/NameStart --
	// https://spec.graphql.org/draft/#sec-Int-Value

	@Test
	fun testIntValue_rejectsInvalidLexicalForms() {
		// `00`/`0123` — an IntValue must not have a leading 0.
		assertTrue(GDocument.parse("{ f(x: 00) }").errors.isNotEmpty(), "'00' has a leading zero and must not parse.")
		assertTrue(GDocument.parse("{ f(x: 0123) }").errors.isNotEmpty(), "'0123' has a leading zero and must not parse.")

		// `0x123`/`123L` — the spec's own worked counter-examples: neither has a valid lexical representation.
		assertTrue(GDocument.parse("{ f(x: 0x123) }").errors.isNotEmpty(), "'0x123' has no valid lexical representation.")
		assertTrue(GDocument.parse("{ f(x: 123L) }").errors.isNotEmpty(), "'123L' has no valid lexical representation.")
	}

	@Test
	fun testIntValue_acceptsNegativeAndZero() {
		assertEquals(actual = parseIntArgument("-123"), expected = -123L)
		assertEquals(actual = parseIntArgument("0"), expected = 0L)
	}

	// -- Helpers --

	private fun parseError(content: String): String = GDocument.parse(content).errors.single().message

	private fun parseErrorOrNull(content: String): String? = GDocument.parse(content).errors.firstOrNull()?.message

	private fun parseErrorWithTokenLimit(content: String, maxTokens: Int): String? = GDocument.parse(content, maxTokens = maxTokens).errors.firstOrNull()?.message

	private fun parseStringArgument(literal: String): String = GDocument.parse("{ f(x: $literal) }")
		.valueWithoutErrorsOrThrow()
		.definitions.single()
		.let { it as GOperationDefinition }
		.selectionSet.selections.single()
		.let { it as GFieldSelection }
		.arguments.single()
		.value
		.let { it as GStringValue }
		.value

	private fun parseFloatArgument(literal: String): Double = GDocument.parse("{ f(x: $literal) }")
		.valueWithoutErrorsOrThrow()
		.definitions.single()
		.let { it as GOperationDefinition }
		.selectionSet.selections.single()
		.let { it as GFieldSelection }
		.arguments.single()
		.value
		.let { it as GFloatValue }
		.value

	private fun parseIntArgument(literal: String): Long = GDocument.parse("{ f(x: $literal) }")
		.valueWithoutErrorsOrThrow()
		.definitions.single()
		.let { it as GOperationDefinition }
		.selectionSet.selections.single()
		.let { it as GFieldSelection }
		.arguments.single()
		.value
		.let { it as GIntValue }
		.value
		.toLong()
}
