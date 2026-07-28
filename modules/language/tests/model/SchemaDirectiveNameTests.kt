/*
 * Two directive definitions of the same name are a structural problem, not a spec-rule violation: nothing can say
 * which of them a `@d` in a document means. graphql-js refuses it while *building* the schema rather than from
 * `validateSchema()`, and so does fluid — matching upstream's placement, and fluid's own precedent for the other
 * problems the `GSchema` factory refuses.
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

private fun buildErrors(sdl: String): List<String> {
	val document = GDocument.parse(sdl).valueOrThrow()
	val exception = assertFailsWith<GErrorException> { GSchema(document) }

	return exception.errors.map { it.message }
}

// https://spec.graphql.org/draft/#sec-Type-System.Directives
class SchemaDirectiveNameTests {

	@Test
	fun duplicateDirectiveName_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Query { x: Int } directive @d on FIELD directive @d on OBJECT"),
			expected = listOf("There can be only one directive named \"@d\"."),
		)
	}

	// One error per definition beyond the first, as upstream reports.
	@Test
	fun everyDuplicateOfOneDirectiveName_isReported() {
		assertEquals(
			actual = buildErrors("type Query { x: Int } directive @d on FIELD directive @d on OBJECT directive @d on SCALAR"),
			expected = listOf("There can be only one directive named \"@d\".", "There can be only one directive named \"@d\"."),
		)
	}

	@Test
	fun duplicatesOfSeveralDirectiveNames_areAllReported() {
		assertEquals(
			actual = buildErrors("type Query { x: Int } directive @d on FIELD directive @d on OBJECT directive @e on FIELD directive @e on OBJECT"),
			expected = listOf("There can be only one directive named \"@d\".", "There can be only one directive named \"@e\"."),
		)
	}

	// Collected into the same aggregate as the other structural checks, because upstream reports both from one throw —
	// and in document order, so the reference written above the duplicate definition is reported first. Upstream runs
	// every SDL rule in a single traversal; grouping the aggregate by rule instead was the divergence.
	@Test
	fun duplicateDirectiveAndDanglingTypeReference_areReportedInDocumentOrder() {
		assertEquals(
			actual = buildErrors("type Query { x: Missing } directive @d on FIELD directive @d on OBJECT"),
			expected = listOf("Unknown type \"Missing\".", "There can be only one directive named \"@d\"."),
		)
		assertEquals(
			actual = buildErrors("directive @d on FIELD directive @d on OBJECT type Query { x: Missing }"),
			expected = listOf("There can be only one directive named \"@d\".", "Unknown type \"Missing\"."),
		)
	}

	@Test
	fun duplicateDirectiveNameError_carriesTheOffendingNode() {
		val document = GDocument.parse("type Query { x: Int } directive @d on FIELD directive @d on OBJECT").valueOrThrow()
		val exception = assertFailsWith<GErrorException> { GSchema(document) }

		assertTrue(exception.errors.single().nodes.isNotEmpty(), "expected the error to point at the offending directive name")
	}

	// Replacing a built-in directive is legal — the specified definition is simply not added — so a single
	// declaration of `@skip` is not a duplicate of the built-in one.
	@Test
	fun redefiningABuiltinDirectiveOnce_isAccepted() {
		val document = GDocument.parse("type Query { x: Int } directive @skip on FIELD").valueOrThrow()
		val schema = GSchema(document)

		assertEquals(actual = schema.directiveDefinitions.count { it.name == "skip" }, expected = 1)
	}

	@Test
	fun redefiningABuiltinDirectiveTwice_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Query { x: Int } directive @skip on FIELD directive @skip on OBJECT"),
			expected = listOf("There can be only one directive named \"@skip\"."),
		)
	}

	@Test
	fun distinctDirectiveNames_areAccepted() {
		val document = GDocument.parse("type Query { x: Int } directive @d on FIELD directive @e on OBJECT").valueOrThrow()
		val schema = GSchema(document)

		assertEquals(actual = schema.directiveDefinitions.count { it.name == "d" || it.name == "e" }, expected = 2)
	}
}
