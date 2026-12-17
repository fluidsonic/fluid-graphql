package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.Object
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.enum
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.type
import io.fluidsonic.graphql.value
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// GraphQL Spec — The __InputValue Type
// https://spec.graphql.org/draft/#sec-The-__InputValue-Type
class InputValueIntrospectionTests {

	@Test
	fun testInputValueName() = runTest {
		val schema = GraphQL.schema {
			val MyObject by type
			Query {
				field("obj" of MyObject) { resolve { null } }
			}
			Object<Any>(MyObject) {
				field("compute" of String) {
					argument("factor" of Int)
					resolve { "" }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __type(name: "MyObject") {
			    fields {
			      name
			      args { name }
			    }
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
		val fields = type["fields"] as List<Map<String, Any?>>
		val computeField = fields.first { it["name"] == "compute" }

		@Suppress("UNCHECKED_CAST")
		val args = computeField["args"] as List<Map<String, Any?>>
		assertEquals(expected = 1, actual = args.size)
		assertEquals(expected = "factor", actual = args[0]["name"])
	}

	@Test
	fun testInputValueType() = runTest {
		val schema = GraphQL.schema {
			val MyObject by type
			Query {
				field("obj" of MyObject) { resolve { null } }
			}
			Object<Any>(MyObject) {
				field("search" of String) {
					argument("query" of String)
					resolve { "" }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __type(name: "MyObject") {
			    fields {
			      name
			      args {
			        name
			        type { name kind }
			      }
			    }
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
		val fields = type["fields"] as List<Map<String, Any?>>
		val searchField = fields.first { it["name"] == "search" }

		@Suppress("UNCHECKED_CAST")
		val args = searchField["args"] as List<Map<String, Any?>>
		val queryArg = args.first { it["name"] == "query" }

		@Suppress("UNCHECKED_CAST")
		val argType = queryArg["type"] as Map<String, Any?>
		assertEquals(expected = "String", actual = argType["name"])
		assertEquals(expected = "SCALAR", actual = argType["kind"])
	}

	@Test
	fun testInputValueDefaultValueNull() = runTest {
		val schema = GraphQL.schema {
			val MyObject by type
			Query {
				field("obj" of MyObject) { resolve { null } }
			}
			Object<Any>(MyObject) {
				field("find" of String) {
					argument("id" of String)
					resolve { "" }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __type(name: "MyObject") {
			    fields {
			      name
			      args {
			        name
			        defaultValue
			      }
			    }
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
		val fields = type["fields"] as List<Map<String, Any?>>
		val findField = fields.first { it["name"] == "find" }

		@Suppress("UNCHECKED_CAST")
		val args = findField["args"] as List<Map<String, Any?>>
		val idArg = args.first { it["name"] == "id" }
		assertNull(idArg["defaultValue"])
	}

	// `defaultValue` is "a String encoding (using the GraphQL language) of the default value", so a `String` default
	// is quoted, an `Int` default is bare digits and an enum default is its bare value name. Only the exact text tells
	// a GraphQL-language encoding apart from a naive `toString()` of the coerced Kotlin value — for the string `en`
	// the difference is precisely the quotes. Every expectation below is the response of graphql@17.0.2 for the same
	// schema and query.
	// https://spec.graphql.org/draft/#sec-The-__InputValue-Type
	@Test
	fun testInputValueDefaultValueString() = runTest {
		val schema = GraphQL.schema {
			val MyObject by type
			Query {
				field("obj" of MyObject) { resolve { null } }
			}
			Object<Any>(MyObject) {
				field("greet" of String) {
					argument("language" of String default value("en"))
					resolve { "" }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __type(name: "MyObject") {
			    fields {
			      name
			      args {
			        name
			        defaultValue
			      }
			    }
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
		val fields = type["fields"] as List<Map<String, Any?>>
		val greetField = fields.first { it["name"] == "greet" }

		@Suppress("UNCHECKED_CAST")
		val args = greetField["args"] as List<Map<String, Any?>>
		val languageArg = args.first { it["name"] == "language" }
		assertEquals(expected = "\"en\"", actual = languageArg["defaultValue"])
	}

	@Test
	fun testInputValueDefaultValueInt() = runTest {
		val schema = GraphQL.schema {
			val MyObject by type
			Query {
				field("obj" of MyObject) { resolve { null } }
			}
			Object<Any>(MyObject) {
				field("repeat" of String) {
					argument("count" of Int default value(3))
					resolve { "" }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __type(name: "MyObject") {
			    fields {
			      name
			      args {
			        name
			        defaultValue
			      }
			    }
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
		val fields = type["fields"] as List<Map<String, Any?>>
		val repeatField = fields.first { it["name"] == "repeat" }

		@Suppress("UNCHECKED_CAST")
		val args = repeatField["args"] as List<Map<String, Any?>>
		val countArg = args.first { it["name"] == "count" }
		assertEquals(expected = "3", actual = countArg["defaultValue"])
	}

	@Test
	fun testInputValueDefaultValueEnum() = runTest {
		val schema = GraphQL.schema {
			val MyObject by type
			val Color by type
			Query {
				field("obj" of MyObject) { resolve { null } }
			}
			Enum(Color) {
				value("RED")
				value("GREEN")
			}
			Object<Any>(MyObject) {
				field("paint" of String) {
					argument("color" of Color default enum("RED"))
					resolve { "" }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __type(name: "MyObject") {
			    fields {
			      name
			      args {
			        name
			        defaultValue
			      }
			    }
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
		val fields = type["fields"] as List<Map<String, Any?>>
		val paintField = fields.first { it["name"] == "paint" }

		@Suppress("UNCHECKED_CAST")
		val args = paintField["args"] as List<Map<String, Any?>>
		val colorArg = args.first { it["name"] == "color" }
		assertEquals(expected = "RED", actual = colorArg["defaultValue"])
	}

	@Test
	fun testInputValueIsNotDeprecatedByDefault() = runTest {
		val schema = GraphQL.schema {
			val MyObject by type
			Query {
				field("obj" of MyObject) { resolve { null } }
			}
			Object<Any>(MyObject) {
				field("compute" of String) {
					argument("factor" of Int)
					resolve { "" }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __type(name: "MyObject") {
			    fields {
			      name
			      args {
			        name
			        isDeprecated
			        deprecationReason
			      }
			    }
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
		val fields = type["fields"] as List<Map<String, Any?>>
		val computeField = fields.first { it["name"] == "compute" }

		@Suppress("UNCHECKED_CAST")
		val args = computeField["args"] as List<Map<String, Any?>>
		val factorArg = args.first { it["name"] == "factor" }
		assertEquals(expected = false, actual = factorArg["isDeprecated"])
		assertNull(factorArg["deprecationReason"])
	}

	// The positive branch of the same two fields, which an unimplemented `isDeprecated` could not satisfy. `args`
	// hides deprecated arguments unless asked for them, so the argument is only reachable through
	// `args(includeDeprecated: true)` — both facts verified against graphql@17.0.2.
	@Test
	fun testInputValueIsDeprecatedWhenMarked() = runTest {
		val schema = GraphQL.schema {
			val MyObject by type
			Query {
				field("obj" of MyObject) { resolve { null } }
			}
			Object<Any>(MyObject) {
				field("compute" of String) {
					argument("factor" of Int) { deprecated("no longer used") }
					resolve { "" }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __type(name: "MyObject") {
			    fields {
			      name
			      withDeprecated: args(includeDeprecated: true) { name isDeprecated deprecationReason }
			      args { name }
			    }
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
		val fields = type["fields"] as List<Map<String, Any?>>
		val computeField = fields.first { it["name"] == "compute" }

		assertEquals(
			expected = listOf(mapOf("name" to "factor", "isDeprecated" to true, "deprecationReason" to "no longer used")),
			actual = computeField["withDeprecated"],
		)
		assertEquals(
			expected = emptyList<Map<String, Any?>>(),
			actual = computeField["args"],
			message = "`args` must exclude a deprecated argument unless `includeDeprecated: true` is asked for",
		)
	}

	// `defaultValue` is "a String encoding (using the GraphQL language) of the default value", and the language's
	// single-line form is what upstream emits — an object default must not be broken across lines the way the
	// document printer writes one. Every string below is the raw response of graphql@17.0.2 for the same SDL:
	// `{  }` (two spaces) is its empty-object encoding, and the `explicitNull`/`noDefault` pair is what separates
	// "has a default of null" — the string `"null"` — from "has no default" at all, which answers `null`.
	@Test
	fun testInputValueDefaultValueEncodesEveryLiteralOnOneLine() = runTest {
		val defaults = introspectedInputFieldDefaults(
			"""
			input P { x: Int y: Int }
			input Q {
			  empty: P = {}
			  two: P = { x: 1, y: 2 }
			  listOfObj: [P] = [{ x: 1 }, { y: 2 }]
			  scalarList: [Int] = [1, 2]
			  nested: [[Int]] = [[1], [2, 3]]
			  explicitNull: String = null
			  noDefault: Int!
			}
			type Query { a(q: Q): String }
			""".trimIndent(),
		)

		assertEquals(
			actual = defaults,
			expected = mapOf(
				"empty" to "{  }",
				"two" to "{ x: 1, y: 2 }",
				"listOfObj" to "[{ x: 1 }, { y: 2 }]",
				"scalarList" to "[1, 2]",
				"nested" to "[[1], [2, 3]]",
				"explicitNull" to "null",
				"noDefault" to null,
			),
		)
	}

	// The `includeDeprecated` filter on `__Type.inputFields`, which nothing exercised — §4.2's Deprecation section
	// states it for input fields just as for fields, enum values and arguments. Both lists are graphql@17.0.2's.
	// https://spec.graphql.org/draft/#sec-Schema-Introspection.Deprecation
	@Suppress("UNCHECKED_CAST")
	@Test
	fun testInputFieldsIncludeDeprecated() = runTest {
		val data = introspectSdl(
			sdl = "input In { live: Int, dead: Int @deprecated(reason: \"field gone\") } type Query { a(x: In): Int }",
			document = "{ __type(name: \"In\") { byDefault: inputFields { name isDeprecated deprecationReason } " +
				"withDeprecated: inputFields(includeDeprecated: true) { name isDeprecated deprecationReason } } }",
		)
		val type = data["__type"] as Map<String, Any?>

		assertEquals(
			actual = type["byDefault"],
			expected = listOf(mapOf("name" to "live", "isDeprecated" to false, "deprecationReason" to null)),
		)
		assertEquals(
			actual = type["withDeprecated"],
			expected = listOf(
				mapOf("name" to "live", "isDeprecated" to false, "deprecationReason" to null),
				mapOf("name" to "dead", "isDeprecated" to true, "deprecationReason" to "field gone"),
			),
		)
	}

	// §4.2.4 names three positions a `__InputValue` describes: a field argument, an input object field and a
	// directive argument. The tests above cover the first; these two cover the other two, with every one of the
	// section's six fields asserted. Both expectations are graphql@17.0.2's response for the same SDL.
	@Suppress("UNCHECKED_CAST")
	@Test
	fun testInputValueIsReportedForInputObjectFieldsAndDirectiveArguments() = runTest {
		val data = introspectSdl(
			sdl = "input Q { \"a doc\" a: String = \"hi\"  f: String @deprecated(reason: \"gone\") } " +
				"directive @custom(arg: Int = 7) on FIELD type Query { x(q: Q): String }",
			document = "{ __type(name: \"Q\") { inputFields(includeDeprecated: true) " +
				"{ name description type { name } defaultValue isDeprecated deprecationReason } } " +
				"__schema { directives { name args { name defaultValue type { name } } } } }",
		)

		assertEquals(
			actual = (data["__type"] as Map<String, Any?>)["inputFields"],
			expected = listOf(
				mapOf(
					"name" to "a",
					"description" to "a doc",
					"type" to mapOf("name" to "String"),
					"defaultValue" to "\"hi\"",
					"isDeprecated" to false,
					"deprecationReason" to null,
				),
				mapOf(
					"name" to "f",
					"description" to null,
					"type" to mapOf("name" to "String"),
					"defaultValue" to null,
					"isDeprecated" to true,
					"deprecationReason" to "gone",
				),
			),
		)

		val custom = ((data["__schema"] as Map<String, Any?>)["directives"] as List<Map<String, Any?>>).single { it["name"] == "custom" }

		assertEquals(
			actual = custom["args"],
			expected = listOf(mapOf("name" to "arg", "defaultValue" to "7", "type" to mapOf("name" to "Int"))),
		)
	}
}

/** Executes [document] against the schema [sdl] describes and returns its `data`, failing on any error. */
@Suppress("UNCHECKED_CAST")
private suspend fun introspectSdl(sdl: String, document: String): Map<String, Any?> {
	val executor = GExecutor.default(schema = GSchema.parse(sdl).valueOrThrow())
	val result = executor.serializeResult(executor.execute(document))
	assertNull(result["errors"], "the introspection query must be valid, got: ${result["errors"]}")

	return result["data"] as Map<String, Any?>
}

/** The `defaultValue` every input field of type `Q` reports, keyed by field name. */
@Suppress("UNCHECKED_CAST")
private suspend fun introspectedInputFieldDefaults(sdl: String): Map<String, String?> {
	val data = introspectSdl(sdl = sdl, document = "{ __type(name: \"Q\") { inputFields { name defaultValue } } }")
	val inputFields = (data["__type"] as Map<String, Any?>)["inputFields"] as List<Map<String, Any?>>

	return inputFields.associate { it["name"] as String to it["defaultValue"] as String? }
}
