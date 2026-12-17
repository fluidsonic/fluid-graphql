/*
 * An `extend` definition with nothing to extend is a structural problem, not a spec-rule violation: there is no
 * definition for the extension's members to join. graphql-js refuses it while *building* the schema rather than
 * from `validateSchema()`, and so does fluid — matching upstream's placement, and fluid's own precedent for the
 * other problems the `GSchema` factory refuses.
 *
 * A built-in scalar counts as undefined here, exactly as upstream reports it: the check reads the document, and
 * the document is where a definition would have to be.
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

// https://spec.graphql.org/draft/#sec-Type-Extensions
class SchemaTypeExtensionTargetTests {

	@Test
	fun extendingUndefinedObjectType_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Query { a: String } extend type Nope { b: String }"),
			expected = listOf("Cannot extend type \"Nope\" because it is not defined."),
		)
	}

	@Test
	fun extendingUndefinedInterface_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Query { a: String } extend interface Nope { b: String }"),
			expected = listOf("Cannot extend type \"Nope\" because it is not defined."),
		)
	}

	// §3.8.3 clause 1 — "The named type must already be defined and must be a Union type."
	// https://spec.graphql.org/draft/#sec-Union-Extensions.Type-Validation
	@Test
	fun extendingUndefinedUnion_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type A { x: String } type Query { a: A } extend union Nope = A"),
			expected = listOf("Cannot extend type \"Nope\" because it is not defined."),
		)
	}

	@Test
	fun extendingUndefinedEnum_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Query { a: String } extend enum Nope { X }"),
			expected = listOf("Cannot extend type \"Nope\" because it is not defined."),
		)
	}

	@Test
	fun extendingUndefinedInputObject_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Query { a: String } extend input Nope { b: String }"),
			expected = listOf("Cannot extend type \"Nope\" because it is not defined."),
		)
	}

	@Test
	fun extendingUndefinedScalar_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Query { a: String } extend scalar Nope @onScalar"),
			expected = listOf("Cannot extend type \"Nope\" because it is not defined."),
		)
	}

	@Test
	fun extendingBuiltinScalar_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Query { a: Int } extend scalar Int @onScalar"),
			expected = listOf("Cannot extend type \"Int\" because it is not defined."),
		)
	}

	@Test
	fun extendingBuiltinScalarAsObjectType_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Query { a: Int } extend type Int { b: String }"),
			expected = listOf("Cannot extend type \"Int\" because it is not defined."),
		)
	}

	@Test
	fun objectExtensionOfInputObject_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("input In { a: String } type Query { f(i: In): String } extend type In { b: String }"),
			expected = listOf("Cannot extend non-object type \"In\"."),
		)
	}

	@Test
	fun objectExtensionOfInterface_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("interface I { a: String } type Query { f: String } extend type I { b: String }"),
			expected = listOf("Cannot extend non-object type \"I\"."),
		)
	}

	@Test
	fun objectExtensionOfScalar_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("scalar S type Query { f: S } extend type S { b: String }"),
			expected = listOf("Cannot extend non-object type \"S\"."),
		)
	}

	// §3.10.2 requirement 1 — "The named type must already be defined and must be an Input Object type."
	// https://spec.graphql.org/draft/#sec-Input-Object-Extensions.Type-Validation
	@Test
	fun inputObjectExtensionOfObjectType_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Foo { a: String } type Query { f: Foo } extend input Foo { b: String }"),
			expected = listOf("Cannot extend non-input object type \"Foo\"."),
		)
	}

	@Test
	fun interfaceExtensionOfObjectType_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Foo { a: String } type Query { f: Foo } extend interface Foo { b: String }"),
			expected = listOf("Cannot extend non-interface type \"Foo\"."),
		)
	}

	@Test
	fun enumExtensionOfObjectType_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Foo { a: String } type Query { f: Foo } extend enum Foo { X }"),
			expected = listOf("Cannot extend non-enum type \"Foo\"."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Union-Extensions.Type-Validation
	@Test
	fun unionExtensionOfObjectType_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Foo { a: String } type Query { f: Foo } extend union Foo = Foo"),
			expected = listOf("Cannot extend non-union type \"Foo\"."),
		)
	}

	@Test
	fun scalarExtensionOfObjectType_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Foo { a: String } type Query { f: Foo } extend scalar Foo @onScalar"),
			expected = listOf("Cannot extend non-scalar type \"Foo\"."),
		)
	}

	// One error per written extension, as upstream reports one per occurrence rather than one per missing name.
	@Test
	fun everyOrphanExtension_isReported() {
		assertEquals(
			actual = buildErrors("type Query { a: String } extend type Nope { b: String } extend enum Other { X }"),
			expected = listOf(
				"Cannot extend type \"Nope\" because it is not defined.",
				"Cannot extend type \"Other\" because it is not defined.",
			),
		)
	}

	@Test
	fun theSameOrphanName_isReportedPerOccurrence() {
		assertEquals(
			actual = buildErrors("type Query { a: String } extend type Nope { b: String } extend type Nope { c: String }"),
			expected = listOf(
				"Cannot extend type \"Nope\" because it is not defined.",
				"Cannot extend type \"Nope\" because it is not defined.",
			),
		)
	}

	// The hole an orphan extension used to open: it was discarded before type references were checked, so the
	// reference it wrote was never seen. Upstream reports both problems and now so does fluid.
	@Test
	fun orphanExtensionCarryingADanglingReference_reportsBothProblems() {
		assertEquals(
			actual = buildErrors("type Query { a: String } extend type Nope { y: Missing }"),
			expected = listOf(
				"Cannot extend type \"Nope\" because it is not defined.",
				"Unknown type \"Missing\".",
			),
		)
	}

	// Upstream appends its `Did you mean …?` clause to this message too, but from a narrower pool than the unknown-type
	// message uses: only the type names the *document* defines, whatever their kind.
	@Test
	fun orphanExtension_suggestsACloseTypeName() {
		assertEquals(
			actual = buildErrors("type Foo { a: Int } extend type Fooo { b: Int } type Query { x: Foo }"),
			expected = listOf("Cannot extend type \"Fooo\" because it is not defined. Did you mean \"Foo\"?"),
		)
	}

	@Test
	fun orphanExtension_suggestsATypeOfAnyKind() {
		assertEquals(
			actual = buildErrors("input Fooo { a: Int } extend type Foo { b: Int } type Query { x: Int }"),
			expected = listOf("Cannot extend type \"Foo\" because it is not defined. Did you mean \"Fooo\"?"),
		)
	}

	// A built-in scalar and an introspection type are not among the document's definitions, so neither is suggested —
	// which is why extending `Int` names no alternative even though `Int` is a type the schema has.
	@Test
	fun orphanExtension_suggestsNoBuiltinScalarOrIntrospectionType() {
		assertEquals(
			actual = buildErrors("type Foo { a: Int } extend type Strin { b: Int } type Query { x: Foo }"),
			expected = listOf("Cannot extend type \"Strin\" because it is not defined."),
		)
		assertEquals(
			actual = buildErrors("type Foo { a: Int } extend type Type { b: Int } type Query { x: Foo }"),
			expected = listOf("Cannot extend type \"Type\" because it is not defined."),
		)
	}

	@Test
	fun kindMismatch_suggestsNothing() {
		assertEquals(
			actual = buildErrors("scalar Fooo type Foo { a: Int } extend enum Foo { A } type Query { x: Foo }"),
			expected = listOf("Cannot extend non-enum type \"Foo\"."),
		)
	}

	@Test
	fun extensionTargetError_carriesTheOffendingNode() {
		val document = GDocument.parse("type Query { a: String } extend type Nope { b: String }").valueOrThrow()
		val exception = assertFailsWith<GErrorException> { GSchema(document) }

		assertTrue(exception.errors.single().nodes.isNotEmpty(), "expected the error to point at the offending extension's name")
	}

	@Test
	fun matchingExtensions_build() {
		val document = GDocument.parse(
			"""
			scalar S
			enum E { A }
			input In { a: String }
			interface I { a: String }
			type Foo implements I { a: String }
			union U = Foo
			type Query { f: Foo u: U e: E s: S x(i: In): String }
			extend scalar S @onScalar
			extend enum E { B }
			extend input In { b: Int }
			extend interface I { b: Int }
			extend type Foo { b: Int }
			extend union U = Query
			""".trimIndent(),
		).valueOrThrow()

		assertEquals(actual = GSchema(document).resolveType("Foo")?.name, expected = "Foo")
	}
}
