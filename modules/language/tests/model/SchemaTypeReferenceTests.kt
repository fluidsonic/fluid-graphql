/*
 * A type reference naming no definition is a structural problem, not a spec-rule violation: nothing downstream
 * can say what the reference means. graphql-js refuses it while *building* the schema rather than from
 * `validateSchema()`, and so does fluid — matching upstream's placement, and fluid's own precedent for the other
 * problems the `GSchema` factory refuses.
 *
 * Every message below was produced by executing graphql@17.0.2.
 */
package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GErrorException
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.validate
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

// https://spec.graphql.org/draft/#sec-Type-References.Semantics
class SchemaTypeReferenceTests {

	@Test
	fun danglingFieldType_throwsFromFactory() {
		assertEquals(actual = buildErrors("type Query { x: Missing }"), expected = listOf("Unknown type \"Missing\"."))
	}

	@Test
	fun danglingWrappedFieldType_throwsOnceFromFactory() {
		assertEquals(actual = buildErrors("type Query { x: [Missing!]! }"), expected = listOf("Unknown type \"Missing\"."))
	}

	@Test
	fun danglingFieldArgumentType_throwsFromFactory() {
		assertEquals(actual = buildErrors("type Query { x(a: Missing): Int }"), expected = listOf("Unknown type \"Missing\"."))
	}

	@Test
	fun danglingInputFieldType_throwsFromFactory() {
		assertEquals(actual = buildErrors("type Query { x(a: In): Int } input In { a: Missing }"), expected = listOf("Unknown type \"Missing\"."))
	}

	@Test
	fun danglingImplementsReference_throwsFromFactory() {
		assertEquals(actual = buildErrors("type Query { x: Int } type T implements Missing { a: Int }"), expected = listOf("Unknown type \"Missing\"."))
	}

	@Test
	fun danglingUnionMember_throwsFromFactory() {
		assertEquals(actual = buildErrors("type Query { u: U } union U = Missing"), expected = listOf("Unknown type \"Missing\"."))
	}

