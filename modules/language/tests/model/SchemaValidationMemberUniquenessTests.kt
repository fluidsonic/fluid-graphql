/*
 * A member declared twice — a field, an input field, an enum value, an argument — is reported by
 * `GSchema.validate()`, as it is by graphql-js's `validateSDL()` inside `buildSchema()`.
 *
 * The check runs over the document's definitions and extensions rather than over the merged schema: merging
 * replaces a colliding member in place, so `extend type Foo { seven: Int }` over a base `seven: String` leaves
 * a single `seven` behind and a post-merge check could never see the collision the message names.
 *
 * Every message below was produced by executing graphql@17.0.2.
 */
package testing

import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun schemaOf(sdl: String): GSchema = GSchema.parse(sdl).valueWithoutErrorsOrThrow()

// https://spec.graphql.org/draft/#sec-Objects.Type-Validation
// https://spec.graphql.org/draft/#sec-Interfaces.Type-Validation
// https://spec.graphql.org/draft/#sec-Enums.Type-Validation
// https://spec.graphql.org/draft/#sec-Input-Objects.Type-Validation
// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Enum-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Input-Object-Extensions.Type-Validation
class SchemaValidationMemberUniquenessTests {

	@Test
	fun duplicateFieldInOneDefinition_failsValidation() {
		val schema = schemaOf("type Query { a: String a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Field \"Query.a\" can only be defined once."),
		)
	}

	// The case a post-merge check cannot see: the extension's field replaces the base one, so the merged type
	// declares `seven` exactly once.
	@Test
	fun duplicateFieldAcrossDefinitionAndExtension_failsValidation() {
		val schema = schemaOf("type Foo { seven: String } extend type Foo { seven: Int } type Query { f: Foo }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Field \"Foo.seven\" can only be defined once."),
		)
	}

	@Test
	fun duplicateFieldAcrossTwoExtensions_failsValidation() {
		val schema = schemaOf("type Foo { one: String } extend type Foo { seven: Int } extend type Foo { seven: Boolean } type Query { f: Foo }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Field \"Foo.seven\" can only be defined once."),
		)
	}

	@Test
	fun duplicateInterfaceFieldInOneDefinition_failsValidation() {
		val schema = schemaOf("interface I { a: String a: Int } type Query { f: String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Field \"I.a\" can only be defined once."),
		)
	}

	@Test
	fun duplicateInterfaceFieldAcrossDefinitionAndExtension_failsValidation() {
		val schema = schemaOf("interface I { a: String } extend interface I { a: Int } type Query { f: String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Field \"I.a\" can only be defined once."),
		)
	}

	// §3.7.5 requirement 6 — an interface field's arguments must be unique within that field.
	// https://spec.graphql.org/draft/#sec-Interfaces.Type-Validation
	@Test
	fun duplicateInterfaceFieldArgument_failsValidation() {
		val schema = schemaOf("type Query { x: Int } interface I { f(a: String, a: Int): String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Argument \"I.f(a:)\" can only be defined once."),
		)
	}

	// §3.7.6 clause 2 — "All fields of an Interface type extension must have unique names": the *within one
	// extension* reading, distinct from the definition-plus-extension case above.
	// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
	@Test
	fun duplicateFieldWithinOneInterfaceExtension_failsValidation() {
		val schema = schemaOf("type Query { a: I } interface I { x: Int } extend interface I { y: Int y: Int } type T implements I { x: Int y: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Field \"I.y\" can only be defined once."),
		)
	}

	// An input field is reported as a "Field" too, which is why the message does not name the kind.
	@Test
	fun duplicateInputFieldInOneDefinition_failsValidation() {
		val schema = schemaOf("input In { a: String a: Int } type Query { f(i: In): String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Field \"In.a\" can only be defined once."),
		)
	}

	// §3.10.2 requirement 3 — a field the definition and an extension both declare.
	// https://spec.graphql.org/draft/#sec-Input-Object-Extensions.Type-Validation
	@Test
	fun duplicateInputFieldAcrossDefinitionAndExtension_failsValidation() {
		val schema = schemaOf("input In { a: String } extend input In { a: Int } type Query { f(i: In): String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Field \"In.a\" can only be defined once."),
		)
	}

	// §3.10.2 requirement 2 — the *within one extension* reading of the same rule.
	// https://spec.graphql.org/draft/#sec-Input-Object-Extensions.Type-Validation
	@Test
	fun duplicateInputFieldWithinOneExtension_failsValidation() {
		val schema = schemaOf("input In { a: String } extend input In { b: Int b: Int } type Query { f(i: In): String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Field \"In.b\" can only be defined once."),
		)
	}

	@Test
	fun duplicateEnumValueInOneDefinition_failsValidation() {
		val schema = schemaOf("enum E { A A } type Query { f: E }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Enum value \"E.A\" can only be defined once."),
		)
	}

	// https://spec.graphql.org/draft/#sec-Enum-Extensions.Type-Validation
	@Test
	fun duplicateEnumValueAcrossDefinitionAndExtension_failsValidation() {
		val schema = schemaOf("enum E { A B } extend enum E { A } type Query { f: E }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Enum value \"E.A\" can only be defined once."),
		)
	}

	// "All values of an Enum type extension must be unique" — the *within one extension* reading, distinct from the
	// definition-plus-extension case above. graphql@17.0.2 answers the same message from validateSDL.
	// https://spec.graphql.org/draft/#sec-Enum-Extensions.Type-Validation
	@Test
	fun duplicateEnumValueWithinOneExtension_failsValidation() {
		val schema = schemaOf("enum E { A } extend enum E { X X } type Query { f: E }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Enum value \"E.X\" can only be defined once."),
		)
	}

	@Test
	fun duplicateFieldArgument_failsValidation() {
		val schema = schemaOf("type Query { f(a: String, a: Int): String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Argument \"Query.f(a:)\" can only be defined once."),
		)
	}

	@Test
	fun duplicateFieldArgumentInAnExtension_failsValidation() {
		val schema = schemaOf("type Foo { g: String } extend type Foo { f(a: Int, a: String): String } type Query { x: Foo }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Argument \"Foo.f(a:)\" can only be defined once."),
		)
	}

	@Test
	fun duplicateDirectiveArgument_failsValidation() {
		val schema = schemaOf("directive @d(a: String, a: Int) on FIELD type Query { f: String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Argument \"@d(a:)\" can only be defined once."),
		)
	}

	// An argument is the one member reported once per duplicated *name* rather than once per repeat: upstream's
	// `UniqueArgumentDefinitionNamesRule` groups the argument nodes by name and reports each group that holds more
	// than one, where its field, enum-value and input-field rules report every repeat.
	@Test
	fun repeatedArgumentName_isReportedOncePerName() {
		val schema = schemaOf("type Query { f(a: Int, a: Int, a: Int): Int } directive @d(b: Int, b: Int, b: Int) on FIELD")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Argument \"Query.f(a:)\" can only be defined once.",
				"Argument \"@d(b:)\" can only be defined once.",
			),
		)
	}

	@Test
	fun twoRepeatedArgumentNamesOfOneField_areReportedOnceEach() {
		val schema = schemaOf("type Query { f(a: Int, a: Int, b: Int, b: Int, b: Int): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Argument \"Query.f(a:)\" can only be defined once.",
				"Argument \"Query.f(b:)\" can only be defined once.",
			),
		)
	}

	// One error per repeated occurrence, not one per repeated name: three declarations of `a` are two repeats.
	@Test
	fun everyRepeatedOccurrence_isReported() {
		val schema = schemaOf("type Query { a: String a: Int a: Boolean }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Field \"Query.a\" can only be defined once.",
				"Field \"Query.a\" can only be defined once.",
			),
		)
	}

	@Test
	fun duplicateMembers_areReportedInTypeDefinitionOrder() {
		val schema = schemaOf("type Zeta { z: String z: Int } type Alpha { a: String a: Int } type Query { f: Zeta g: Alpha }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Field \"Zeta.z\" can only be defined once.",
				"Field \"Alpha.a\" can only be defined once.",
			),
		)
	}

	// Field names are checked for the whole type before any field's arguments are, which is the order upstream's
	// two separate SDL rules produce.
	@Test
	fun duplicateFieldNames_areReportedBeforeDuplicateArgumentNames() {
		val schema = schemaOf("type Query { f(a: String, a: Int): String b: String b: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Field \"Query.b\" can only be defined once.",
				"Argument \"Query.f(a:)\" can only be defined once.",
			),
		)
	}

	// The directive definition comes first because it is written first — see the document-order test below for the
	// document that tells that apart from "directive definitions are validated first".
	@Test
	fun duplicateDirectiveArgumentWrittenFirst_isReportedFirst() {
		val schema = schemaOf("directive @d(a: String, a: Int) on FIELD type Query { f: String f: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Argument \"@d(a:)\" can only be defined once.",
				"Field \"Query.f\" can only be defined once.",
			),
		)
	}

	// Upstream runs every uniqueness rule in one traversal of the document, so a duplicate is reported where it is
	// written — a directive definition does not come first for being a directive definition.
	@Test
	fun duplicateNames_areReportedInDocumentOrder() {
		val schema = schemaOf("type Query { f: String f: Int } directive @d(a: String, a: Int) on FIELD")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Field \"Query.f\" can only be defined once.",
				"Argument \"@d(a:)\" can only be defined once.",
			),
		)
	}

	// Per declaring node, the type's member names are checked before that node's field arguments — so a definition
	// and an extension of one type interleave rather than grouping by kind of problem.
	@Test
	fun duplicatesOfOneType_areReportedPerDeclaringNode() {
		val schema = schemaOf("type Foo { f(a: Int, a: Int): Int } extend type Foo { f(a: Int, a: Int): Int } type Query { x: Foo }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Argument \"Foo.f(a:)\" can only be defined once.",
				"Field \"Foo.f\" can only be defined once.",
				"Argument \"Foo.f(a:)\" can only be defined once.",
			),
		)
	}

	// A type's own extension is reported where the extension is written, not alongside the type's definition.
	@Test
	fun duplicatesOfTwoTypes_interleaveWithTheirExtensions() {
		val schema = schemaOf("type A { x: Int x: Int } type B { y: Int y: Int } extend type A { x: Int } type Query { a: A b: B }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Field \"A.x\" can only be defined once.",
				"Field \"B.y\" can only be defined once.",
				"Field \"A.x\" can only be defined once.",
			),
		)
	}

	// Uniqueness is an SDL rule upstream, which `buildSchema` runs to completion before `validateSchema` ever sees the
	// schema — so every duplicate precedes every rule read off the built schema, whatever the document order.
	@Test
	fun duplicateNames_areReportedBeforeEverySchemaRuleViolation() {
		val schema = schemaOf("type Obj type Query { a: Int a: String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Field \"Query.a\" can only be defined once.",
				"Type Obj must define one or more fields.",
			),
		)
	}

	@Test
	fun duplicateMemberError_carriesTheOffendingNode() {
		val schema = schemaOf("type Query { a: String a: Int }")

		assertTrue(schema.validate().single().nodes.isNotEmpty(), "expected the error to point at the offending member")
	}

	// Upstream reports a repeat with both the declaration it repeats and the repeat itself — `nodes: [firstNameNode,
	// thisNameNode]` — so each error renders two location blocks and the reader can see what the repeat collides
	// with. Every repeat names the same first declaration, which is why column 14 appears in both errors below.
	@Test
	fun everyRepeatedOccurrence_pointsAtTheFirstDeclarationAndItself() {
		val schema = schemaOf("type Query { a: String a: Int a: Boolean }")

		assertEquals(
			actual = schema.validate().map { error -> error.nodes.map { it.origin?.column } },
			expected = listOf(listOf(14, 24), listOf(14, 31)),
		)
	}

	// An extension's repeat collides with the declaration in the definition, which is a different node of the
	// document — the pair has to span both.
	@Test
	fun repeatedOccurrenceInAnExtension_pointsAtTheDeclarationItCollidesWith() {
		val schema = schemaOf("type Foo { a: Int } extend type Foo { a: String } type Query { f: Foo }")

		assertEquals(
			actual = schema.validate().map { error -> error.nodes.map { it.origin?.column } },
			expected = listOf(listOf(12, 39)),
		)
	}

	// The enum-value and input-field rules report per repeat like the field rule, so they carry the same pair.
	@Test
	fun repeatedEnumValueAndInputField_pointAtTheFirstDeclarationAndThemselves() {
		assertEquals(
			actual = schemaOf("enum E { A A A } type Query { f: E }").validate().map { error -> error.nodes.map { it.origin?.column } },
			expected = listOf(listOf(10, 12), listOf(10, 14)),
		)
		assertEquals(
			actual = schemaOf("input In { a: Int a: String } type Query { f(i: In): Int }").validate()
				.map { error -> error.nodes.map { it.origin?.column } },
			expected = listOf(listOf(12, 19)),
		)
	}

	@Test
	fun distinctMemberNames_areValid() {
		val schema = schemaOf(
			"""
			directive @d(a: String, b: Int) on FIELD
			enum E { A B }
			input In { a: String b: Int }
			interface I { a: String }
			type Foo implements I { a: String b(x: Int, y: Int): E }
			extend type Foo { c(i: In): String }
			type Query { f: Foo }
			""".trimIndent(),
		)

		assertEquals(actual = schema.validate(), expected = emptyList())
	}
}
