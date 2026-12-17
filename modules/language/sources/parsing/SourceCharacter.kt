package io.fluidsonic.graphql

import kotlin.jvm.JvmInline

@JvmInline
@Suppress("NON_PUBLIC_PRIMARY_CONSTRUCTOR_OF_INLINE_CLASS")
internal value class SourceCharacter private constructor(val value: Int) {

	constructor(value: Char) :
		this(value.code)

	infix fun eq(other: Char) = value == other.code

	fun isLineBreak() = this eq '\n' || this eq '\r'

	/**
	 * Whether this is a `SourceCharacter`, i.e. a *Unicode scalar value*. Every code point qualifies — including
	 * every C0 control — except an unpaired surrogate and the end of input.
	 *
	 * Because a [SourceCharacter] holds a single UTF-16 code unit, this cannot see a well-formed surrogate pair:
	 * it reports `false` for either half. Callers reading a token's content must therefore pair a leading
	 * surrogate with the following code unit themselves before rejecting it.
	 */
	// https://spec.graphql.org/draft/#sec-Language.Source-Text
	// https://spec.graphql.org/draft/#SourceCharacter
	fun isSourceCharacter() = value in 0 until leadingSurrogateStart || value in (trailingSurrogateEnd + 1)..maximumCodePoint

	fun isLeadingSurrogate() = value in leadingSurrogateStart..leadingSurrogateEnd

	fun isTrailingSurrogate() = value in trailingSurrogateStart..trailingSurrogateEnd

	// https://spec.graphql.org/draft/#sec-Names
	// https://spec.graphql.org/draft/#NameContinue
	fun isValidForName() = isValidForNameStart() || this in '0'..'9'

	// https://spec.graphql.org/draft/#sec-Names
	// https://spec.graphql.org/draft/#NameStart
	// https://spec.graphql.org/draft/#Letter
	fun isValidForNameStart() = this eq '_' || this in 'A'..'Z' || this in 'a'..'z'

	fun toChar() = when (value) {
		endOfInputValue -> error("Cannot convert $this to Char.")
		else -> value.toChar()
	}

	/** Renders this character in the `U+XXXX` notation the specification and graphql-js use in diagnostics. */
	fun toUnicodeNotation() = "U+${value.toString(16).uppercase().padStart(length = 4, padChar = '0')}"

	override fun toString() = when (value) {
		endOfInputValue -> "<end of input>"
		else -> when (val char = value.toChar()) {
			'\'' -> "\"'\""

			in 0x21.toChar()..0x26.toChar(),
			in 0x28.toChar()..0x7E.toChar(),
			-> "'$char'"

			else -> "\\u${value.toString(16).padStart(length = 4, padChar = '0')}"
		}
	}

	companion object {

		private const val endOfInputValue = Int.MIN_VALUE
		private const val leadingSurrogateStart = 0xD800
		private const val leadingSurrogateEnd = 0xDBFF
		private const val maximumCodePoint = 0x10FFFF
		private const val trailingSurrogateEnd = 0xDFFF
		private const val trailingSurrogateStart = 0xDC00

		val endOfInput = SourceCharacter(endOfInputValue)
	}
}

internal operator fun CharRange.contains(sourceCharacter: SourceCharacter) = sourceCharacter.value >= first.code && sourceCharacter.value <= last.code
