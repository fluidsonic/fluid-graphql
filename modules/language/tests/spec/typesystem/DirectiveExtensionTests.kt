package testing

import io.fluidsonic.graphql.GDirectiveExtension
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GNode
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.printSchema
import kotlin.test.Test
import kotlin.test.assertEquals

// GraphQL Spec — Directive Extensions
// https://spec.graphql.org/draft/#sec-Directive-Extensions
//
// `DirectiveExtension : extend directive @ Name DirectivesConst`
// https://spec.graphql.org/draft/#DirectiveExtension
class DirectiveExtensionTests {

	@Test
	fun testParsesDirectiveExtension() {
		val document = GDocument.parse("extend directive @a @b").valueWithoutErrorsOrThrow()
		val extension = document.definitions.single() as GDirectiveExtension
		assertEquals(expected = "a", actual = extension.name)
		assertEquals(expected = listOf("b"), actual = extension.directives.map { it.name })
	}

	// `DirectivesConst` is not optional in the production, so the extension must contribute at least one directive.
	@Test
	fun testRejectsDirectiveExtensionWithoutDirectives() {
		assertSyntaxError(
			content = "extend directive @a",
			message = "Syntax Error: Unexpected <end of input>.",
			line = 1,
			column = 20,
		)
	}

	// The production is `extend directive @ Name DirectivesConst` and nothing more: `@` is required, the directives are
	// `DirectivesConst` so a variable is not a legal argument value, and there is no `Description?`, no
	// `ArgumentsDefinition?`, no `repeatable?` and no `on DirectiveLocations`. graphql@17.0.2 rejects all four inputs too.
	// https://spec.graphql.org/draft/#DirectiveExtension
	@Test
	fun testRejectsWhatTheDirectiveExtensionProductionDoesNotDerive() {
		assertSyntaxError(
			content = "extend directive a @b",
			message = """Syntax Error: Expected "@", found Name "a".""",
			line = 1,
			column = 18,
		)

		assertSyntaxError(
			content = "extend directive @a @b(x: \$v)",
			message = """Syntax Error: Unexpected "$".""",
			line = 1,
			column = 27,
		)

		assertSyntaxError(
			content = "extend directive @a @b on FIELD",
			message = """Syntax Error: Unexpected Name "on".""",
			line = 1,
			column = 24,
		)

		assertSyntaxError(
			content = "\"d\" extend directive @a @b",
			message = "Syntax Error: Unexpected description, descriptions are not supported on type system extensions.",
			line = 1,
			column = 1,
		)
	}

	@Test
	fun testPrintsDirectiveExtension() {
		val document = GDocument.parse("extend directive @a @b(x: 1)").valueWithoutErrorsOrThrow()

		assertEquals(
			actual = GNode.print(document),
			expected = "extend directive @a @b(x: 1)",
		)
	}

	// Merging follows the sibling extension kinds: the extension's directives are appended to the definition, and
	// `printSchema` then shows the extended directive rather than the extension.
	@Test
	fun testMergesDirectivesIntoTheExtendedDefinition() {
		val schema = GSchema.parse(
			"""
			type Query { a: String }
			directive @subject on FIELD
			extend directive @subject @deprecated
			""",
		).valueOrThrow()

		assertEquals(
			expected = listOf("deprecated"),
			actual = schema.directiveDefinition("subject")?.directives?.map { it.name },
		)

		// `printSchema` shows the merged directive rather than the extension, as it does for a merged type extension.
		assertEquals(
			actual = printSchema(schema),
			expected = """
				directive @subject @deprecated on FIELD

				type Query {
				  a: String
				}
			""".trimIndent(),
		)
	}

	// Two extensions of one directive both apply, in document order — the merge rule the sibling extension kinds use.
	@Test
	fun testAppliesTwoExtensionsOfOneDirective() {
		val schema = GSchema.parse(
			"""
			type Query { a: String }
			directive @first repeatable on DIRECTIVE_DEFINITION
			directive @second on DIRECTIVE_DEFINITION
			directive @subject on FIELD
			extend directive @subject @first
			extend directive @subject @second
			""",
		).valueOrThrow()

		assertEquals(
			expected = listOf("first", "second"),
			actual = schema.directiveDefinition("subject")?.directives?.map { it.name },
		)
	}

	// `GSchema.document` stays verbatim, so the extension node itself is still there after merging.
	@Test
	fun testKeepsTheExtensionNodeInTheDocument() {
		val schema = GSchema.parse(
			"""
			type Query { a: String }
			directive @subject on FIELD
			extend directive @subject @deprecated
			""",
		).valueOrThrow()

		assertEquals(
			expected = 1,
			actual = schema.document.definitions.filterIsInstance<GDirectiveExtension>().size,
		)
	}
}
