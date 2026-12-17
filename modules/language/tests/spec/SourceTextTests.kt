package testing

import io.fluidsonic.graphql.GArgument
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GIntValue
import io.fluidsonic.graphql.GListValue
import io.fluidsonic.graphql.GObjectType
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GStringValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// GraphQL Spec — Source Text
// https://spec.graphql.org/draft/#sec-Language.Source-Text
// https://spec.graphql.org/draft/#SourceCharacter
class SourceTextTests {

	@Test
	fun testWhitespaceIgnored() {
		val doc = GDocument.parse("  { field }  ").valueWithoutErrorsOrThrow()
		assertEquals(1, doc.definitions.size)
	}

	@Test
	fun testTabIgnored() {
		val doc = GDocument.parse("\t{ field }").valueWithoutErrorsOrThrow()
		assertEquals(1, doc.definitions.size)
	}

	@Test
	fun testLineFeedTerminator() {
		val doc = GDocument.parse("{\nfield\n}").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(1, op.selectionSet.selections.size)
	}

	@Test
	fun testCarriageReturnTerminator() {
		val doc = GDocument.parse("{\rfield\r}").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(1, op.selectionSet.selections.size)
	}

	@Test
	fun testCRLFTerminator() {
		val doc = GDocument.parse("{\r\nfield\r\n}").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(1, op.selectionSet.selections.size)
	}

