/*
 * Directive definitions are validated between the root operation types and the types. Most of what applies to
 * them is shared with field arguments and covered by the name, type-position and deprecation tests; what is
 * theirs alone is the requirement to declare at least one location.
 *
 * Every message below was produced by executing graphql@17.0.2.
 */
package testing

import io.fluidsonic.graphql.GDirectiveDefinition
import io.fluidsonic.graphql.GName
import io.fluidsonic.graphql.GObjectType
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GStringValue
import io.fluidsonic.graphql.GTypeRef
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

private fun schemaOf(sdl: String): GSchema = GSchema.parse(sdl).valueWithoutErrorsOrThrow()

/**
 * Builds a minimal schema carrying [directiveDefinition], which is the only way to reach a directive the SDL
 * cannot express — the parser refuses an unknown location name outright.
 */
private fun schemaWithDirective(directiveDefinition: GDirectiveDefinition): GSchema {
	val base = schemaOf("type Query { x: Int }")

	return GSchema(
		directiveDefinitions = base.directiveDefinitions + directiveDefinition,
		document = base.document,
		queryType = GTypeRef("Query"),
		types = base.types,
	)
}

// https://spec.graphql.org/draft/#sec-Type-System.Directives.Type-Validation
class SchemaValidationDirectiveTests {

