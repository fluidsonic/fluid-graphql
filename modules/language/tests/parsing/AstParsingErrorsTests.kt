package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GDocumentSource
import kotlin.test.Test
import kotlin.test.assertEquals

// https://github.com/graphql/graphql-js/blob/master/src/language/__tests__/parser-test.js
class AstParsingErrorsTests {

	@Test
	fun testProvidesUsefulOrigin() {
		val result = GDocument.parse(content = "{", name = "<test>")
		val error = result.errors.single()
		assertEquals(expected = "Syntax Error: Expected Name, found <end of input>.", actual = error.message)
		assertEquals(expected = 1, actual = error.origins.size)

		val origin = error.origins.first()
		assertEquals(expected = 2, actual = origin.column)
		assertEquals(expected = 1, actual = origin.line)
		assertEquals(expected = 1, actual = origin.startPosition)
		assertEquals(expected = 1, actual = origin.endPosition)
		assertEquals(expected = "{", actual = origin.source.content)

		assertEquals(
			expected = """
				|Syntax Error: Expected Name, found <end of input>.
				|
				|<test>:1:2
				|1 | {
				|  |  ^
			""".trimMargin(),
			actual = error.describe(),
		)
	}

	@Test
	fun testProvidesUsefulErrorWhenUsingSource() {
		val result = GDocument.parse(GDocumentSource.of(content = "query", name = "MyQuery.graphql"))
		assertEquals(
			expected = """
				|Syntax Error: Expected "{", found <end of input>.
				|
				|MyQuery.graphql:1:6
				|1 | query
				|  |      ^
			""".trimMargin(),
			actual = result.errors.single().describe(),
		)
	}

	@Test
	fun testRejectsFragmentsNamedOn() {
		assertSyntaxError(
			content = "fragment on on on { on }",
			message = """Syntax Error: Unexpected Name "on".""",
			line = 1,
			column = 10,
		)
	}

	@Test
	fun testRejectsFragmentSpreadsOfOn() {
		assertSyntaxError(
			content = "{ ...on }",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 9,
		)
	}

	@Test
	fun testRejectsMissingOnInFragmentDefinition() {
		assertSyntaxError(
			content = """
				|
				|{ ...MissingOn }
				|fragment MissingOn Type
				|
			""",
			message = """Syntax Error: Expected "on", found Name "Type".""",
			line = 3,
			column = 20,
		)
	}

	@Test
	fun testRejectsMissingFieldNameAfterAlias() {
		assertSyntaxError(
			content = "{ field: {} }",
			message = """Syntax Error: Expected Name, found "{".""",
			line = 1,
			column = 10,
		)
	}

	@Suppress("SpellCheckingInspection")
	@Test
	fun testRejectsNonexistentOperationName() {
		assertSyntaxError(
			content = "notanoperation Foo { field }",
			message = """Syntax Error: Unexpected Name "notanoperation".""",
			line = 1,
			column = 1,
		)
	}

	@Test
	fun testRejectsTopLevelSpread() {
		assertSyntaxError(
			content = "...",
			message = """Syntax Error: Unexpected "...".""",
			line = 1,
			column = 1,
		)
	}

	@Test
	fun testRejectsStringAsFieldKey() {
		assertSyntaxError(
			content = """
				|{ ""
			""",
			message = """Syntax Error: Expected Name, found String "".""",
			line = 1,
			column = 3,
		)
	}

	@Test
	fun testRejectsNonConstantDefaultValues() {
		assertSyntaxError(
			content = "query Foo(\$x: Complex = { a: { b: [ \$var ] } }) { field }",
			message = """Syntax Error: Unexpected "$".""",
			line = 1,
			column = 37,
		)
	}

	// https://spec.graphql.org/draft/#sec-Language.Operations.Query-Shorthand
	@Test
	fun testRejectsDescriptionOnQueryShorthand() {
		assertSyntaxError(
			content = """"nope" { a }""",
			message = "Syntax Error: Unexpected description, descriptions are not supported on shorthand queries.",
			line = 1,
			column = 1,
		)
	}

	// https://spec.graphql.org/draft/#sec-Language.Operations.Query-Shorthand
	@Test
	fun testRejectsBlockDescriptionOnQueryShorthand() {
		assertSyntaxError(
			content = "\"\"\"nope\"\"\" { a }",
			message = "Syntax Error: Unexpected description, descriptions are not supported on shorthand queries.",
			line = 1,
			column = 1,
		)
	}

	// §3.12.1's first clause contrasts "a field may be omitted from a selection set" — always allowed — with an EMPTY
	// selection set, which the grammar refuses outright: `SelectionSet: { Selection+ }` requires at least one.
	// https://spec.graphql.org/draft/#sec-Non-Null.Nullable-vs-Optional
	@Test
	fun testRejectsEmptySelectionSet() {
		assertSyntaxError(
			content = "{ }",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 3,
		)

		assertSyntaxError(
			content = "{ obj { } }",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 9,
		)
	}
}
