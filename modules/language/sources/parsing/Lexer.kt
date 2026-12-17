package io.fluidsonic.graphql

internal class Lexer(val source: GDocumentSource.Parsable, private val maxTokens: Int? = null) {

	private val content = source.content
	private var tokenCount = 0

	var currentToken = Token(
		kind = Token.Kind.START_OF_INPUT,
		startPosition = 0,
		endPosition = 0,
		lineNumber = 1,
		linePosition = 0,
		previousToken = null,
	)
		private set

	var previousToken = currentToken
		private set

	private var lookaheadLineNumber = currentToken.lineNumber
	private var lookaheadLinePosition = currentToken.linePosition
	private var lookaheadPosition = currentToken.endPosition
	private var lookaheadToken = currentToken

	fun advance(): Token {
		previousToken = currentToken
		currentToken = lookahead()

		return currentToken
	}

	fun lookahead(): Token {
		var token = currentToken
		if (token.kind !== Token.Kind.END_OF_INPUT) {
			do {
				token = token.nextToken ?: run {
					lookaheadLineNumber = token.endLineNumber
					lookaheadLinePosition = token.endLinePosition
					lookaheadPosition = token.endPosition
					lookaheadToken = token

					readCountedToken().also { nextToken ->
						token.nextToken = nextToken
					}
				}
			}
			// `Comment` is the one `Ignored` alternative that produces a token, so this loop is where it gets ignored.
			// The other four are consumed character-wise by `skipIgnoredCharacters`.
			// https://spec.graphql.org/draft/#sec-Language.Source-Text.Ignored-Tokens
			while (token.kind === Token.Kind.COMMENT)
		}

		return token
	}

	/**
	 * Reads the `BlockString` token starting at the lookahead position, applying `BlockStringValue()` to its raw
	 * content before handing it on.
	 *
	 * The line terminators a block string spans are counted into locals and applied to the lexer state only once the
	 * token has been built, so the token keeps the line and column of its opening `"""` while the *next* token still
	 * lands on the right line — the same order graphql-js's lexer uses.
	 */
	// https://spec.graphql.org/draft/#sec-String-Value.Block-Strings
	// https://spec.graphql.org/draft/#BlockString
	// https://spec.graphql.org/draft/#BlockStringValue()
	private fun readBlockString(): Token {
		var position = lookaheadPosition + 3
		var chunkStart = position
		val rawValue = StringBuilder()

		val startLineNumber = lookaheadLineNumber
		val startLinePosition = lookaheadLinePosition

		var char = readChar(position)
		while (char != SourceCharacter.endOfInput) {
			// The closing `"""` terminates the token rather than being admitted as a `BlockStringCharacter`.
			// https://spec.graphql.org/draft/#BlockStringCharacter
			if (char eq '"' && readChar(position + 1) eq '"' && readChar(position + 2) eq '"') {
				rawValue.appendRange(content, startIndex = chunkStart, endIndex = position)

				return makeToken(
					kind = Token.Kind.BLOCK_STRING,
					endPosition = position + 3,
					value = normalizeBlockString(rawValue.toString()),
					lineNumber = startLineNumber,
					linePosition = startLinePosition,
					endLineNumber = lookaheadLineNumber,
					endLinePosition = lookaheadLinePosition,
				)
			}

			if (char eq '\n' || char eq '\r') {
				++position

				if (char eq '\r' && readChar(position) eq '\n') {
					++position
				}

				++lookaheadLineNumber
				lookaheadLinePosition = position
			} else if (
				// `BlockStringCharacter :: \""" ` is the production's sole escape and denotes a literal `"""` without
				// ending the token.
				// https://spec.graphql.org/draft/#BlockStringCharacter
				char eq '\\' &&
				readChar(position + 1) eq '"' &&
				readChar(position + 2) eq '"' &&
				readChar(position + 3) eq '"'
			) {
				rawValue.appendRange(content, startIndex = chunkStart, endIndex = position).append("\"\"\"")

				position += 4
				chunkStart = position
			} else {
				position += stringCharacterLength(char = char, position = position)
			}

			char = readChar(position)
		}

		syntaxError(description = "Unterminated string.", position = position)
	}

	private fun readChar(position: Int) = if (position >= content.length) {
		SourceCharacter.endOfInput
	} else {
		SourceCharacter(content[position])
	}

