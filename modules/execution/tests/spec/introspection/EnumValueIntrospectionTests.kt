package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.type
import io.fluidsonic.graphql.value
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// GraphQL Spec — The __EnumValue Type
// https://spec.graphql.org/draft/#sec-The-__EnumValue-Type
class EnumValueIntrospectionTests {

	@Test
	fun testEnumValueName() = runTest {
		val schema = GraphQL.schema {
			val Direction by type
			Query {
				field("dir" of Direction) { resolve { "NORTH" } }
			}
			Enum(Direction) {
				value("NORTH")
				value("SOUTH")
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __type(name: "Direction") {
			    enumValues { name }
			  }
			}
				""".trimIndent(),
			),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val type = data["__type"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val enumValues = type["enumValues"] as List<Map<String, Any?>>
		val names = enumValues.map { it["name"] }
		assertTrue(names.contains("NORTH"), "Expected 'NORTH' in enumValues")
		assertTrue(names.contains("SOUTH"), "Expected 'SOUTH' in enumValues")
	}

	@Test
	fun testEnumValueIsDeprecatedFalse() = runTest {
		val schema = GraphQL.schema {
			val Status by type
			Query {
				field("status" of Status) { resolve { "ACTIVE" } }
			}
			Enum(Status) {
				value("ACTIVE")
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __type(name: "Status") {
			    enumValues { name description isDeprecated deprecationReason }
			  }
			}
				""".trimIndent(),
			),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val type = data["__type"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val enumValues = type["enumValues"] as List<Map<String, Any?>>
		val activeValue = enumValues.first { it["name"] == "ACTIVE" }

		// The `or null` half of both optional fields: a value declared without a description and without
		// `@deprecated` reports `null` for each, which is graphql@17.0.2's answer too.
		assertEquals(
			actual = activeValue,
			expected = mapOf("name" to "ACTIVE", "description" to null, "isDeprecated" to false, "deprecationReason" to null),
		)
	}

	@Test
	fun testEnumValueIsDeprecatedTrue() = runTest {
		val schema = GraphQL.schema {
			val Status by type
			Query {
				field("status" of Status) { resolve { "ACTIVE" } }
			}
			Enum(Status) {
				value("ACTIVE")
				value("LEGACY") {
					deprecated("Use ACTIVE instead")
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __type(name: "Status") {
			    enumValues(includeDeprecated: true) { name isDeprecated deprecationReason }
			  }
			}
				""".trimIndent(),
			),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val type = data["__type"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val enumValues = type["enumValues"] as List<Map<String, Any?>>
		val legacyValue = enumValues.first { it["name"] == "LEGACY" }
		assertEquals(expected = true, actual = legacyValue["isDeprecated"])
		assertEquals(expected = "Use ACTIVE instead", actual = legacyValue["deprecationReason"])
	}

	@Test
	fun testMultipleEnumValues() = runTest {
		val schema = GraphQL.schema {
			val Color by type
			Query {
				field("color" of Color) { resolve { "RED" } }
			}
			Enum(Color) {
				value("RED")
				value("GREEN")
				value("BLUE")
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __type(name: "Color") {
			    enumValues { name }
			  }
			}
				""".trimIndent(),
			),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val type = data["__type"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val enumValues = type["enumValues"] as List<Map<String, Any?>>
		assertEquals(expected = 3, actual = enumValues.size)
		val names = enumValues.map { it["name"] }
		assertTrue(names.contains("RED"))
		assertTrue(names.contains("GREEN"))
		assertTrue(names.contains("BLUE"))
	}

	// `enumValues` "accepts the argument includeDeprecated which defaults to false" — so a deprecated value must be
	// absent unless asked for, which `testEnumValueIsDeprecatedTrue` above cannot show because it always asks.
	// The all-deprecated edge answers the empty list rather than `null`. Both are graphql@17.0.2's responses.
	// https://spec.graphql.org/draft/#sec-The-__Type-Type.Enum
	@Suppress("UNCHECKED_CAST")
	@Test
	fun enumValues_includeDeprecatedDefaultsToFalse() = runTest {
		val schema = GSchema
			.parse(
				"enum Status { ACTIVE LEGACY @deprecated(reason: \"Use ACTIVE instead\") } " +
					"enum AllDep { A @deprecated(reason: \"x\") B @deprecated } " +
					"type Query { s: Status d: AllDep }",
			)
			.valueOrThrow()
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"{ s: __type(name: \"Status\") { byDefault: enumValues { name } withDeprecated: enumValues(includeDeprecated: true) { name } } " +
					"d: __type(name: \"AllDep\") { byDefault: enumValues { name } } }",
			),
		)
		assertNull(result["errors"], "the introspection query must be valid, got: ${result["errors"]}")

		val data = result["data"] as Map<String, Any?>
		val status = data["s"] as Map<String, Any?>

		assertEquals(actual = status["byDefault"], expected = listOf(mapOf("name" to "ACTIVE")))
		assertEquals(actual = status["withDeprecated"], expected = listOf(mapOf("name" to "ACTIVE"), mapOf("name" to "LEGACY")))
		assertEquals(actual = (data["d"] as Map<String, Any?>)["byDefault"], expected = emptyList<Map<String, Any?>>())
	}

	// The `__EnumValue` shell itself, the way `IntrospectionSchemaMergeTests.schemaType_matchesTheReferenceShape` pins
	// `__Schema`: Appendix D's four fields in order, with `name`/`isDeprecated` non-null and the two optional ones bare.
	// https://spec.graphql.org/draft/#sec-Appendix-Type-System-Definitions
	@Suppress("UNCHECKED_CAST")
	@Test
	fun enumValueType_matchesTheReferenceShape() = runTest {
		val schema = GSchema.parse("type Query { a: Int }").valueOrThrow()
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute("{ __type(name: \"__EnumValue\") { fields { name type { kind name ofType { kind name } } } } }"),
		)
		assertNull(result["errors"], "the introspection query must be valid, got: ${result["errors"]}")

		val data = result["data"] as Map<String, Any?>
		val fields = ((data["__type"] as Map<String, Any?>)["fields"] as List<Map<String, Any?>>).associateBy { it["name"] as String }

		assertEquals(actual = fields.keys.toList(), expected = listOf("name", "description", "isDeprecated", "deprecationReason"))
		assertEquals(
			actual = fields.getValue("name")["type"],
			expected = mapOf("kind" to "NON_NULL", "name" to null, "ofType" to mapOf("kind" to "SCALAR", "name" to "String")),
		)
		assertEquals(
			actual = fields.getValue("isDeprecated")["type"],
			expected = mapOf("kind" to "NON_NULL", "name" to null, "ofType" to mapOf("kind" to "SCALAR", "name" to "Boolean")),
		)
		assertEquals(
			actual = fields.getValue("description")["type"],
			expected = mapOf("kind" to "SCALAR", "name" to "String", "ofType" to null),
		)
		assertEquals(
			actual = fields.getValue("deprecationReason")["type"],
			expected = mapOf("kind" to "SCALAR", "name" to "String", "ofType" to null),
		)
	}
}
