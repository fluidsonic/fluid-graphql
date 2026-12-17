package testing

import io.fluidsonic.graphql.GDocument
import kotlin.test.Test
import kotlin.test.assertTrue

// GraphQL Spec — Punctuators
// https://spec.graphql.org/draft/#sec-Punctuators
// https://spec.graphql.org/draft/#Punctuator
class PunctuatorTests {

	// One fixture exercising all fourteen `Punctuator` alternatives: `!`, `$`, `&`, `(`, `)`, `...`, `:`, `=`, `@`,
	// `[`, `]`, `{`, `|`, `}`. `&` can only come from an `implements A & B` list and `|` from a union or a directive
	// location list, so the schema definitions below are what reach those two.
	@Test
	fun testEveryPunctuatorIsAccepted() {
		val result = GDocument.parse(
			"query Q(\$v: [Int!]! = 1) @d { ... on T { a(x: \$v) } }\n" +
				"interface I { z: Int }\n" +
				"type T implements I & J @e { a(x: [Int] = 2): String! }\n" +
				"union U = A | B",
		)

		assertTrue(result.errors.isEmpty(), "Expected no errors, got: ${result.errors.map { it.message }}")
	}

	// Anything outside the fourteen alternatives is not a `Punctuator` and so cannot open a `Token`. Verdicts confirmed
	// against graphql@17.0.2; the messages diverge in wording (`Unexpected character ';'.` versus
	// `Unexpected character: ";".`) and are deliberately not asserted.
	@Test
	fun testNonPunctuatorCharactersAreRefused() {
		for (character in listOf(';', '?', '+', '~', '^', '%', '\'', '<', '*', '\\')) {
			assertTrue(
				GDocument.parse("{ a${character}b }").errors.isNotEmpty(),
				"`$character` must not be accepted as a punctuator",
			)
		}

		assertTrue(GDocument.parse("{ .. }").errors.isNotEmpty(), "A two-dot run is not the `...` punctuator.")
	}
}