	/**
	 * Reads the `Comment` token whose `#` sits at the lookahead position.
	 *
	 * `CommentChar :: SourceCharacter but not LineTerminator`, so the scan stops only at a line terminator or the end
	 * of the source and admits every other *Unicode scalar value* — including a C0 control.
	 */
	// https://spec.graphql.org/draft/#sec-Comments
	// https://spec.graphql.org/draft/#Comment
	// https://spec.graphql.org/draft/#CommentChar
	// https://spec.graphql.org/draft/#LineTerminator
	private fun readComment(): Token {
		var position = lookaheadPosition + 1

		var character = readChar(position)
		while (character != SourceCharacter.endOfInput && !character.isLineBreak()) {
			position += sourceCharacterLength(
				char = character,
				position = position,
				describeInvalid = { "Invalid character: ${it.toUnicodeNotation()}." },
			)

			character = readChar(position)
		}

		return makeToken(
			kind = Token.Kind.COMMENT,
			endPosition = position,
			value = content.substring(startIndex = lookaheadPosition + 1, endIndex = position),
		)
	}

	/**
	 * Returns the number of UTF-16 code units the `SourceCharacter` at [position] occupies — two for a well-formed
	 * surrogate pair, one otherwise.
	 *
	 * Fails with a syntax error described by [describeInvalid] if [char] is an unpaired surrogate and therefore not a
	 * *Unicode scalar value*.
	 */
	// https://spec.graphql.org/draft/#sec-Language.Source-Text
	private inline fun sourceCharacterLength(char: SourceCharacter, position: Int, describeInvalid: (SourceCharacter) -> String): Int = when {
		char.isSourceCharacter() -> 1
		char.isLeadingSurrogate() && readChar(position + 1).isTrailingSurrogate() -> 2
		else -> syntaxError(description = describeInvalid(char), position = position)
	}

	/** [sourceCharacterLength] with the wording graphql-js uses for a `String` or `BlockString` token's content. */
	// https://spec.graphql.org/draft/#sec-String-Value
	private fun stringCharacterLength(char: SourceCharacter, position: Int): Int = sourceCharacterLength(
		char = char,
		position = position,
		describeInvalid = { "Invalid character within String: ${it.toUnicodeNotation()}." },
	)

	// https://spec.graphql.org/draft/#Digit
	private fun readDigits(position: Int): Int {
		@Suppress("NAME_SHADOWING")
		var position = position

		var character = readChar(position)
		if (character in '0'..'9') {
			do {
				character = readChar(++position)
			} while (character in '0'..'9')

			return position
		}

		unexpectedCharacterError(character = character, position = position)
	}

	/**
	 * Reads the `Name` token starting at the lookahead position, taking `NameContinue` characters greedily so that
	 * `Name`'s `[lookahead != NameContinue]` restriction holds by construction.
	 */
	// https://spec.graphql.org/draft/#sec-Names
	// https://spec.graphql.org/draft/#NameContinue
	private fun readName(): Token {
		var position = lookaheadPosition + 1

		var character = readChar(position)
		while (character.isValidForName()) {
			character = readChar(++position)
		}

		return makeToken(
			kind = Token.Kind.NAME,
			endPosition = position,
			value = content.substring(startIndex = lookaheadPosition, endIndex = position),
		)
	}

