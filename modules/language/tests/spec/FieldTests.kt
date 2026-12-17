package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GOperationDefinition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// GraphQL Spec — Fields
// https://spec.graphql.org/draft/#sec-Language.Fields
// https://spec.graphql.org/draft/#Alias
class FieldTests {

	// `Field : Alias? Name Arguments? Directives? SelectionSet?` — all four optional slots occupied at once, asserted
	// against the AST properties they must land in.
	@Test
	fun testFieldFillsEveryOptionalSlot() {
		val field = parseFields("{ a: b(x: 1, y: 2) @d { c } }").single()

		assertEquals(actual = field.alias, expected = "a")
		assertEquals(actual = field.name, expected = "b")
		assertEquals(actual = field.arguments.map { it.name }, expected = listOf("x", "y"))
		assertEquals(actual = field.directives.map { it.name }, expected = listOf("d"))

		val nested = assertNotNull(field.selectionSet).selections.single()
		assertTrue(nested is GFieldSelection, "The nested selection must be a field.")
		assertEquals(actual = nested.name, expected = "c")
	}

	@Test
	fun testBareFieldHasNoOptionalSlots() {
		val field = parseFields("{ f }").single()

		assertNull(field.alias)
		assertTrue(field.arguments.isEmpty(), "A bare field has no arguments.")
		assertTrue(field.directives.isEmpty(), "A bare field has no directives.")
		assertNull(field.selectionSet)
	}

	@Test
	fun testExample7() {
		val me = parseFields(
			"{\n" +
				"  me {\n" +
				"    id\n" +
				"    firstName\n" +
				"    lastName\n" +
				"    birthday {\n" +
				"      month\n" +
				"      day\n" +
				"    }\n" +
				"    friends {\n" +
				"      name\n" +
				"    }\n" +
				"  }\n" +
				"}",
		).single()

		assertEquals(actual = me.name, expected = "me")

		val children = assertNotNull(me.selectionSet).selections.map { it as GFieldSelection }
		assertEquals(actual = children.map { it.name }, expected = listOf("id", "firstName", "lastName", "birthday", "friends"))

		val birthday = children.single { it.name == "birthday" }
		assertEquals(
			actual = assertNotNull(birthday.selectionSet).selections.map { (it as GFieldSelection).name },
			expected = listOf("month", "day"),
		)

		val friends = children.single { it.name == "friends" }
		assertEquals(
			actual = assertNotNull(friends.selectionSet).selections.map { (it as GFieldSelection).name },
			expected = listOf("name"),
		)
	}

	@Test
	fun testExample8() {
		val me = parseFields("# `me` could represent the currently logged in viewer.\n{\n  me {\n    name\n  }\n}").single()
		assertEquals(actual = me.name, expected = "me")
		assertTrue(me.arguments.isEmpty(), "`me` takes no arguments.")

		val user = parseFields("{\n  user(id: 4) {\n    name\n  }\n}").single()
		assertEquals(actual = user.name, expected = "user")
		assertEquals(actual = user.arguments.single().name, expected = "id")
	}

	private fun parseFields(source: String): List<GFieldSelection> = (
		GDocument.parse(source).valueWithoutErrorsOrThrow().definitions.single() as GOperationDefinition
		).selectionSet.selections.map { it as GFieldSelection }
}
