package io.fluidsonic.graphql

/**
 * Tokenizes and parses schema coordinate source text into a [GSchemaCoordinate].
 *
 * A `SchemaCoordinate` is a self-contained grammar with its own lexical tokens (`SchemaCoordinateToken`), distinct
 * from the main GraphQL document grammar it is not part of: its only tokens are a `Name` or a
 * `SchemaCoordinatePunctuator` (one of `( ) . : @`), with no `Whitespace` or other `Ignored` grammar ever skipped
 * between them. That difference is exactly why this is a small standalone tokenizer/parser rather than a reuse or
 * parameterization of [Lexer]/[Parser].
 */
// https://spec.graphql.org/draft/#sec-Schema-Coordinates.Parsing-a-Schema-Coordinate
// https://spec.graphql.org/draft/#SchemaCoordinateToken
// https://spec.graphql.org/draft/#SchemaCoordinatePunctuator
internal fun parseSchemaCoordinate(text: String): GResult<GSchemaCoordinate> = GResult.catchErrors { SchemaCoordinateParser(text).parse() }

private class SchemaCoordinateParser(private val text: String) {

	private var position = 0

	fun parse(): GSchemaCoordinate {
		val coordinate = when (peek()) {
			'@' -> parseDirectiveCoordinate()
			else -> parseTypeMemberOrArgumentCoordinate()
		}

		if (position != text.length) {
			fail("unexpected character ${describe(peek())} after a complete schema coordinate")
		}

		return coordinate
	}

	// DirectiveCoordinate | DirectiveArgumentCoordinate
	// https://spec.graphql.org/draft/#DirectiveCoordinate
	// https://spec.graphql.org/draft/#DirectiveArgumentCoordinate
	private fun parseDirectiveCoordinate(): GSchemaCoordinate {
		position++ // '@'

		val directiveName = readName()
		if (peek() != '(') {
			return GSchemaCoordinate.DirectiveCoordinate(directiveName = directiveName)
		}

		position++ // '('
		val argumentName = readName()
		expect(':')
		expect(')')

		return GSchemaCoordinate.DirectiveArgumentCoordinate(directiveName = directiveName, argumentName = argumentName)
	}

	// TypeCoordinate | MemberCoordinate | ArgumentCoordinate
	// https://spec.graphql.org/draft/#TypeCoordinate
	private fun parseTypeMemberOrArgumentCoordinate(): GSchemaCoordinate {
		val typeName = readName()
		if (peek() != '.') {
			return GSchemaCoordinate.TypeCoordinate(typeName = typeName)
		}

		position++ // '.'

		return parseMemberOrArgumentCoordinate(typeName = typeName)
	}

	// MemberCoordinate | ArgumentCoordinate
	// https://spec.graphql.org/draft/#MemberCoordinate
	// https://spec.graphql.org/draft/#ArgumentCoordinate
	private fun parseMemberOrArgumentCoordinate(typeName: String): GSchemaCoordinate {
		val memberName = readName()
		if (peek() != '(') {
			return GSchemaCoordinate.MemberCoordinate(typeName = typeName, memberName = memberName)
		}

		position++ // '('
		val argumentName = readName()
		expect(':')
		expect(')')

		return GSchemaCoordinate.ArgumentCoordinate(typeName = typeName, fieldName = memberName, argumentName = argumentName)
	}

	private fun readName(): String {
		val start = position

		if (peek()?.isSchemaCoordinateNameStart() != true) {
			fail("expected a name, but found ${describe(peek())}")
		}

		position++
		while (peek()?.isSchemaCoordinateNameContinue() == true) {
			position++
		}

		return text.substring(start, position)
	}

	private fun expect(punctuator: Char) {
		if (peek() != punctuator) {
			fail("expected '$punctuator', but found ${describe(peek())}")
		}

		position++
	}

	private fun peek(): Char? = text.getOrNull(position)

	private fun describe(character: Char?): String = when (character) {
		null -> "the end of input"
		else -> "'$character'"
	}

	private fun fail(details: String): Nothing = GError(message = "Invalid schema coordinate \"$text\": $details.", isRequestError = true).throwException()
}

// https://spec.graphql.org/draft/#SchemaCoordinateToken
private fun Char.isSchemaCoordinateNameStart() = this == '_' || this in 'A'..'Z' || this in 'a'..'z'

private fun Char.isSchemaCoordinateNameContinue() = isSchemaCoordinateNameStart() || this in '0'..'9'