	// https://spec.graphql.org/draft/#sec-Int-Value
	// https://spec.graphql.org/draft/#sec-Float-Value
	private fun readNumber(): Token {
		var position = lookaheadPosition
		var character = readChar(position)
		var isFloat = false

		// `IntegerPart :: NegativeSign? 0 | NegativeSign? NonZeroDigit Digit*` — the optional leading minus.
		// https://spec.graphql.org/draft/#NegativeSign
		if (character eq '-') {
			character = readChar(++position)
		}

		// `IntegerPart`'s `0` alternative: a leading zero must not be followed by another digit, so `01` and `00` are
		// both syntax errors rather than an `Int` token followed by a stray digit.
		// https://spec.graphql.org/draft/#NonZeroDigit
		if (character eq '0') {
			character = readChar(++position)

			if (character in '0'..'9') {
				unexpectedCharacterError(character = character, position = position)
			}
		} else {
			position = readDigits(position = position)
			character = readChar(position)
		}

		// https://spec.graphql.org/draft/#FractionalPart
		if (character eq '.') {
			isFloat = true
			++position

			position = readDigits(position = position)
			character = readChar(position)
		}

		// `ExponentPart :: ExponentIndicator Sign? Digit+` — `readDigits` below is what enforces the `Digit+`, failing
		// if the indicator (and optional sign) is not followed by at least one digit.
		// https://spec.graphql.org/draft/#Sign
		if (character eq 'E' || character eq 'e') {
			isFloat = true

			character = readChar(++position)
			if (character eq '+' || character eq '-') {
				++position
			}

			position = readDigits(position = position)
			character = readChar(position)
		}

		// The `IntValue`/`FloatValue` lookahead restrictions `[lookahead != {Digit, ., NameStart}]`. `Digit` is already
		// ruled out by the greedy scans above, so refusing `.` and a `NameStart` here completes them: `1abc` is one
		// malformed number rather than `1` followed by `abc`.
		// https://spec.graphql.org/draft/#sec-Language.Lexical-Analysis-Syntactic-Parse
		if (character eq '.' || character.isValidForNameStart()) {
			unexpectedCharacterError(character = character, position = position)
		}

		return makeToken(
			kind = if (isFloat) Token.Kind.FLOAT else Token.Kind.INT,
			endPosition = position,
			value = content.substring(startIndex = lookaheadPosition, endIndex = position),
		)
	}

	/**
	 * Reads the `String` token whose opening `"` sits at the lookahead position.
	 *
	 * `StringCharacter` admits every *Unicode scalar value* except `"`, `\` and a `LineTerminator`, so a raw C0
	 * control is part of the string's value while a raw line break ends the token unterminated.
	 */
	// https://spec.graphql.org/draft/#sec-String-Value
	// https://spec.graphql.org/draft/#StringCharacter
	private fun readString(): Token {
		var position = lookaheadPosition + 1
		var chunkStart = position
		val value = StringBuilder()

		var char = readChar(position)
		while (char != SourceCharacter.endOfInput && !char.isLineBreak()) {
			if (char eq '"') {
				value.appendRange(content, startIndex = chunkStart, endIndex = position)

				return makeToken(
					kind = Token.Kind.STRING,
					endPosition = position + 1,
					value = value.toString(),
				)
			}

			if (char eq '\\') {
				value.appendRange(content, startIndex = chunkStart, endIndex = position)

				position = readEscapeSequence(position = position, value = value)
				chunkStart = position
			} else {
				position += stringCharacterLength(char = char, position = position)
			}

			char = readChar(position)
		}

		syntaxError(description = "Unterminated string.", position = position)
	}

	/**
	 * Reads the *EscapedCharacter* or *EscapedUnicode* sequence whose backslash sits at [position], appends the
	 * character it denotes to [value] and returns the position just past the sequence.
	 *
	 * Fails with a syntax error if the sequence is unknown or truncated by the end of input.
	 *
	 * https://spec.graphql.org/draft/#sec-String-Value.Static-Semantics
	 * https://spec.graphql.org/draft/#StringCharacter
	 */
	private fun readEscapeSequence(position: Int, value: StringBuilder): Int {
		val escaped = readChar(position + 1)
		if (escaped == SourceCharacter.endOfInput) {
			invalidCharacterEscapeError(position = position, size = 1)
		}

		// https://spec.graphql.org/draft/#EscapedCharacter
		val unescaped = when (escaped.toChar()) {
			'"' -> '"'
			'\\' -> '\\'
			'/' -> '/'
			'b' -> '\b'
			'f' -> '\u000C'
			'n' -> '\n'
			'r' -> '\r'
			't' -> '\t'
			'u' -> return readEscapedUnicode(position = position, value = value)
			else -> invalidCharacterEscapeError(position = position, size = 2)
		}

		value.append(unescaped)

		return position + 2
	}

	/**
	 * Reads the *EscapedUnicode* sequence whose backslash sits at [position], dispatching between the braced
	 * variable-width form `\u{…}` and the fixed-width form `\uXXXX`.
	 */
	// https://spec.graphql.org/draft/#EscapedUnicode
	private fun readEscapedUnicode(position: Int, value: StringBuilder): Int = if (readChar(position + 2) eq '{') {
		readEscapedUnicodeVariableWidth(position = position, value = value)
	} else {
		readEscapedUnicodeFixedWidth(position = position, value = value)
	}

