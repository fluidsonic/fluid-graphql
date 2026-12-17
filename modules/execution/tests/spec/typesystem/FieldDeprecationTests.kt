// GraphQL Spec — Field Deprecation
// https://spec.graphql.org/draft/#sec-Field-Deprecation
//
// §3.6.2's only behavioural requirement is that deprecation changes nothing about legality: "deprecated fields …
// remain valid to query". Everything else it asks for is a SHOULD about tooling, satisfied by making the deprecation
// and its reason readable off the field definition.
//
// Every expectation was verified against graphql@17.0.2.
package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GObjectType
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

private fun schemaOf(sdl: String): GSchema = GSchema.parse(sdl).valueOrThrow()

class FieldDeprecationTests {

	// The FULL default rule set, not one rule: what has to be proven is that *no* rule rejects the selection.
	@Test
	fun deprecatedField_remainsLegalInASelectionSet() {
		val schema = schemaOf("type Query { oldField: String @deprecated }")
		val document = GDocument.parse("{ oldField }").valueOrThrow()

		assertEquals(actual = document.validate(schema), expected = emptyList())
	}

	@Test
	fun deprecatedFieldWithAReason_remainsLegalInASelectionSet() {
		val schema = schemaOf("type Query { oldField: String @deprecated(reason: \"use newField\") }")
		val document = GDocument.parse("{ oldField }").valueOrThrow()

		assertEquals(actual = document.validate(schema), expected = emptyList())
	}

	// Example № 63, verbatim, plus a root type to make it a schema.
	@Test
	fun deprecatedFieldDefinition_isAValidSchema() {
		val schema = schemaOf("type ExampleType { oldField: String @deprecated } type Query { e: ExampleType }")

		assertEquals(actual = schema.validate().map { it.message }, expected = emptyList())
	}

	// The tooling surface §3.6.2 asks for, at the AST level. `deprecationReason` reads the directive's *written*
	// argument and nothing else, so a bare `@deprecated` answers `null` here: the `reason` default lives on the
	// `@deprecated` definition, which only a schema holds and a `GNode` accessor has no access to.
	//
	// That is a property of this accessor, not of what a client sees. §3.13.3's `reason: String = "No longer
	// supported"` IS honoured on the introspection surface, where the schema is in scope —
	// `BuiltinDirectiveIntrospectionTests.testDirectiveIntrospection_bareDeprecatedReportsTheDefaultReason` pins
	// `deprecationReason: "No longer supported"` for exactly the schema below, matching graphql@17.0.2.
	// https://spec.graphql.org/draft/#sec--deprecated
	@Test
	fun deprecationIsReadableOffTheFieldDefinition() {
		val bare = assertNotNull((schemaOf("type Query { oldField: String @deprecated }").resolveType("Query") as GObjectType).fieldDefinition("oldField"))

		assertNotNull(bare.deprecation, "a bare @deprecated must still be readable as a directive")
		assertNull(bare.deprecationReason)

		val withReason = assertNotNull(
			(schemaOf("type Query { oldField: String @deprecated(reason: \"use newField\") }").resolveType("Query") as GObjectType)
				.fieldDefinition("oldField"),
		)

		assertEquals(actual = withReason.deprecationReason, expected = "use newField")
	}
}
