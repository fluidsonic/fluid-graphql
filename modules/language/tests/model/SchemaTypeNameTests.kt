/*
 * A duplicate or reserved type name is a structural problem the `GSchema` factory refuses, alongside the duplicate
 * directive names, orphan type extensions, surplus schema definitions and dangling type references it also refuses.
 * All of them report into one list, so a document with several structural problems yields all of them from one throw
 * and in document order — the way upstream's `validateSDL` produces them from its single traversal.
 *
 * `ReservedTypeNameTests` covers the `GLanguage.isReservedTypeName` predicate that answers what is refused; this
 * covers what the factory reports and in which order.
 *
 * Every message upstream also produces was produced by executing graphql@17.0.2. Refusing a reserved type name at
 * all is deliberately stricter than upstream, which reports a `__`-prefixed name from `validateSchema()` and drops an
 * SDL redefinition of a built-in scalar silently; only fluid's placement of those two is being pinned here.
 */
package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GErrorException
import io.fluidsonic.graphql.GSchema
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private fun buildErrors(sdl: String): List<String> {
	val document = GDocument.parse(sdl).valueOrThrow()
	val exception = assertFailsWith<GErrorException> { GSchema(document) }

	return exception.errors.map { it.message }
}

// https://spec.graphql.org/draft/#sec-Schema
class SchemaTypeNameTests {

	// One error per definition beyond the first, as upstream reports — three definitions of one name are two repeats.
	@Test
	fun everyDefinitionOfOneTypeNameBeyondTheFirst_isReported() {
		assertEquals(
			actual = buildErrors("type Foo { a: Int } type Foo { b: Int } type Foo { c: Int } type Query { x: Foo }"),
			expected = listOf("There can be only one type named \"Foo\".", "There can be only one type named \"Foo\"."),
		)
	}

	@Test
	fun duplicateTypeName_isReportedBeforeTheReferencesOfItsOwnDefinition() {
		assertEquals(
			actual = buildErrors("type Foo { a: Int } type Foo { b: Missing } type Query { x: Foo }"),
			expected = listOf("There can be only one type named \"Foo\".", "Unknown type \"Missing\"."),
		)
	}

	// The hole this closes: the name check used to throw on the first problem it found and discard every other
	// structural problem of the document.
	@Test
	fun everyStructuralProblem_isReportedFromOneThrow() {
		assertEquals(
			actual = buildErrors(
				"""
				extend type Nope { y: Missing }
				type Foo { a: Int }
				type Foo { b: Int }
				directive @d on FIELD
				directive @d on OBJECT
				type Query { q: Gone }
				""".trimIndent(),
			),
			expected = listOf(
				"Cannot extend type \"Nope\" because it is not defined.",
				"Unknown type \"Missing\".",
				"There can be only one type named \"Foo\".",
				"There can be only one directive named \"@d\".",
				"Unknown type \"Gone\".",
			),
		)
	}

	@Test
	fun introspectionPrefixedTypeName_isReportedAlongsideTheOtherStructuralProblems() {
		assertEquals(
			actual = buildErrors("type __Foo { a: Int } type Query { q: Gone }"),
			expected = listOf(
				"Name \"__Foo\" must not begin with \"__\", which is reserved by GraphQL introspection.",
				"Unknown type \"Gone\".",
			),
		)
	}

	// A reserved name is still a name that can be declared twice. Upstream reports both kinds for
	// `type __Foo` ×3 — `validateSDL` gives one duplicate per repeat and `validateSchema` gives the reserved name
	// once — so the reserved report belongs to the first declaration and every later one is a repeat.
	@Test
	fun everyDefinitionOfOneReservedTypeNameBeyondTheFirst_isReportedAsADuplicate() {
		assertEquals(
			actual = buildErrors("type __Foo { a: Int } type __Foo { b: Int } type __Foo { c: Int } type Query { x: Int }"),
			expected = listOf(
				"Name \"__Foo\" must not begin with \"__\", which is reserved by GraphQL introspection.",
				"There can be only one type named \"__Foo\".",
				"There can be only one type named \"__Foo\".",
			),
		)
	}

	// Upstream reports the two repeats alone here, because it does not refuse an SDL redefinition of a built-in
	// scalar at all; the first-declaration report is fluid's deliberate addition, the two repeats are upstream's.
	@Test
	fun everyRedefinitionOfOneBuiltinScalarBeyondTheFirst_isReportedAsADuplicate() {
		assertEquals(
			actual = buildErrors("scalar Int scalar Int scalar Int type Query { x: Int }"),
			expected = listOf(
				"Cannot redefine built-in scalar type \"Int\".",
				"There can be only one type named \"Int\".",
				"There can be only one type named \"Int\".",
			),
		)
	}

	@Test
	fun builtinScalarRedefinition_isReportedAlongsideTheOtherStructuralProblems() {
		assertEquals(
			actual = buildErrors("scalar String type Query { q: Gone }"),
			expected = listOf(
				"Cannot redefine built-in scalar type \"String\".",
				"Unknown type \"Gone\".",
			),
		)
	}

	@Test
	fun typeNameError_carriesTheOffendingNode() {
		val document = GDocument.parse("type Foo { a: Int } type Foo { b: Int } type Query { x: Foo }").valueOrThrow()
		val exception = assertFailsWith<GErrorException> { GSchema(document) }

		assertEquals(actual = exception.errors.count { it.nodes.isNotEmpty() }, expected = 1)
	}

	@Test
	fun distinctTypeNames_areAccepted() {
		val schema = GSchema(GDocument.parse("type Foo { a: Int } type Bar { b: Int } type Query { f: Foo b: Bar }").valueOrThrow())

		assertEquals(actual = schema.resolveType("Foo")?.name, expected = "Foo")
	}
}