	/**
	 * Reads the braced *EscapedUnicode* form `\u{…}` whose backslash sits at [position].
	 *
	 * The braced form denotes a single *Unicode scalar value* directly, so — unlike the fixed-width form — it can
	 * never take part in a *SurrogatePair*: a braced escape denoting a lone surrogate is always a syntax error.
	 *
	 * https://spec.graphql.org/draft/#sec-String-Value.Escape-Sequences
	 */
	private fun readEscapedUnicodeVariableWidth(position: Int, value: StringBuilder): Int {
		var codePoint = 0
		var size = bracedEscapePrefixLength

		while (size < bracedEscapeMaximumLength) {
			val char = readChar(position + size++)
			if (char eq '}') {
				if (size >= bracedEscapeMinimumLength && isUnicodeScalarValue(codePoint)) {
					value.appendCodePoint(codePoint)

					return position + size
				}

				break
			}

			// A non-hex digit — including the end of input — yields -1 and therefore a negative accumulator, as does
			// an accumulator overflowing 32 bits.
			codePoint = (codePoint shl 4) or char.parseHexDigit()
			if (codePoint < 0) {
				break
			}
		}

		invalidUnicodeEscapeError(position = position, size = size)
	}

	/**
	 * Reads the fixed-width *EscapedUnicode* form `\uXXXX` whose backslash sits at [position], including the
	 * *SurrogatePair* production that joins a leading and a trailing surrogate escape into one code point.
	 *
	 * Both halves of a pair must use the fixed-width form; a braced escape is never accepted as either half.
	 *
	 * https://spec.graphql.org/draft/#sec-String-Value.Static-Semantics
	 */
	private fun readEscapedUnicodeFixedWidth(position: Int, value: StringBuilder): Int {
		val code = read16BitHexCode(position + 2)

		if (isUnicodeScalarValue(code)) {
			value.append(code.toChar())

			return position + fixedWidthEscapeLength
		}

		val secondEscapePosition = position + fixedWidthEscapeLength
		if (isLeadingSurrogate(code) && readChar(secondEscapePosition) eq '\\' && readChar(secondEscapePosition + 1) eq 'u') {
			val trailingCode = read16BitHexCode(secondEscapePosition + 2)
			if (isTrailingSurrogate(trailingCode)) {
				value.append(code.toChar()).append(trailingCode.toChar())

				return position + surrogatePairEscapeLength
			}
		}

		invalidUnicodeEscapeError(position = position, size = fixedWidthEscapeLength)
	}

	/** Reads exactly four hex digits starting at [position], or returns `-1` if any of them is not a hex digit. */
	private fun read16BitHexCode(position: Int): Int {
		var code = 0

		for (offset in 0 until fixedWidthHexDigitCount) {
			val digit = readChar(position + offset).parseHexDigit()
			if (digit < 0) {
				return -1
			}

			code = (code shl hexDigitBits) or digit
		}

		return code
	}

	private fun invalidCharacterEscapeError(position: Int, size: Int): Nothing = syntaxError(
		description = "Invalid character escape sequence: \"${escapeSequenceText(position = position, size = size)}\".",
		position = position,
	)

	private fun invalidUnicodeEscapeError(position: Int, size: Int): Nothing = syntaxError(
		description = "Invalid Unicode escape sequence: \"${escapeSequenceText(position = position, size = size)}\".",
		position = position,
	)

	/** Returns the up to [size] source characters starting at [position], clamped to the end of the document. */
	private fun escapeSequenceText(position: Int, size: Int) = content.substring(startIndex = position, endIndex = (position + size).coerceAtMost(content.length))

	/**
	 * Builds a token of [kind] spanning [startPosition] until [endPosition].
	 *
	 * All four line-accounting parameters default to the lexer's current accounting, which is where every token but a
	 * multi-line `BlockString` both starts and ends. That one scan advances the accounting past its own line
	 * terminators, so it passes the position captured before the scan as [lineNumber]/[linePosition] and the advanced
	 * one as [endLineNumber]/[endLinePosition].
	 */
	private fun makeToken(
		kind: Token.Kind,
		startPosition: Int = this.lookaheadPosition,
		endPosition: Int,
		value: String? = null,
		lineNumber: Int = lookaheadLineNumber,
		linePosition: Int = lookaheadLinePosition,
		endLineNumber: Int = lineNumber,
		endLinePosition: Int = linePosition,
	) = Token(
		kind = kind,
		startPosition = startPosition,
		endPosition = endPosition,
		lineNumber = lineNumber,
		linePosition = linePosition,
		previousToken = lookaheadToken,
		value = value,
		endLineNumber = endLineNumber,
		endLinePosition = endLinePosition,
	)

