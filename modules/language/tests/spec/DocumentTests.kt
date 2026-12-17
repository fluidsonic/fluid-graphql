package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFragmentDefinition
import io.fluidsonic.graphql.GObjectType
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GOperationType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// GraphQL Spec — Document
// https://spec.graphql.org/draft/#sec-Document
class DocumentTests {

	@Test
	fun testSingleQueryOperation() {
		val doc = GDocument.parse("query Q { field }").valueWithoutErrorsOrThrow()
		assertEquals(1, doc.definitions.size)
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(GOperationType.query, op.type)
		assertEquals("Q", op.name)
	}

	@Test
	fun testSingleAnonymousQuery() {
		val doc = GDocument.parse("{ field }").valueWithoutErrorsOrThrow()
		assertEquals(1, doc.definitions.size)
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(GOperationType.query, op.type)
		assertNull(op.name)
	}

	@Test
	fun testMultipleOperations() {
		val doc = GDocument.parse("query Q1 { field } query Q2 { other }").valueWithoutErrorsOrThrow()
		assertEquals(2, doc.definitions.size)
		assertTrue(doc.definitions[0] is GOperationDefinition)
		assertTrue(doc.definitions[1] is GOperationDefinition)
	}

	@Test
	fun testMixedOperationsAndFragments() {
		val doc = GDocument.parse("query Q { ...F } fragment F on Query { field }").valueWithoutErrorsOrThrow()
		assertEquals(2, doc.definitions.size)
		assertTrue(doc.definitions[0] is GOperationDefinition)
		assertTrue(doc.definitions[1] is GFragmentDefinition)
	}

	@Test
	fun testEmptyDocumentFails() {
		assertEquals(
			actual = GDocument.parse("").errors.single().message,
			expected = "Syntax Error: Unexpected <end of input>.",
		)
	}

	// The chapter's requirement, distinct from the one above: the Ignored-stripped token sequence must be described by
	// a SINGLE `Document`, so a token trailing an otherwise complete document is a syntax error rather than the start
	// of a second one.
	// https://spec.graphql.org/draft/#sec-Language
	@Test
	fun testTrailingTokensAfterDocumentFail() {
		assertEquals(
			actual = GDocument.parse("{ a } )").errors.single().message,
			expected = "Syntax Error: Unexpected \")\".",
		)
	}

	// `Definition : ExecutableDefinition | TypeSystemDefinitionOrExtension` — one document may hold both kinds.
	// https://spec.graphql.org/draft/#sec-Document
	@Test
	fun testMixedExecutableAndTypeSystemDefinitions() {
		val doc = GDocument.parse("{ a } type Foo { id: ID }").valueWithoutErrorsOrThrow()

		assertEquals(actual = doc.definitions.size, expected = 2)
		assertTrue(doc.definitions[0] is GOperationDefinition, "First definition must be the operation.")
		assertTrue(doc.definitions[1] is GObjectType, "Second definition must be the object type.")
	}

	@Test
	fun testDocumentWithOnlyFragment() {
		val doc = GDocument.parse("fragment F on T { id }").valueWithoutErrorsOrThrow()
		assertEquals(1, doc.definitions.size)
		assertTrue(doc.definitions.single() is GFragmentDefinition)
	}

	@Test
	fun testOperationTypeQuery() {
		val doc = GDocument.parse("query { field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(GOperationType.query, op.type)
	}

	@Test
	fun testOperationTypeMutation() {
		val doc = GDocument.parse("mutation { field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(GOperationType.mutation, op.type)
	}

	@Test
	fun testOperationTypeSubscription() {
		val doc = GDocument.parse("subscription { field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(GOperationType.subscription, op.type)
	}
}
