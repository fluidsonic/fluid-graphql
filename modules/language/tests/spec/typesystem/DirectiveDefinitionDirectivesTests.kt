package testing

import io.fluidsonic.graphql.GDirectiveDefinition
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GNode
import kotlin.test.Test
import kotlin.test.assertEquals

// GraphQL Spec — Directives
// https://spec.graphql.org/draft/#sec-Type-System.Directives
//
// The draft's production is
// `DirectiveDefinition : Description? directive @ Name ArgumentsDefinition? DirectivesConst? repeatable? on DirectiveLocations`,
// so a directive definition may itself carry directives.
// https://spec.graphql.org/draft/#DirectiveDefinition
class DirectiveDefinitionDirectivesTests {

	@Test
	fun testParsesDirectiveOnDirectiveDefinition() {
		val document = GDocument.parse("directive @a @b on FIELD").valueWithoutErrorsOrThrow()
		val definition = document.definitions.single() as GDirectiveDefinition
		assertEquals(expected = listOf("b"), actual = definition.directives.map { it.name })
	}

	@Test
	fun testParsesDirectiveAfterArgumentsAndBeforeRepeatable() {
		val document = GDocument.parse("directive @a(x: Int) @b @c repeatable on FIELD").valueWithoutErrorsOrThrow()
		val definition = document.definitions.single() as GDirectiveDefinition
		assertEquals(expected = listOf("x"), actual = definition.argumentDefinitions.map { it.name })
		assertEquals(expected = listOf("b", "c"), actual = definition.directives.map { it.name })
		assertEquals(expected = true, actual = definition.isRepeatable)
	}

	@Test
	fun testPrintsDirectiveOnDirectiveDefinition() {
		val document = GDocument.parse("directive @a(x: Int) @b repeatable on FIELD").valueWithoutErrorsOrThrow()

		assertEquals(
			actual = GNode.print(document),
			expected = "directive @a(x: Int) @b repeatable on FIELD",
		)
	}
}