	/**
	 * Reads the next token and charges it against [maxTokens].
	 *
	 * Ignored characters — whitespace, commas and comments — never reach the counter because they either produce no
	 * token at all or produce a [Token.Kind.COMMENT] that [lookahead] skips. The end of input is not counted either,
	 * so a document of exactly `maxTokens` tokens still parses.
	 */
	private fun readCountedToken(): Token {
		val token = readToken()

		if (maxTokens != null && token.kind !== Token.Kind.COMMENT && token.kind !== Token.Kind.END_OF_INPUT) {
			tokenCount += 1

			if (tokenCount > maxTokens) {
				syntaxError(
					description = "Document contains more than $maxTokens tokens. Parsing aborted.",
					position = token.startPosition,
				)
			}
		}

		return token
	}

	/**
	 * Reads the next `Token`, having first consumed the `Ignored` characters in front of it.
	 *
	 * The `when` below realises the `Token` production alternative by alternative. `COMMENT`, `START_OF_INPUT` and
	 * `END_OF_INPUT` are lexer bookkeeping outside that production, as in graphql-js.
	 */
	// https://spec.graphql.org/draft/#sec-Language.Source-Text.Lexical-Tokens
	private fun readToken(): Token {
		skipIgnoredCharacters()

		val character = readChar(lookaheadPosition)
		if (character == SourceCharacter.endOfInput) {
			return makeToken(kind = Token.Kind.END_OF_INPUT, endPosition = lookaheadPosition)
		}

		return when (character.toChar()) {
			// All fourteen `Punctuator` alternatives, from here through the `...` branch below. `&` and `|` are
			// punctuators in their own right even though only `ImplementsInterfaces` and `UnionMemberTypes` use them.
			// https://spec.graphql.org/draft/#sec-Punctuators
			// https://spec.graphql.org/draft/#Punctuator
			'!' -> makeToken(kind = Token.Kind.BANG, endPosition = lookaheadPosition + 1)
			'$' -> makeToken(kind = Token.Kind.DOLLAR, endPosition = lookaheadPosition + 1)
			'&' -> makeToken(kind = Token.Kind.AMP, endPosition = lookaheadPosition + 1)
			'(' -> makeToken(kind = Token.Kind.PAREN_L, endPosition = lookaheadPosition + 1)
			')' -> makeToken(kind = Token.Kind.PAREN_R, endPosition = lookaheadPosition + 1)
			':' -> makeToken(kind = Token.Kind.COLON, endPosition = lookaheadPosition + 1)
			'=' -> makeToken(kind = Token.Kind.EQUALS, endPosition = lookaheadPosition + 1)
			'@' -> makeToken(kind = Token.Kind.AT, endPosition = lookaheadPosition + 1)
			'[' -> makeToken(kind = Token.Kind.BRACKET_L, endPosition = lookaheadPosition + 1)
			']' -> makeToken(kind = Token.Kind.BRACKET_R, endPosition = lookaheadPosition + 1)
			'{' -> makeToken(kind = Token.Kind.BRACE_L, endPosition = lookaheadPosition + 1)
			'|' -> makeToken(kind = Token.Kind.PIPE, endPosition = lookaheadPosition + 1)
			'}' -> makeToken(kind = Token.Kind.BRACE_R, endPosition = lookaheadPosition + 1)
			'#' -> readComment()

			'_', in 'A'..'Z', in 'a'..'z' ->
				readName()

			'-', in '0'..'9' ->
				readNumber()

			'.' ->
				if (readChar(lookaheadPosition + 1) eq '.' && readChar(lookaheadPosition + 2) eq '.') {
					makeToken(kind = Token.Kind.SPREAD, endPosition = lookaheadPosition + 3)
				} else {
					unexpectedCharacterError(character = character, position = lookaheadPosition)
				}

			'"' ->
				if (readChar(lookaheadPosition + 1) eq '"' && readChar(lookaheadPosition + 2) eq '"') {
					readBlockString()
				} else {
					readString()
				}

			else ->
				unexpectedCharacterError(character = character, position = lookaheadPosition)
		}
	}