	@Test
	fun danglingDirectiveArgumentType_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Query { x: Int } directive @d(a: Missing) on FIELD"),
			expected = listOf("Unknown type \"Missing\"."),
		)
	}

	@Test
	fun danglingReferenceInAnUnusedType_throwsFromFactory() {
		assertEquals(actual = buildErrors("type Query { x: Int } type Unused { y: Missing }"), expected = listOf("Unknown type \"Missing\"."))
	}

	@Test
	fun danglingReferenceInATypeExtension_throwsFromFactory() {
		assertEquals(actual = buildErrors("type Query { x: Int } extend type Query { y: Missing }"), expected = listOf("Unknown type \"Missing\"."))
	}

	@Test
	fun danglingRootOperationType_throwsFromFactory() {
		assertEquals(actual = buildErrors("schema { query: Missing }"), expected = listOf("Unknown type \"Missing\"."))
	}

	@Test
	fun danglingRootOperationTypeOfASchemaExtension_throwsFromFactory() {
		assertEquals(
			actual = buildErrors("type Query { x: Int } schema { query: Query } extend schema { mutation: Missing }"),
			expected = listOf("Unknown type \"Missing\"."),
		)
	}

	// One error per written reference, as upstream reports one per occurrence rather than one per missing name.
	@Test
	fun everyDanglingReference_isReported() {
		assertEquals(
			actual = buildErrors("type Query { x: Missing y: Absent }"),
			expected = listOf("Unknown type \"Missing\".", "Unknown type \"Absent\"."),
		)
	}

	@Test
	fun theSameDanglingName_isReportedPerOccurrence() {
		assertEquals(
			actual = buildErrors("type Query { x: Missing y: Missing }"),
			expected = listOf("Unknown type \"Missing\".", "Unknown type \"Missing\"."),
		)
	}

	// Reported where they are written, not grouped by the kind of definition that wrote them: the extension comes
	// first in the document, so its reference is reported first.
	@Test
	fun danglingReferences_areReportedInDocumentOrder() {
		assertEquals(
			actual = buildErrors("extend type Query { y: Missing } type Query { x: Absent }"),
			expected = listOf("Unknown type \"Missing\".", "Unknown type \"Absent\"."),
		)
	}

	@Test
	fun danglingReferencesOfEveryDefinitionKind_areReportedInDocumentOrder() {
		assertEquals(
			actual = buildErrors(
				"""
				schema { query: Gone1 }
				type Query { x: Gone2 }
				extend type Query { y: Gone3 }
				directive @d(z: Gone4) on FIELD
				extend schema { mutation: Gone5 }
				""".trimIndent(),
			),
			expected = listOf(
				"Unknown type \"Gone1\".",
				"Unknown type \"Gone2\".",
				"Unknown type \"Gone3\".",
				"Unknown type \"Gone4\".",
				"Unknown type \"Gone5\".",
			),
		)
	}

	// Upstream appends its `Did you mean …?` clause to this message, from a pool of the document's type names plus
	// the built-in scalars and the introspection types. See `NameSuggestionTests` for the ranking itself.
	@Test
	fun danglingReference_suggestsACloseTypeName() {
		assertEquals(
			actual = buildErrors("type Foo { a: Int } type Query { x: Two }"),
			expected = listOf("Unknown type \"Two\". Did you mean \"Foo\"?"),
		)
	}

	@Test
	fun danglingReference_suggestsAnIntrospectionTypeName() {
		assertEquals(actual = buildErrors("type Query { x: Type }"), expected = listOf("Unknown type \"Type\". Did you mean \"__Type\"?"))
	}

	@Test
	fun danglingReference_suggestsABuiltinScalarName() {
		assertEquals(actual = buildErrors("type Query { x: Strin }"), expected = listOf("Unknown type \"Strin\". Did you mean \"String\"?"))
	}

	@Test
	fun danglingReference_suggestsSeveralCloseNamesWithASerialComma() {
		assertEquals(
			actual = buildErrors("type Note { a: Int } type Node { a: Int } type Rope { a: Int } type Query { x: Nope }"),
			expected = listOf("Unknown type \"Nope\". Did you mean \"Node\", \"Note\", or \"Rope\"?"),
		)
	}

	@Test
	fun danglingReference_suggestsEveryKindOfDefinedType() {
		assertEquals(
			actual = buildErrors("input Inp { a: Int } enum Enm { A } interface Ifc { a: Int } type Query { x: Inq }"),
			expected = listOf("Unknown type \"Inq\". Did you mean \"Inp\", \"Int\", \"Enm\", \"ID\", or \"Ifc\"?"),
		)
	}

	@Test
	fun danglingReference_namesAtMostFiveSuggestions() {
		assertEquals(
			actual = buildErrors(
				"""
				type Fooa { a: Int }
				type Foob { a: Int }
				type Fooc { a: Int }
				type Food { a: Int }
				type Fooe { a: Int }
				type Foof { a: Int }
				type Query { x: Foo }
				""".trimIndent(),
			),
			expected = listOf("Unknown type \"Foo\". Did you mean \"Fooa\", \"Foob\", \"Fooc\", \"Food\", or \"Fooe\"?"),
		)
	}

	@Test
	fun danglingReference_suggestsNothingWhenNoNameIsClose() {
		assertEquals(actual = buildErrors("type Foo { a: Int } type Query { x: Missing }"), expected = listOf("Unknown type \"Missing\"."))
	}

	@Test
	fun danglingReferenceError_carriesTheOffendingNode() {
		val document = GDocument.parse("type Query { x: Missing }").valueOrThrow()
		val exception = assertFailsWith<GErrorException> { GSchema(document) }

		assertTrue(exception.errors.single().nodes.isNotEmpty(), "expected the error to point at the offending type reference")
	}

	// A built-in scalar and an introspection type are always available, whether or not the document defines them.
	@Test
	fun builtinScalarAndIntrospectionTypeReferences_areResolvable() {
		val schema = schemaOf("type Query { f: Float t: __Type }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// The conventional root type names are not references: a document with no `Query` type builds, and the missing
	// root operation type is reported by validation instead.
	@Test
	fun theConventionalRootTypeName_isNotADanglingReference() {
		val schema = schemaOf("type Foo { x: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Query root type must be provided."),
		)
	}
}