	@Test
	fun testCommentIgnored() {
		val doc = GDocument.parse("# comment\n{ field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val field = op.selectionSet.selections.single() as GFieldSelection
		assertEquals("field", field.name)
	}

	@Test
	fun testCommentToEndOfLine() {
		val doc = GDocument.parse("{ field # inline comment\n}").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(1, op.selectionSet.selections.size)
	}

	@Test
	fun testInsignificantComma() {
		val doc = GDocument.parse("{ a, b, c }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(3, op.selectionSet.selections.size)
	}

	@Test
	fun testInsignificantCommaInArguments() {
		val doc = GDocument.parse("{ f(a: 1, b: 2) }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val field = op.selectionSet.selections.single() as GFieldSelection
		assertEquals(2, field.arguments.size)
	}

	@Test
	fun testTrailingComma() {
		val doc = GDocument.parse("{ a, b, }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(2, op.selectionSet.selections.size)
	}

	@Test
	fun testMaximalMunchToken() {
		val doc = GDocument.parse("{ a1 }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val selections = op.selectionSet.selections
		assertEquals(1, selections.size)
		val field = selections.single() as GFieldSelection
		assertEquals("a1", field.name)
	}

	// -- SourceCharacter: any Unicode scalar value --
	//
	// `SourceCharacter :: U+0000–U+D7FF | U+E000–U+10FFFF` admits every C0 control and every non-ASCII character;
	// the only code points it excludes are the unpaired surrogates. A `String`, `BlockString` or `Comment` token may
	// therefore carry a raw control character, and only the *between-tokens* position refuses one, because no `Token`
	// production may start there. Verdicts and messages below match graphql@17.0.2.
	// https://spec.graphql.org/draft/#sec-Language.Source-Text

	@Test
	fun testUnpairedSurrogateInStringIsRejected() {
		assertEquals(
			actual = GDocument.parse("{ f(a: \"\uD800\") }").errors.single().message,
			expected = "Syntax Error: Invalid character within String: U+D800.",
		)
		assertEquals(
			actual = GDocument.parse("{ f(a: \"\uDC00\") }").errors.single().message,
			expected = "Syntax Error: Invalid character within String: U+DC00.",
		)
	}

	@Test
	fun testUnpairedSurrogateInCommentIsRejected() {
		assertEquals(
			actual = GDocument.parse("# \uDC00\n{ field }").errors.single().message,
			expected = "Syntax Error: Invalid character: U+DC00.",
		)
	}

	@Test
	fun testSurrogatePairIsOneSourceCharacter() {
		assertEquals(actual = parseStringArgument("{ f(a: \"😀\") }"), expected = "😀")
	}

	@Test
	fun testC0ControlIsAValidSourceCharacterInsideAString() {
		assertEquals(actual = parseStringArgument("{ f(a: \"a\u0000b\") }"), expected = "a\u0000b")
		assertEquals(actual = parseStringArgument("{ f(a: \"a\u0007b\") }"), expected = "a\u0007b")
		assertEquals(actual = parseStringArgument("{ f(a: \"a\u000Bb\") }"), expected = "a\u000Bb")
		assertEquals(actual = parseStringArgument("{ f(a: \"a\u000Cb\") }"), expected = "a\u000Cb")
	}

	@Test
	fun testC0ControlIsRejectedWhereATokenMustStart() {
		assertTrue(GDocument.parse("{ \u0000 }").errors.isNotEmpty(), "U+0000 must not start a token")
		assertTrue(GDocument.parse("{ \u000B }").errors.isNotEmpty(), "U+000B must not start a token")
		assertTrue(GDocument.parse("{ \u000C }").errors.isNotEmpty(), "U+000C must not start a token")
	}

	@Test
	fun testNonAsciiInStringAndComment() {
		assertEquals(actual = parseStringArgument("# héllo\n{ f(a: \"héllo\") }"), expected = "héllo")
	}

	// -- Lexical analysis and syntactic parse --
	//
	// The two-stage pipeline: the lexer produces a token sequence with `Ignored` stripped, and every token is taken
	// greedily. The `IntValue`/`FloatValue` lookahead restrictions are the section's own worked counter-example —
	// `1abc` is not `1` followed by `abc` but a single malformed number.
	// https://spec.graphql.org/draft/#sec-Language.Lexical-Analysis-Syntactic-Parse

	@Test
	fun testIntValueLookaheadRestrictionForbidsFollowingNameStartOrDot() {
		assertTrue(GDocument.parse("{ f(a: 1abc) }").errors.isNotEmpty(), "`1abc` must not lex as Int + Name")
		assertTrue(GDocument.parse("{ f(a: 1_) }").errors.isNotEmpty(), "`1_` must not lex as Int + Name")
		assertTrue(GDocument.parse("{ f(a: 1.) }").errors.isNotEmpty(), "`1.` must not lex as Int + `.`")
		assertTrue(GDocument.parse("{ f(a: 1.0.2) }").errors.isNotEmpty(), "`1.0.2` must not lex as Float + `.` + Int")

		val argument = parseSingleArgument("{ f(a: 123) }")
		assertEquals(actual = (argument.value as GIntValue).value, expected = "123")
	}

	@Test
	fun testIgnoredSeparatesAdjacentTokens() {
		val list = parseSingleArgument("{ f(a: [1 2]) }").value as GListValue
		assertEquals(actual = list.elements.map { (it as GIntValue).value }, expected = listOf("1", "2"))
	}

	// -- White Space --
	//
	// `WhiteSpace :: Horizontal Tab | Space` and nothing else. The section's Note is the point: no other Unicode
	// whitespace — in particular no `Zs` character — is ignored, so one where a token must start is a syntax error.
	// https://spec.graphql.org/draft/#sec-White-Space

	@Test
	fun testUnicodeZsCharactersAreNotWhitespace() {
		for (character in listOf('\u00A0', '\u2000', '\u2007', '\u202F', '\u3000')) {
			assertTrue(
				GDocument.parse("{$character field }").errors.isNotEmpty(),
				"U+${character.code.toString(16).uppercase().padStart(length = 4, padChar = '0')} must not be ignored as white space",
			)
		}
	}

	@Test
	fun testWhitespaceSeparatesTokens() {
		val doc = GDocument.parse("{ ab cd }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(actual = op.selectionSet.selections.map { (it as GFieldSelection).name }, expected = listOf("ab", "cd"))
	}

	@Test
	fun testWhitespaceInsideStringAndCommentIsPreserved() {
		assertEquals(actual = parseStringArgument("# a\tb\n{ f(a: \"x y\tz\") }"), expected = "x y\tz")
	}

	// -- Line Terminators --
	//
	// `LineTerminator :: New Line | Carriage Return [lookahead != New Line] | Carriage Return New Line`. Only these
	// three forms advance the line counter, and `CR LF` advances it exactly once — a naive `CR`-then-`LF` reading
	// would double-count. The Note requires the count to feed diagnostics, so the assertions are on reported lines.
	// https://spec.graphql.org/draft/#sec-Line-Terminators

	@Test
	fun testErrorLineNumberCountsPrecedingLineTerminators() {
		for (source in listOf("{\n\n@ }", "{\r\r@ }", "{\r\n\r\n@ }")) {
			val origin = GDocument.parse(source).errors.single().origins.single()

			assertEquals(actual = origin.line, expected = 3, message = "line for ${source.replace("\r", "<CR>").replace("\n", "<LF>")}")
			assertEquals(actual = origin.column, expected = 1, message = "column for ${source.replace("\r", "<CR>").replace("\n", "<LF>")}")
		}
	}

	@Test
	fun testLineTerminatorSeparatesTokens() {
		val doc = GDocument.parse("{ab\ncd}").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(actual = op.selectionSet.selections.map { (it as GFieldSelection).name }, expected = listOf("ab", "cd"))
	}

	@Test
	fun testNextLineAndUnicodeLineSeparatorsAreNotLineTerminators() {
		assertTrue(GDocument.parse("{\u0085field }").errors.isNotEmpty(), "U+0085 is not a LineTerminator")
		assertTrue(GDocument.parse("{ \u2028field }").errors.isNotEmpty(), "U+2028 is not a LineTerminator")
		assertTrue(GDocument.parse("{ \u2029field }").errors.isNotEmpty(), "U+2029 is not a LineTerminator")
	}

	// A multi-line `BlockString` spans line terminators, but the token still *starts* where its opening `"""` sits.
	// graphql-js stamps the token before advancing its line counter; a lexer that advances first reports the closing
	// line and a negative column, which also degrades `GError.describe()` to a bare `<source>:<line>`.
	// https://spec.graphql.org/draft/#sec-Line-Terminators
	@Test
	fun testMultiLineBlockStringTokenReportsItsStartPosition() {
		for (source in listOf("{\n\"\"\"\nabc\ndef\n\"\"\"\n}", "{\r\n\"\"\"\r\nabc\r\ndef\r\n\"\"\"\r\n}")) {
			val origin = GDocument.parse(source).errors.single().origins.single()

			assertEquals(actual = origin.line, expected = 2, message = "line for ${source.replace("\r", "<CR>").replace("\n", "<LF>")}")
			assertEquals(actual = origin.column, expected = 1, message = "column for ${source.replace("\r", "<CR>").replace("\n", "<LF>")}")
		}
	}

	@Test
	fun testMultiLineBlockStringDescriptionKeepsItsStartPositionAndTheNextTokenItsOwn() {
		val doc = GDocument.parse("\"\"\"\nabc\ndef\n\"\"\"\ntype T {\n\tf: Int\n}").valueWithoutErrorsOrThrow()
		val type = doc.definitions.single() as GObjectType

		assertEquals(actual = type.origin?.line, expected = 1)
		assertEquals(actual = type.origin?.column, expected = 1)
		assertEquals(actual = type.descriptionNode?.origin?.line, expected = 1)
		assertEquals(actual = type.descriptionNode?.origin?.column, expected = 1)
		assertEquals(actual = type.nameNode.origin?.line, expected = 5)
		assertEquals(actual = type.nameNode.origin?.column, expected = 6)
	}

	@Test
	fun testBlockStringPositionedErrorRendersACaretExcerpt() {
		val described = GDocument.parse("{\n\"\"\"\nabc\ndef\n\"\"\"\n}").errors.single().origins.single().describe()

		assertTrue(described.contains(":2:1"), "Expected a file:line:column header, got:\n$described")
		assertTrue(described.contains("^"), "Expected a caret excerpt, got:\n$described")
	}

	// -- Comments --
	//
	// `Comment :: # CommentChar* [lookahead != CommentChar]` where `CommentChar :: SourceCharacter but not
	// LineTerminator`. A comment therefore admits every control character and every non-ASCII character, and ends
	// only at a `LineTerminator` or the end of the source.
	// https://spec.graphql.org/draft/#sec-Comments

	@Test
	fun testCommentMayContainAnySourceCharacterExceptLineTerminator() {
		val doc = GDocument.parse("# a\u0001b\u0002c\u0003d\té😀\n{ field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(actual = (op.selectionSet.selections.single() as GFieldSelection).name, expected = "field")
	}

	@Test
	fun testCommentEndsAtEndOfSource() {
		val doc = GDocument.parse("{ field } # trailing").valueWithoutErrorsOrThrow()
		assertEquals(1, doc.definitions.size)
	}

	@Test
	fun testCommentEndsAtCarriageReturn() {
		val doc = GDocument.parse("# c\r{ field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(actual = (op.selectionSet.selections.single() as GFieldSelection).name, expected = "field")
	}

	// -- Insignificant Commas --
	//
	// "a comma's presence or absence does not have any significance on the interpreted syntax" — so a comma is a
	// token *separator*, and three spellings of one document must parse to the same AST.
	// https://spec.graphql.org/draft/#sec-Insignificant-Commas

	@Test
	fun testCommaPresenceDoesNotAlterInterpretedSyntax() {
		val withLeadingAndRepeated = GDocument.parse("{,a,,b,}").valueWithoutErrorsOrThrow()
		val withSeparators = GDocument.parse("{ a, b }").valueWithoutErrorsOrThrow()
		val withoutCommas = GDocument.parse("{ a b }").valueWithoutErrorsOrThrow()

		assertTrue(withLeadingAndRepeated.equalsNode(withSeparators), "`{,a,,b,}` must parse to the same AST as `{ a, b }`")
		assertTrue(withSeparators.equalsNode(withoutCommas), "`{ a, b }` must parse to the same AST as `{ a b }`")
	}

	@Test
	fun testCommaSeparatesAdjacentTokens() {
		val doc = GDocument.parse("{ab,cd}").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(actual = op.selectionSet.selections.map { (it as GFieldSelection).name }, expected = listOf("ab", "cd"))
	}

	// -- Lexical Tokens --
	//
	// Every `Token` class is indivisible: no `Ignored` may appear inside one, so splitting a token in two is a
	// syntax error rather than two tokens. Verdicts confirmed against graphql@17.0.2; the messages diverge in
	// wording and are deliberately not asserted.
	// https://spec.graphql.org/draft/#sec-Language.Source-Text.Lexical-Tokens

	@Test
	fun testEveryTokenClassIsIndivisible() {
		assertTrue(
			GDocument.parse("query Q(\$v: [Int!]! = 1.5) @d { f(a: 1, b: \"s\") }").errors.isEmpty(),
			"One token of each class must parse",
		)

		assertEquals(actual = GDocument.parse("{ f(x: 1 .0) }").errors.size, expected = 1)
		assertEquals(actual = GDocument.parse("{ f(x: 1. 0) }").errors.size, expected = 1)
		assertEquals(actual = GDocument.parse("{ . . . F }").errors.size, expected = 1)
	}

	// -- Ignored Tokens --
	//
	// `Ignored :: UnicodeBOM | WhiteSpace | LineTerminator | Comment | Comma`. Ignored tokens may appear before or
	// after any lexical token but never inside one, and are *not* ignored inside a `String` token's value.
	// https://spec.graphql.org/draft/#sec-Language.Source-Text.Ignored-Tokens

	@Test
	fun testIgnoredMayAppearBeforeAndAfterEveryToken() {
		val doc = GDocument.parse(",\uFEFF#c\n{,\uFEFFf,},").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(actual = (op.selectionSet.selections.single() as GFieldSelection).name, expected = "f")
	}

	@Test
	fun testNoIgnoredMayAppearWithinAToken() {
		assertTrue(GDocument.parse("{ f(x: 1 .0) }").errors.isNotEmpty())
		assertTrue(GDocument.parse("{ f(x: 1. 0) }").errors.isNotEmpty())
		assertTrue(GDocument.parse("{ . . . F }").errors.isNotEmpty())
	}

	@Test
	fun testIgnoredCharactersAreSignificantInsideAStringValue() {
		assertEquals(actual = parseStringArgument("{ f(x: \"a b\") }"), expected = "a b")
	}

	// A Byte Order Mark is an Ignored token, not merely a tolerated prefix: it "may appear before or after any lexical
	// token and is Ignored", so a document carrying one must parse exactly as the same document without it.
	// https://spec.graphql.org/draft/#sec-Language.Source-Text.Ignored-Tokens.Byte-Order-Mark
	@Test
	fun testUnicodeBOM() {
		val result = GDocument.parse("\uFEFF{ field }")
		val doc = result.valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val field = op.selectionSet.selections.single() as GFieldSelection
		assertEquals("field", field.name)
	}

	@Test
	fun testUnicodeBOMBetweenTokens() {
		val doc = GDocument.parse("{\uFEFF a\uFEFFb }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(listOf("a", "b"), op.selectionSet.selections.map { (it as GFieldSelection).name })
	}

	// The "or after" half of the sentence: a BOM trailing the last lexical token is still Ignored.
	// https://spec.graphql.org/draft/#sec-Language.Source-Text.Ignored-Tokens.Byte-Order-Mark
	@Test
	fun testUnicodeBOMAfterLastToken() {
		val doc = GDocument.parse("{ f }\uFEFF").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(actual = (op.selectionSet.selections.single() as GFieldSelection).name, expected = "f")
	}

	// -- Names --
	//
	// `Name :: NameStart NameContinue* [lookahead != NameContinue]`, `NameStart :: Letter | _`,
	// `NameContinue :: Letter | Digit | _`. Only ASCII letters qualify as a `Letter`, so a non-ASCII letter cannot
	// start a name; names are case-sensitive and `_` is significant.
	// https://spec.graphql.org/draft/#sec-Names

	@Test
	fun testNamesAreCaseSensitive() {
		val doc = GDocument.parse("{ name Name NAME }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(actual = op.selectionSet.selections.map { (it as GFieldSelection).name }, expected = listOf("name", "Name", "NAME"))
	}

	@Test
	fun testUnderscoresAreSignificantInNames() {
		val doc = GDocument.parse("{ other_name othername }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(actual = op.selectionSet.selections.map { (it as GFieldSelection).name }, expected = listOf("other_name", "othername"))
	}

	@Test
	fun testNameStartAcceptsUnderscoreAndLetterOnly() {
		assertTrue(GDocument.parse("{ _a }").errors.isEmpty(), "`_` must be a valid NameStart")
		assertTrue(GDocument.parse("{ é }").errors.isNotEmpty(), "a non-ASCII letter must not be a valid NameStart")
		assertTrue(GDocument.parse("{ 1abc }").errors.isNotEmpty(), "a digit must not be a valid NameStart")
	}

	private fun parseSingleArgument(source: String): GArgument = GDocument.parse(source)
		.valueWithoutErrorsOrThrow()
		.definitions.single()
		.let { it as GOperationDefinition }
		.selectionSet.selections.single()
		.let { it as GFieldSelection }
		.arguments.single()

	private fun parseStringArgument(source: String): String = (parseSingleArgument(source).value as GStringValue).value
}