	/**
	 * Consumes the `Ignored` characters at the lookahead position: `UnicodeBOM`, `WhiteSpace`, `LineTerminator` and
	 * `Comma`.
	 *
	 * `Comment` — the fifth alternative — is the one that produces a token, and [lookahead] is what skips it.
	 */
	// https://spec.graphql.org/draft/#sec-Language.Source-Text.Ignored-Tokens
	// https://spec.graphql.org/draft/#Ignored
	private fun skipIgnoredCharacters() {
		var position = lookaheadPosition

		loop@ while (true) {
			when (val sourceCharacter = readChar(position)) {
				SourceCharacter.endOfInput ->
					break@loop

				else -> when (val char = sourceCharacter.toChar()) {
					// `\t` and ` ` are `WhiteSpace`; `,` is `Comma`; the BOM is `UnicodeBOM`. All four are Ignored
					// wherever they appear between tokens, so none of them can end up inside one.
					// https://spec.graphql.org/draft/#sec-White-Space
					// https://spec.graphql.org/draft/#Whitespace
					// https://spec.graphql.org/draft/#sec-Insignificant-Commas
					// https://spec.graphql.org/draft/#Comma
					// https://spec.graphql.org/draft/#sec-Language.Source-Text.Ignored-Tokens.Byte-Order-Mark
					'\t', ' ', ',', unicodeByteOrderMark ->
						++position

					// `LineTerminator :: New Line | Carriage Return [lookahead != New Line] | Carriage Return New
					// Line`. The `CR LF` pair is swallowed whole below, so it advances the line counter exactly once.
					// https://spec.graphql.org/draft/#sec-Line-Terminators
					// https://spec.graphql.org/draft/#LineTerminator
					'\r', '\n' -> {
						++position
						++lookaheadLineNumber

						if (char == '\r' && readChar(position) eq '\n') {
							++position
						}

						lookaheadLinePosition = position
					}

					else ->
						break@loop
				}
			}
		}

		lookaheadPosition = position
	}

	private fun syntaxError(description: String, position: Int): Nothing = GError.syntax(
		details = description,
		origin = DocumentPosition(
			column = position - lookaheadLinePosition + 1,
			line = lookaheadLineNumber,
			position = position,
			source = source,
		),
	).throwException()

	private fun unexpectedCharacterError(character: SourceCharacter, position: Int): Nothing = // FIXME add expected
		syntaxError(
			description = when {
				character.isSourceCharacter() -> "Unexpected character $character."
				else -> "Character $character is not allowed in a GraphQL document."
			},
			position = position,
		)

