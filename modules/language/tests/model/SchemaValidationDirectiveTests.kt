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
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GTypeRef
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals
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

// https://spec.graphql.org/draft/#sec-Type-System.Directives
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
}
