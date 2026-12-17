/*
 * §3.3.2's second requirement — "any non-repeatable directives provided must not already apply to the previous
 * Schema" — plus the plain `schema @foo @foo` case it generalizes. Both are answered by one check, because the check
 * reads the *merged* schema definition rather than each node in isolation.
 *
 * graphql@17.0.2 reports every failing case below from `UniqueDirectivesPerLocationRule` as
 * `The directive "@foo" can only be used once at this location.` — one location-agnostic message for every location.
 * fluid names the subject instead, which is the wording precedent already established for a directive definition
 * (SchemaValidationDirectiveCycles.kt); the divergence is deliberate.
 *
 * The *placement* diverges too, so do not read an accepted build here as upstream agreement: graphql@17.0.2's
 * `buildASTSchema` refuses these documents outright with `The directive "@foo" can only be used once at this location.`,
 * whereas fluid builds the schema and reports from `validate()` — the tier-2 convention recorded at
 * SchemaValidationTests.kt:39.
 */
package testing

import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals

private fun schemaOf(sdl: String): GSchema = GSchema.parse(sdl).valueWithoutErrorsOrThrow()

// https://spec.graphql.org/draft/#sec-Schema-Extension.Schema-Validation
// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location
class SchemaValidationSchemaDirectiveTests {

	@Test
	fun nonRepeatableDirectiveAppliedByBothTheSchemaDefinitionAndAnExtension_failsValidation() {
		val schema = schemaOf("directive @foo on SCHEMA schema @foo { query: Query } extend schema @foo type Query { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @foo must not be applied more than once to the schema."),
		)
	}

	@Test
	fun nonRepeatableDirectiveAppliedTwiceByTheSchemaDefinition_failsValidation() {
		val schema = schemaOf("directive @foo on SCHEMA schema @foo @foo { query: Query } type Query { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @foo must not be applied more than once to the schema."),
		)
	}

	// Proves the check reads the merge rather than each node: neither extension repeats a directive by itself.
	@Test
	fun nonRepeatableDirectiveAppliedOnceByEachOfTwoExtensions_failsValidation() {
		val schema = schemaOf("directive @foo on SCHEMA schema { query: Query } extend schema @foo extend schema @foo type Query { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Directive @foo must not be applied more than once to the schema."),
		)
	}

	// Guards against over-reporting; upstream accepts this document too.
	@Test
	fun repeatableDirectiveAppliedTwiceToTheSchema_isValid() {
		val schema = schemaOf("directive @foo repeatable on SCHEMA schema @foo @foo { query: Query } type Query { a: Int }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun repeatableDirectiveAppliedByBothTheSchemaDefinitionAndAnExtension_isValid() {
		val schema = schemaOf("directive @foo repeatable on SCHEMA schema @foo { query: Query } extend schema @foo type Query { a: Int }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun twoDifferentNonRepeatableDirectivesOnTheSchema_areValid() {
		val schema = schemaOf("directive @foo on SCHEMA directive @bar on SCHEMA schema @foo { query: Query } extend schema @bar type Query { a: Int }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// A directive of unknown name is a directive-existence question, owned by document validation.
	@Test
	fun unknownDirectiveTwiceOnTheSchema_isNotReportedHere() {
		val schema = schemaOf("schema @nowhere @nowhere { query: Query } type Query { a: Int }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// A schema with no `schema { … }` definition at all has no directive list to check.
	@Test
	fun schemaWithoutASchemaDefinition_isValid() {
		val schema = schemaOf("directive @foo on SCHEMA type Query { a: Int }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}
}
