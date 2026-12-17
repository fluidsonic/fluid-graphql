package io.fluidsonic.graphql

/**
 * One lexed token, doubly linked into the token stream so the parser can look ahead and back.
 *
 * [lineNumber] and [linePosition] locate the token's own start — that is what diagnostics report. [endLineNumber]
 * and [endLinePosition] carry the line accounting the scan must resume with, which differs only for a multi-line
 * `BlockString`: it spans line terminators but still starts where its opening `"""` sits.
 */
internal class Token(
	val kind: Kind,
	val startPosition: Int,
	val endPosition: Int,
	val lineNumber: Int,
	val linePosition: Int,
	val previousToken: Token?,
	val value: String? = null,
	var nextToken: Token? = null,
	val endLineNumber: Int = lineNumber,
	val endLinePosition: Int = linePosition,
) {

	override fun toString() = if (value != null) {
		"$kind \"$value\""
	} else {
		kind.toString()
	}

	/**
	 * The `Token` production's alternatives, plus the three kinds that are lexer bookkeeping rather than tokens:
	 * `COMMENT` (an `Ignored` alternative), `START_OF_INPUT` and `END_OF_INPUT`.
	 */
	// https://spec.graphql.org/draft/#sec-Language.Source-Text.Lexical-Tokens
	// https://spec.graphql.org/draft/#Token
	enum class Kind(private val label: String) {

		AMP("\"&\""),
		AT("\"@\""),
		BANG("\"!\""),
		BLOCK_STRING("BlockString"),
		BRACE_L("\"{\""),
		BRACE_R("\"}\""),
		BRACKET_L("\"[\""),
		BRACKET_R("\"]\""),
		COLON("\":\""),
		COMMENT("Comment"),
		DOLLAR("\"$\""),
		END_OF_INPUT("<end of input>"),
		EQUALS("\"=\""),
		FLOAT("Float"),
		INT("Int"),
		NAME("Name"),
		PAREN_L("\"(\""),
		PAREN_R("\")\""),
		PIPE("\"|\""),
		START_OF_INPUT("<start of input>"),
		SPREAD("\"...\""),
		STRING("String"),
		;

		override fun toString() = label
	}
}
