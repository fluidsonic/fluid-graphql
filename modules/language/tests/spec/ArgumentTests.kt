package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GIntValue
import io.fluidsonic.graphql.GOperationDefinition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// GraphQL Spec — Arguments
// https://spec.graphql.org/draft/#sec-Language.Arguments
class ArgumentTests {

	// `Arguments : ( Argument+ )` — the `+` forbids `field()`. The same message is asserted elsewhere for
	// `ArgumentsDefinition`, which is a different production; nothing pinned it for a field-argument position.
	@Test
	fun testRejectsEmptyArgumentList() {
		val error = GDocument.parse("{ field() }").errors.single()

		assertEquals(actual = error.message, expected = "Syntax Error: Expected Name, found \")\".")
		assertEquals(actual = error.origins.single().line, expected = 1)
		assertEquals(actual = error.origins.single().column, expected = 9)
	}

	// The `:` in `Argument : Name : Value` is not optional.
	@Test
	fun testRejectsArgumentWithoutColon() {
		assertTrue(GDocument.parse("{ field(x 1) }").errors.isNotEmpty(), "An argument without `:` is a syntax error.")
	}

	@Test
	fun testExample9() {
		val user = parseFields("{\n  user(id: 4) {\n    id\n    name\n    profilePic(size: 100)\n  }\n}").single()

		val id = user.arguments.single()
		assertEquals(actual = id.name, expected = "id")
		assertEquals(actual = (id.value as GIntValue).value, expected = "4")

		val profilePic = user.selectionSet!!.selections.map { it as GFieldSelection }.single { it.name == "profilePic" }
		val size = profilePic.arguments.single()
		assertEquals(actual = size.name, expected = "size")
		assertEquals(actual = (size.value as GIntValue).value, expected = "100")
	}

	@Test
	fun testExample10() {
		val user = parseFields("{\n  user(id: 4) {\n    id\n    name\n    profilePic(width: 100, height: 50)\n  }\n}").single()
		val profilePic = user.selectionSet!!.selections.map { it as GFieldSelection }.single { it.name == "profilePic" }

		assertEquals(actual = profilePic.arguments.map { it.name }, expected = listOf("width", "height"))
		assertEquals(actual = profilePic.arguments.map { (it.value as GIntValue).value }, expected = listOf("100", "50"))
	}

	private fun parseFields(source: String): List<GFieldSelection> = (
		GDocument.parse(source).valueWithoutErrorsOrThrow().definitions.single() as GOperationDefinition
		).selectionSet.selections.map { it as GFieldSelection }
}