	@Test
	fun builtinDirectives_areValid() {
		val schema = schemaOf("type Query { x: Int }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun userDirective_isValid() {
		val schema = schemaOf("type Query { x: Int } directive @d(a: Int) repeatable on FIELD | OBJECT")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// A directive whose declared locations are all unrecognised keeps none: `GDirectiveDefinition` drops a name it
	// cannot map. No SDL reaches this — the parser rejects such a name — but a programmatically built schema can.
	@Test
	fun directiveWithoutLocations_failsValidation() {
		val schema = schemaWithDirective(GDirectiveDefinition(name = GName("d"), locations = listOf(GName("BOGUS"))))

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @d must include 1 or more locations."),
		)
	}

	@Test
	fun directiveWithoutLocationsError_carriesTheOffendingNode() {
		val schema = schemaWithDirective(GDirectiveDefinition(name = GName("d"), locations = emptyList()))

		assertTrue(schema.validate().single().nodes.isNotEmpty(), "expected the error to point at the offending directive")
	}

	// A reserved directive name is reported before its arguments, and both before any type problem.
	@Test
	fun directiveProblems_areReportedBeforeTypeProblems() {
		val schema = schemaOf("type Query { __x: Int } directive @__d(__a: Int) on FIELD")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Name \"__d\" must not begin with \"__\", which is reserved by GraphQL introspection.",
				"Name \"__a\" must not begin with \"__\", which is reserved by GraphQL introspection.",
				"Name \"__x\" must not begin with \"__\", which is reserved by GraphQL introspection.",
			),
		)
	}

	// "A Directive definition must not contain the use of a Directive which references itself directly."
	//
	// graphql@17.0.2 does not implement this rule — it builds this very schema without complaint — so the
	// specification text governs and the message is fluid's own.
	@Test
	fun directiveApplyingItself_failsValidation() {
		val schema = schemaOf("type Query { a: Int } directive @loop @loop on DIRECTIVE_DEFINITION")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @loop must not reference itself through the directives applied to it."),
		)
	}

	// "… indirectly by referencing a Type or Directive which transitively includes a reference to this Directive."
	@Test
	fun directiveApplyingADirectiveThatReferencesItBack_failsValidation() {
		val schema = schemaOf("type Query { a: Int } directive @first @second on DIRECTIVE_DEFINITION directive @second @first on DIRECTIVE_DEFINITION")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Directive @first must not reference itself through the directives applied to it.",
				"Directive @second must not reference itself through the directives applied to it.",
			),
		)
	}

	// "Any non-repeatable directives provided must not already apply to the previous directive." — the same rule
	// reached without an extension, by writing the repeat inline.
	@Test
	fun directiveApplyingANonRepeatableDirectiveTwice_failsValidation() {
		val schema = schemaOf("type Query { a: Int } directive @marker on DIRECTIVE_DEFINITION directive @subject @marker @marker on FIELD")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @marker must not be applied more than once to directive @subject."),
		)
	}

	// Counter Example № 95, verbatim. The self-reference is written on the definition's *argument* rather than on
	// the definition itself, which the specification's own counter-example shows is equally forbidden.
	//
	// graphql@17.0.2 answers zero validateSchema errors for this schema, so the specification text governs.
	// https://spec.graphql.org/draft/#sec-Type-System.Directives.Custom-Directives
	// https://spec.graphql.org/draft/#sec-Type-System.Directives.Type-Validation
	@Test
	fun directiveApplyingItselfToItsOwnArgument_failsValidation() {
		val schema = schemaOf("type Query { a: Int } directive @invalidExample(arg: String @invalidExample) on ARGUMENT_DEFINITION")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @invalidExample must not reference itself through the directives applied to it."),
		)
	}

	// The boundary of requirement 3: the rule forbids a definition to "contain the use of a Directive" which
	// reaches back to it. `@d` applies no directive at all here — it merely has an argument whose *type* happens to
	// carry `@d` — so there is no use to start the chain from and the schema is legal.
	//
	// The chain does follow a type reference once it has reached an applied directive's definition; that half is
	// pinned by SchemaValidationDirectiveExtensionTests, where `@subject` applies `@middle` and `@middle`'s
	// argument type carries `@subject`. graphql@17.0.2 likewise reports nothing for the schema below.
	// https://spec.graphql.org/draft/#sec-Type-System.Directives.Custom-Directives
	// https://spec.graphql.org/draft/#sec-Type-System.Directives.Type-Validation
	@Test
	fun directiveWhoseArgumentTypeUsesIt_isValid() {
		val schema = schemaOf("type Query { a: Int } directive @d(a: Foo) on FIELD input Foo { x: String @d }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// Requirement 6 of §3.13.1 Type Validation, asserted from this section's own file rather than only incidentally
	// from the shared argument tests, so a directive-specific regression in `lastOfEachName()` cannot hide.
	// https://spec.graphql.org/draft/#sec-Type-System.Directives.Type-Validation
	@Test
	fun directiveWithADuplicateArgumentName_failsValidation() {
		val schema = schemaOf("type Query { a: Int } directive @d(a: Int, a: Int) on FIELD")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Argument \"@d(a:)\" can only be defined once."),
		)
	}

	// Requirement 7 — the IsInputType(argumentType) clause, likewise asserted from here.
	// https://spec.graphql.org/draft/#sec-Type-System.Directives.Type-Validation
	@Test
	fun directiveArgumentOfOutputType_failsValidation() {
		val schema = schemaOf("type Query { a: Int } directive @d(a: Query) on FIELD")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("The type of @d(a:) must be Input Type but got: Query."),
		)
	}

	// Example № 94, verbatim: a repeatable directive may be applied twice at one location and once more by an
	// extension. The empty-error half guards `validateDirectiveApplicationUniqueness` against ever mis-classifying
	// a repeatable directive.
	// https://spec.graphql.org/draft/#sec-Type-System.Directives.Custom-Directives
	@Test
	fun repeatableDirective_mayBeAppliedTwiceAtOneLocationAndOnceMoreByAnExtension() {
		val schema = schemaOf(
			"directive @delegateField(name: String!) repeatable on OBJECT | INTERFACE\n" +
				"type Book @delegateField(name: \"pageCount\") @delegateField(name: \"author\") { id: ID! }\n" +
				"extend type Book @delegateField(name: \"index\")\n" +
				"type Query { b: Book }",
		)

		assertEquals(actual = schema.validate(), expected = emptyList())

		val bookType = assertNotNull(schema.resolveType("Book")) as GObjectType

		assertEquals(
			actual = bookType.directives.filter { it.name == "delegateField" }.map { (it.argument("name")?.value as GStringValue).value },
			expected = listOf("pageCount", "author", "index"),
		)
	}

	// Example № 93, verbatim: one directive declared on two locations and applied at both in one document.
	// https://spec.graphql.org/draft/#sec-Type-System.Directives.Custom-Directives
	@Test
	fun directiveOnFieldAndArgumentDefinitions_parsesAndValidates() {
		val schema = schemaOf(
			"directive @example on FIELD_DEFINITION | ARGUMENT_DEFINITION\n" +
				"type SomeType { field(arg: Int @example): String @example }\n" +
				"type Query { s: SomeType }",
		)

		assertEquals(actual = schema.validate(), expected = emptyList())

		val someType = assertNotNull(schema.resolveType("SomeType")) as GObjectType
		val field = assertNotNull(someType.fieldDefinition("field"))

		assertEquals(actual = field.directives.map { it.name }, expected = listOf("example"))
		assertEquals(actual = field.argumentDefinitions.single().directives.map { it.name }, expected = listOf("example"))
	}
}
