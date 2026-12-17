package testing

import io.fluidsonic.graphql.GLanguage
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// GraphQL Spec — Names
// `Name :: NameStart NameContinue* [lookahead != NameContinue]` with `NameStart :: Letter | _` and
// `NameContinue :: Letter | Digit | _`, where `Letter` is ASCII only. `GLanguage.isValidName` is the public predicate
// every other `isValid*` function builds on, so it is what the whole family rests on.
// https://spec.graphql.org/draft/#sec-Names
class GLanguageNameTests {

	@Test
	fun testAcceptsEveryNameProductionSpelling() {
		for (name in listOf("a", "_", "_0", "aZ_9", "__x")) {
			assertTrue(GLanguage.isValidName(name), "`$name` matches the Name production")
		}
	}

	@Test
	fun testRefusesEverythingOutsideTheNameProduction() {
		for (name in listOf("", "0a", "a-b", "a b", "é", "a\nb", "a1 ")) {
			assertFalse(GLanguage.isValidName(name), "`${name.replace("\n", "<LF>")}` does not match the Name production")
		}
	}
}
