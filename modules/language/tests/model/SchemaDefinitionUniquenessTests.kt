/*
 * A document may carry at most one `schema { … }` definition. A second one is a structural problem, not a spec-rule
 * violation: nothing can say which of them declares the root operation types. graphql-js refuses it while *building*
 * the schema — its `LoneSchemaDefinitionRule` is an SDL rule — and so does fluid, matching upstream's placement and
 * fluid's own precedent for the other problems the `GSchema` factory refuses.
 *
 * The root operation types every schema definition writes are still checked, so a document with two of them reports
 * both its dangling references and the duplication, interleaved in document order exactly as upstream's single
 * traversal of `validateSDL` produces them.
 *
 * Every message below was produced by executing graphql@17.0.2.
 */
package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GErrorException
import io.fluidsonic.graphql.GSchema
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

private fun schemaOf(sdl: String): GSchema = GSchema.parse(sdl).valueWithoutErrorsOrThrow()

private fun buildErrors(sdl: String): List<String> {
	val document = GDocument.parse(sdl).valueOrThrow()
	val exception = assertFailsWith<GErrorException> { GSchema(document) }

	return exception.errors.map { it.message }
}

// https://spec.graphql.org/draft/#sec-Root-Operation-Types
class SchemaDefinitionUniquenessTests {

	@Test
	fun twoSchemaDefinitions_throwFromFactory() {
		assertEquals(
			actual = buildErrors("schema { query: A } schema { mutation: B } type A { x: Int } type B { y: Int }"),
			expected = listOf("Must provide only one schema definition."),
		)
	}

	// One error per definition beyond the first, as upstream reports.
	@Test
	fun everySchemaDefinitionBeyondTheFirst_isReported() {
		assertEquals(
			actual = buildErrors(
				"schema { query: A } schema { mutation: B } schema { subscription: C } type A { x: Int } type B { y: Int } type C { z: Int }",
			),
			expected = listOf("Must provide only one schema definition.", "Must provide only one schema definition."),
		)
	}

	// The hole this closes: both definitions used to be dropped, so their root type references were never checked and
	// a document upstream refuses to build produced a schema whose `validate()` reported nothing at all.
	@Test
	fun rootTypeReferencesOfEverySchemaDefinition_areReported() {
		assertEquals(
			actual = buildErrors("schema { query: Missing } schema { mutation: AlsoMissing } type Query { x: Int }"),
			expected = listOf(
				"Unknown type \"Missing\".",
				"Must provide only one schema definition.",
				"Unknown type \"AlsoMissing\".",
			),
		)
	}

	// A description on the first definition used to be the one thing fluid read from it while its root types were
	// ignored; the document is refused now, so the two can no longer disagree.
	@Test
	fun twoSchemaDefinitions_areRefusedEvenWhenTheFirstCarriesADescription() {
		assertEquals(
			actual = buildErrors("\"\"\"first desc\"\"\" schema { query: A } schema { mutation: B } type A { x: Int } type B { y: Int }"),
			expected = listOf("Must provide only one schema definition."),
		)
	}

	@Test
	fun loneSchemaDefinitionError_carriesTheOffendingNode() {
		val document = GDocument.parse("schema { query: A } schema { mutation: B } type A { x: Int } type B { y: Int }").valueOrThrow()
		val exception = assertFailsWith<GErrorException> { GSchema(document) }

		assertTrue(exception.errors.single().nodes.isNotEmpty(), "expected the error to point at the offending schema definition")
	}

	// One definition plus any number of extensions is legal, and the extensions still override its operation types.
	@Test
	fun oneSchemaDefinitionWithAnExtension_isAccepted() {
		val schema = schemaOf("\"\"\"desc\"\"\" schema { query: A } extend schema { mutation: B } type A { x: Int } type B { y: Int }")

		assertEquals(actual = schema.description, expected = "desc")
		assertEquals(actual = schema.queryType?.name, expected = "A")
		assertEquals(actual = schema.mutationType?.name, expected = "B")
	}

	// §3.3.2 says "The Schema must already be defined", but §3.3.1.1 makes a schema definition optional — the default
	// root type names always define one — so the requirement is vacuous for SDL. graphql@17.0.2 likewise reports
	// nothing from either `validateSDL` or `validateSchema` for this document.
	// https://spec.graphql.org/draft/#sec-Schema-Extension.Schema-Validation
	@Test
	fun schemaExtensionWithoutASchemaDefinition_isAccepted() {
		val schema = schemaOf("extend schema { mutation: B } type Query { x: Int } type B { y: Int }")

		assertEquals(actual = schema.queryType?.name, expected = "Query")
		assertEquals(actual = schema.mutationType?.name, expected = "B")
	}

	// "There must be at most one Root Operation Type of each kind." A document declaring one kind twice cannot say
	// which declaration governs, which is fluid's definition of a structural problem — so this is refused by the
	// factory rather than reported by `validate()`, and the first-wins/last-wins precedence question never arises.
	//
	// graphql@17.0.2's `validateSDL` reports the identical message for each document below.
	// https://spec.graphql.org/draft/#sec-Root-Operation-Types
	// https://spec.graphql.org/draft/#sec-Schema-Extension
	@Test
	fun duplicateQueryTypeInOneSchemaDefinition_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("schema { query: A query: B } type A { a: Int } type B { b: Int }"),
			expected = listOf("There can be only one query type in schema."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Root-Operation-Types
	@Test
	fun duplicateMutationTypeAcrossDefinitionAndExtension_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("schema { query: A mutation: A } extend schema { mutation: B } type A { a: Int } type B { b: Int }"),
			expected = listOf("There can be only one mutation type in schema."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Root-Operation-Types
	@Test
	fun duplicateQueryTypeAcrossTwoExtensions_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("extend schema { query: A } extend schema { query: B } type A { a: Int } type B { b: Int }"),
			expected = listOf("There can be only one query type in schema."),
		)
	}

	// One error per repeat beyond the first, matching the `validateLoneSchemaDefinition` convention above.
	// https://spec.graphql.org/draft/#sec-Root-Operation-Types
	@Test
	fun everyRepeatOfOneOperationTypeBeyondTheFirst_isReported() {
		assertEquals(
			actual = buildErrors("schema { query: A query: B query: C } type A { a: Int } type B { b: Int } type C { c: Int }"),
			expected = listOf("There can be only one query type in schema.", "There can be only one query type in schema."),
		)
	}

	// The error names both the first declaration and the repeat, which is the two-node shape upstream's `locations`
	// carry.
	// https://spec.graphql.org/draft/#sec-Root-Operation-Types
	@Test
	fun duplicateOperationTypeError_carriesBothDeclarations() {
		val document = GDocument.parse("schema { query: A query: B } type A { a: Int } type B { b: Int }").valueOrThrow()
		val exception = assertFailsWith<GErrorException> { GSchema(document) }

		assertEquals(actual = exception.errors.single().nodes.size, expected = 2)
	}
}