	companion object {

		/** The `UnicodeBOM` production, U+FEFF. */
		// https://spec.graphql.org/draft/#sec-Language.Source-Text.Ignored-Tokens.Byte-Order-Mark
		// https://spec.graphql.org/draft/#UnicodeBOM
		private const val unicodeByteOrderMark = '\uFEFF'

		private const val maximumCodePoint = 0x10FFFF
		private const val maximumBasicPlaneCodePoint = 0xFFFF
		private const val supplementaryPlaneStart = 0x10000
		private const val leadingSurrogateStart = 0xD800
		private const val leadingSurrogateEnd = 0xDBFF
		private const val trailingSurrogateStart = 0xDC00
		private const val trailingSurrogateEnd = 0xDFFF
		private const val surrogateHalfBits = 10
		private const val surrogateHalfMask = 0x3FF
		private const val hexDigitBits = 4

		/** Number of hex digits in the fixed-width `\uXXXX` form. */
		private const val fixedWidthHexDigitCount = 4

		/** Length of `\uXXXX`. */
		private const val fixedWidthEscapeLength = 6

		/** Length of `\uXXXX\uXXXX`. */
		private const val surrogatePairEscapeLength = 12

		/** Length of the `\u{` prefix. */
		private const val bracedEscapePrefixLength = 3

		/** Length of the shortest well-formed braced escape, `\u{0}`. */
		private const val bracedEscapeMinimumLength = 5

		/** Length of the longest braced escape worth reading, `\u{00000000}`. */
		private const val bracedEscapeMaximumLength = 12

		// https://spec.graphql.org/draft/#HexDigit
		private fun SourceCharacter.parseHexDigit() = when {
			this in '0'..'9' -> value - '0'.code
			this in 'a'..'f' -> value - 'a'.code + 10
			this in 'A'..'F' -> value - 'A'.code + 10
			else -> -1
		}

		/** Whether [codePoint] is a *Unicode scalar value*, i.e. in range but not one half of a surrogate pair. */
		private fun isUnicodeScalarValue(codePoint: Int) = codePoint in 0 until leadingSurrogateStart || codePoint in (trailingSurrogateEnd + 1)..maximumCodePoint

		private fun isLeadingSurrogate(codePoint: Int) = codePoint in leadingSurrogateStart..leadingSurrogateEnd

		private fun isTrailingSurrogate(codePoint: Int) = codePoint in trailingSurrogateStart..trailingSurrogateEnd

		/** Appends [codePoint] to this builder, encoding it as a surrogate pair if it lies outside the basic plane. */
		private fun StringBuilder.appendCodePoint(codePoint: Int) {
			if (codePoint <= maximumBasicPlaneCodePoint) {
				append(codePoint.toChar())
			} else {
				val offset = codePoint - supplementaryPlaneStart

				append((leadingSurrogateStart + (offset shr surrogateHalfBits)).toChar())
				append((trailingSurrogateStart + (offset and surrogateHalfMask)).toChar())
			}
		}

		/**
		 * Computes the `commonIndent` of `BlockStringValue()`: the smallest leading run of spaces and tabs across
		 * every non-blank line *except the first*, or `0` when there is none.
		 *
		 * The first line is excluded because it starts right after the opening `"""` and so carries no indentation of
		 * its own — `"""abc\n    def"""` yields `"abc\ndef"`, not `"abc\n    def"`.
		 */
		// https://spec.graphql.org/draft/#sec-String-Value.Block-Strings
		private fun computeBlockStringIndentation(lines: List<String>): Int {
			var commonIndentation = -1

			for (index in 1 until lines.size) {
				val line = lines[index]

				val indentation = line.indexOfFirst { it != ' ' && it != '\t' }
				if (indentation < 0) {
					continue
				}

				if (commonIndentation < 0 || indentation < commonIndentation) {
					commonIndentation = indentation

					if (commonIndentation == 0) {
						break
					}
				}
			}

			return commonIndentation.coerceAtLeast(0)
		}

		/**
		 * Whether this line is blank for the purposes of `BlockStringValue()`'s leading/trailing blank-line stripping:
		 * empty, or composed solely of the grammar's `WhiteSpace` (Space U+0020, Horizontal Tab U+0009).
		 *
		 * This deliberately narrower than `String.isBlank()`, which also treats other Unicode whitespace — e.g. Form
		 * Feed U+000C and Vertical Tab U+000B — as blank even though neither is `WhiteSpace` per the grammar. A line
		 * containing only one of those must survive stripping as content, not be discarded as though it were blank.
		 */
		// https://spec.graphql.org/draft/#BlockString
		private fun String.isBlockStringBlankLine() = all { it == ' ' || it == '\t' }

		/**
		 * Applies `BlockStringValue()` to a `BlockString` token's raw content: strips the common indentation from
		 * every line but the first, then drops leading and trailing blank lines and joins with `\n`.
		 *
		 * A block string with no line terminator is returned verbatim — its single line is the excluded first line,
		 * so both its leading and its trailing spaces survive.
		 */
		// https://spec.graphql.org/draft/#sec-String-Value.Block-Strings
		// https://spec.graphql.org/draft/#sec-String-Value.Static-Semantics
		// https://spec.graphql.org/draft/#BlockStringValue()
		private fun normalizeBlockString(value: String): String {
			val lines = value.lineSequence().toMutableList()

			val commonIndent = computeBlockStringIndentation(lines)
			if (commonIndent != 0) {
				for (index in 1 until lines.size) {
					lines[index] = lines[index].substring(startIndex = commonIndent.coerceAtMost(lines[index].length))
				}
			}

			while (lines.isNotEmpty() && lines.last().isBlockStringBlankLine()) {
				lines.removeAt(lines.size - 1)
			}

			while (lines.isNotEmpty() && lines.first().isBlockStringBlankLine()) {
				lines.removeAt(0)
			}

			return lines.joinToString("\n")
		}
	}

	private class DocumentPosition(override val column: Int, override val line: Int, val position: Int, override val source: GDocumentSource.Parsable) :
		GDocumentPosition {

		override val startPosition
			get() = position
	}
}
