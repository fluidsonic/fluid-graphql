package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GSchema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

// https://spec.graphql.org/draft/#sec-Schema-Introspection
class BuiltinDirectiveIntrospectionTests {

	// __Directive.isRepeatable is part of the introspection schema and must reflect the definition.
	@Test
	fun testDirectiveIntrospection_exposesIsRepeatable() = runTest {
		val directives = introspectDirectives(
			"""
			|directive @repeatableDirective repeatable on FIELD
			|directive @singularDirective on FIELD
			|
			|type Query { field: String }
			""".trimMargin(),
		)

		assertEquals(actual = directives["repeatableDirective"], expected = true)
		assertEquals(actual = directives["singularDirective"], expected = false)
		assertEquals(actual = directives["deprecated"], expected = false)
	}

	// https://spec.graphql.org/draft/#sec-OneOf-Input-Objects
	@Test
	fun testTypeIntrospection_exposesIsOneOf() = runTest {
		val types = introspectIsOneOf(
			"""
			|input OneOfInput @oneOf {
			|   a: Int
			|   b: Int
			|}
			|
			|input PlainInput {
			|   a: Int
			|}
			|
			|type Query { field(oneOf: OneOfInput, plain: PlainInput): String }
			""".trimMargin(),
		)

		assertEquals(actual = types["OneOfInput"], expected = true)
		assertEquals(actual = types["PlainInput"], expected = false)

		// Upstream reports `null` for everything that is not an input object.
		assertEquals(actual = types["Query"], expected = null)
		assertEquals(actual = types["String"], expected = null)
	}

	// `reason` is non-null with a default, not a nullable String — a client reading the introspected
	// schema must see the same signature graphql-js exposes, or generated clients disagree with the server.
	// https://spec.graphql.org/draft/#sec--deprecated
	@Test
	fun testDirectiveIntrospection_deprecatedReasonIsNonNullString() = runTest {
		val data = execute(
			"type Query { field: String }",
			"""
			|{
			|   __schema {
			|      directives {
			|         name
			|         args { name description defaultValue type { kind name ofType { kind name } } }
			|      }
			|   }
			|}
			""".trimMargin(),
		)

		val schemaData = assertNotNull(data["__schema"] as? Map<*, *>)
		val directives = assertNotNull(schemaData["directives"] as? List<*>)
		val deprecated = assertNotNull(directives.map { it as Map<*, *> }.singleOrNull { it["name"] == "deprecated" })
		val reason = assertNotNull((deprecated["args"] as? List<*>)?.map { it as Map<*, *> }?.singleOrNull { it["name"] == "reason" })
		val type = assertNotNull(reason["type"] as? Map<*, *>)

		assertEquals(actual = type["kind"], expected = "NON_NULL")
		assertEquals(actual = (type["ofType"] as? Map<*, *>)?.get("name"), expected = "String")
		assertEquals(actual = reason["defaultValue"], expected = "\"No longer supported\"")
		assertEquals(
			actual = reason["description"],
			expected = "Explains why this element was deprecated, usually also including a suggestion for how to access " +
				"supported similar data. Formatted using the Markdown syntax, as specified by " +
				"[CommonMark](https://commonmark.org/).",
		)
	}

	// "`@deprecated(reason: String = "No longer supported")`" — a bare `@deprecated` therefore carries that reason,
	// and a client introspecting the schema must see it rather than `null`. The default is read from the schema's own
	// `@deprecated` definition, so a document redefining it is honoured (see `testDirectiveIntrospection_…Redefined…`).
	//
	// graphql@17.0.2 for `type Query { oldField: String @deprecated, newField: String }`:
	//   [{"name":"oldField","isDeprecated":true,"deprecationReason":"No longer supported"},
	//    {"name":"newField","isDeprecated":false,"deprecationReason":null}]
	// https://spec.graphql.org/draft/#sec--deprecated
	@Test
	fun testDirectiveIntrospection_bareDeprecatedReportsTheDefaultReason() = runTest {
		val data = execute(
			"type Query { oldField: String @deprecated newField: String }",
			"{ __type(name: \"Query\") { fields(includeDeprecated: true) { name isDeprecated deprecationReason } } }",
		)

		assertEquals(
			actual = (assertNotNull(data["__type"] as? Map<*, *>))["fields"],
			expected = listOf(
				mapOf("name" to "oldField", "isDeprecated" to true, "deprecationReason" to "No longer supported"),
				mapOf("name" to "newField", "isDeprecated" to false, "deprecationReason" to null),
			),
		)
	}

	// The enum-value twin. graphql@17.0.2 answers the identical shape for `enum E { A @deprecated, B }`.
	// https://spec.graphql.org/draft/#sec--deprecated
	@Test
	fun testDirectiveIntrospection_bareDeprecatedOnAnEnumValueReportsTheDefaultReason() = runTest {
		val data = execute(
			"type Query { e: E } enum E { A @deprecated B }",
			"{ __type(name: \"E\") { enumValues(includeDeprecated: true) { name isDeprecated deprecationReason } } }",
		)

		assertEquals(
			actual = (assertNotNull(data["__type"] as? Map<*, *>))["enumValues"],
			expected = listOf(
				mapOf("name" to "A", "isDeprecated" to true, "deprecationReason" to "No longer supported"),
				mapOf("name" to "B", "isDeprecated" to false, "deprecationReason" to null),
			),
		)
	}

	// A document that redefines `@deprecated` has redefined it, so ITS default is the one that applies. Upstream
	// disagrees — graphql@17.0.2 answers `"No longer supported"` for the schema below, because it coerces the
	// directive against the built-in definition regardless of the document. That is the same registered divergence
	// README.md already records for the required-argument rule; this is its introspection face.
	// https://spec.graphql.org/draft/#sec--deprecated
	@Test
	fun testDirectiveIntrospection_redefinedDeprecatedUsesTheDocumentsDefault() = runTest {
		val data = execute(
			"directive @deprecated(reason: String = \"gone away\") on FIELD_DEFINITION type Query { oldField: String @deprecated }",
			"{ __type(name: \"Query\") { fields(includeDeprecated: true) { name deprecationReason } } }",
		)

		assertEquals(
			actual = (assertNotNull(data["__type"] as? Map<*, *>))["fields"],
			expected = listOf(mapOf("name" to "oldField", "deprecationReason" to "gone away")),
		)
	}

	private suspend fun introspectDirectives(schemaSource: String): Map<String, Boolean?> {
		val data = execute(schemaSource, "{ __schema { directives { name isRepeatable } } }")
		val schemaData = assertNotNull(data["__schema"] as? Map<*, *>)
		val directives = assertNotNull(schemaData["directives"] as? List<*>)

		return directives.associate { directive ->
			directive as Map<*, *>

			directive["name"] as String to directive["isRepeatable"] as Boolean?
		}
	}

	private suspend fun introspectIsOneOf(schemaSource: String): Map<String, Boolean?> {
		val data = execute(schemaSource, "{ __schema { types { name isOneOf } } }")
		val schemaData = assertNotNull(data["__schema"] as? Map<*, *>)
		val types = assertNotNull(schemaData["types"] as? List<*>)

		return types.associate { type ->
			type as Map<*, *>

			type["name"] as String to type["isOneOf"] as Boolean?
		}
	}

	private suspend fun execute(schemaSource: String, document: String): Map<*, *> {
		val schema = GSchema.parse(schemaSource).valueOrThrow()
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute(document))

		assertEquals(actual = result["errors"], expected = null, message = "Introspection must not fail.")

		return assertNotNull(result["data"] as? Map<*, *>)
	}
}
