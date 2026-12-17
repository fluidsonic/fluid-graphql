package testing

import io.fluidsonic.graphql.DocumentExecutabilityRule
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GFieldResolver
import io.fluidsonic.graphql.GResult
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GValidationRule
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.validate
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// GraphQL Spec — Document, Executable Definitions
// https://spec.graphql.org/draft/#sec-Document
// https://spec.graphql.org/draft/#sec-Documents
// https://spec.graphql.org/draft/#sec-Executable-Definitions
class Sec5_1_DocumentTests {

	@Test
	fun testAcceptsQueryOperation() {
		assertValidationRule(
			rule = ::DocumentExecutabilityRule,
			errors = emptyList(),
			document = """
				|{ field }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	@Test
	fun testAcceptsFragmentAndOperation() {
		assertValidationRule(
			rule = ::DocumentExecutabilityRule,
			errors = emptyList(),
			document = """
				|query Q { field }
				|fragment f on Query { field }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	@Test
	fun testRejectsSchemaDefinitionInDocument() {
		assertValidationRule(
			rule = ::DocumentExecutabilityRule,
			errors = listOf(
				"""
				In order to be executable, the document must contain only executable definitions.

				<document>:2:1
				1 | { field }
				2 | type Foo { id: ID }
				  | ^
			""",
			),
			document = """
				|{ field }
				|type Foo { id: ID }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	@Test
	fun testRejectsTypeExtensionInDocument() {
		assertValidationRule(
			rule = ::DocumentExecutabilityRule,
			errors = listOf(
				"""
				In order to be executable, the document must contain only executable definitions.

				<document>:2:1
				1 | { field }
				2 | extend scalar S @foo
				  | ^
			""",
			),
			document = """
				|{ field }
				|extend scalar S @foo
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	// graphql@17.0.2 names the definition — `The "foo" definition is not executable.` at 2:1 — and the schema
	// definition specially. fluid words it once for every kind; what is pinned here is that both are still rejected.
	@Test
	fun testRejectsDirectiveDefinitionInDocument() {
		assertValidationRule(
			rule = ::DocumentExecutabilityRule,
			errors = listOf(
				"""
				In order to be executable, the document must contain only executable definitions.

				<document>:2:1
				1 | { field }
				2 | directive @foo on FIELD
				  | ^
			""",
			),
			document = """
				|{ field }
				|directive @foo on FIELD
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	// graphql@17.0.2: `The schema definition is not executable.` at 2:1.
	@Test
	fun testRejectsSchemaExtensionInDocument() {
		assertValidationRule(
			rule = ::DocumentExecutabilityRule,
			errors = listOf(
				"""
				In order to be executable, the document must contain only executable definitions.

				<document>:2:1
				1 | { field }
				2 | extend schema @foo
				  | ^
			""",
			),
			document = """
				|{ field }
				|extend schema @foo
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	// "for each definition" — the check fires once per non-executable definition, as graphql@17.0.2 does, which
	// reports `The "Foo" definition is not executable.` at 2:1 and `The "Bar" definition is not executable.` at 3:1.
	// https://spec.graphql.org/draft/#sec-Executable-Definitions.Formal-Specification
	@Test
	fun testRejectsEachNonExecutableDefinitionSeparately() {
		assertValidationRule(
			rule = ::DocumentExecutabilityRule,
			errors = listOf(
				"""
				In order to be executable, the document must contain only executable definitions.

				<document>:2:1
				1 | { field }
				2 | type Foo { id: ID }
				  | ^
				3 | type Bar { id: ID }
			""",
				"""
				In order to be executable, the document must contain only executable definitions.

				<document>:3:1
				2 | type Foo { id: ID }
				3 | type Bar { id: ID }
				  | ^
			""",
			),
			document = """
				|{ field }
				|type Foo { id: ID }
				|type Bar { id: ID }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	// Counter Example № 107, verbatim — the whole specified rule set, because the section's point is that the type
	// system a request is validated against is the schema's, never the document's: the `extend type Dog` in the
	// document neither makes the document executable nor makes `color` selectable. graphql@17.0.2 reports exactly
	// these two violations at exactly these two positions.
	// https://spec.graphql.org/draft/#sec-Executable-Definitions.Explanatory-Text
	@Test
	fun testRejectsCounterExample107() {
		assertErrors(
			expected = listOf(
				"""
				In order to be executable, the document must contain only executable definitions.

				<document>:8:1
				7 | 
				8 | extend type Dog {
				  | ^
				9 |   color: String
			""",
				"""
				Cannot select nonexistent field 'color' on type 'Dog'.

				<document>:4:5
				3 |     name
				4 |     color
				  |     ^
				5 |   }
			""",
			),
			actual = GDocument
				.parse(
					"""
					|query getDogName {
					|  dog {
					|    name
					|    color
					|  }
					|}
					|
					|extend type Dog {
					|  color: String
					|}
					""".trimMargin(),
				)
				.valueOrThrow()
				.validate(
					GSchema
						.parse(
							"""
							|type Query { dog: Dog }
							|type Dog { name: String }
							""".trimMargin(),
						)
						.valueOrThrow(),
					rules = GValidationRule.specified,
					maxErrors = Int.MAX_VALUE,
				),
		)
	}

	// "documents not intended to be executed … may include TypeSystemDefinitionOrExtension" — a type-system-only
	// document parses; only *validating it for execution* rejects it.
	// https://spec.graphql.org/draft/#sec-Executable-Definitions.Explanatory-Text
	@Test
	fun testParsesTypeSystemDefinitionsForNonExecutableDocuments() {
		assertTrue(GDocument.parse("type Foo { id: ID }") is GResult.Success)
	}

	// §2's `Document` section closes with the requirement that a document containing more than one operation be
	// executed with an operation name naming which one. All three arms below are asserted together: no name is a single
	// request error, a matching name executes that operation, and an unknown name is its own distinct error.
	//
	// Pre-parsed on purpose: the `documentSource` overloads run validation first, which answers before the executor's
	// own GetOperation would be reached.
	// https://spec.graphql.org/draft/#sec-Document
	@Test
	fun testMultiOperationDocumentRequiresAnOperationName() = runTest {
		val schema = GSchema.parse("type Query { picture: String }").valueOrThrow()
		val executor = GExecutor.default(
			schema = schema,
			fieldResolver = GFieldResolver<Any> { "ok" },
		)
		val document = GDocument.parse("query A { picture } query B { picture }").valueOrThrow()

		val withoutName = executor.execute(document)
		assertEquals(actual = withoutName.errors.size, expected = 1, message = "expected exactly one error but got: ${withoutName.errors}")
		assertEquals(
			actual = withoutName.errors.single().message.lineSequence().first(),
			expected = "An operation name must be provided because the document contains multiple operations.",
		)

		assertEquals(
			actual = executor.execute(document, operationName = "B").valueWithoutErrorsOrThrow(),
			expected = mapOf("picture" to "ok"),
		)

		val unknownName = executor.execute(document, operationName = "Z")
		assertEquals(actual = unknownName.errors.size, expected = 1, message = "expected exactly one error but got: ${unknownName.errors}")
		assertEquals(
			actual = unknownName.errors.single().message.lineSequence().first(),
			expected = "There is no operation named 'Z' in the document.",
		)
	}

	// A fragment is an executable definition, so `sec-Executable-Definitions` is satisfied here. What this rejects is
	// `sec-Document`'s separate requirement that a document to be executed contain at least one OperationDefinition.
	// https://spec.graphql.org/draft/#sec-Document
	@Test
	fun testRejectsDocumentWithoutAnOperation() {
		assertValidationRule(
			rule = ::DocumentExecutabilityRule,
			errors = listOf("In order to be executable, the document must contain at least one operation definition."),
			document = """
				|fragment f on Query { field }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}
}
