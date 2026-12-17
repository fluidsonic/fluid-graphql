package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GOperationType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// GraphQL Spec — Operations
// https://spec.graphql.org/draft/#sec-Language.Operations
class OperationTests {

	@Test
	fun testQueryShorthandHasNoName() {
		val doc = GDocument.parse("{ field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertNull(op.name)
	}

	@Test
	fun testQueryShorthandIsQueryType() {
		val doc = GDocument.parse("{ field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(GOperationType.query, op.type)
	}

	@Test
	fun testNamedOperation() {
		val doc = GDocument.parse("query MyQuery { field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals("MyQuery", op.name)
	}

	@Test
	fun testMutationOperation() {
		val doc = GDocument.parse("mutation M { field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(GOperationType.mutation, op.type)
	}

	@Test
	fun testSubscriptionOperation() {
		val doc = GDocument.parse("subscription S { field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(GOperationType.subscription, op.type)
	}

	@Test
	fun testOperationWithVariables() {
		val doc = GDocument.parse("query Q(\$x: Int) { field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(1, op.variableDefinitions.size)
		assertEquals("x", op.variableDefinitions.single().name)
	}

	@Test
	fun testOperationWithDirectives() {
		val doc = GDocument.parse("query Q @skip(if: false) { field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(1, op.directives.size)
		assertEquals("skip", op.directives.single().name)
	}

	@Test
	fun testAnonymousMutation() {
		val doc = GDocument.parse("mutation { field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertNull(op.name)
		assertEquals(GOperationType.mutation, op.type)
	}

	// https://spec.graphql.org/draft/#OperationDefinition
	@Test
	fun testOperationWithDescription() {
		val doc = GDocument.parse("\"the op\" query MyQuery { field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(expected = "the op", actual = op.description)
	}

	// Example № 4 verbatim — the section's only worked example: an anonymous `mutation` in the long form, carrying a
	// block-string description whose content includes a double quote.
	// https://spec.graphql.org/draft/#sec-Language.Operations
	@Test
	fun testExample4() {
		val doc = GDocument.parse(
			"\"\"\"\n" +
				"Mark story 12345 as \"liked\"\n" +
				"and return the updated number of likes on the story\n" +
				"\"\"\"\n" +
				"mutation {\n" +
				"  likeStory(storyID: 12345) {\n" +
				"    story {\n" +
				"      likeCount\n" +
				"    }\n" +
				"  }\n" +
				"}",
		).valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition

		assertEquals(
			actual = op.description,
			expected = "Mark story 12345 as \"liked\"\nand return the updated number of likes on the story",
		)
		assertEquals(actual = op.type, expected = GOperationType.mutation)
		assertNull(op.name)

		val likeStory = op.selectionSet.selections.single() as GFieldSelection
		assertEquals(actual = likeStory.name, expected = "likeStory")
		assertEquals(actual = likeStory.arguments.single().name, expected = "storyID")
	}

	// `OperationType :: one of query mutation subscription` — exactly these three keywords, so any other name in
	// operation-type position is a syntax error rather than a fourth kind of operation.
	// https://spec.graphql.org/draft/#OperationType
	@Test
	fun testInvalidOperationTypeKeywordIsRejected() {
		val result = GDocument.parse("fetch { field }")
		assertTrue(result.errors.isNotEmpty(), "'fetch' is not a valid OperationType and must not parse as one.")
	}
}
