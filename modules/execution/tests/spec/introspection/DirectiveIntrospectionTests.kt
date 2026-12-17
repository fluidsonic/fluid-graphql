package testing

import io.fluidsonic.graphql.GArgument
import io.fluidsonic.graphql.GDirective
import io.fluidsonic.graphql.GDirectiveDefinition
import io.fluidsonic.graphql.GDirectiveLocation
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GFieldDefinition
import io.fluidsonic.graphql.GObjectType
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GStringTypeRef
import io.fluidsonic.graphql.GStringValue
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.directives
import io.fluidsonic.graphql.isNotEmpty
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// GraphQL Spec — The __Directive Type
// "All provided directives, including any built-in directive, must be included in the set of returned directives"
// is §3.13.1's own sentence, which `testBuiltinDirectivesPresent` is what pins.
// https://spec.graphql.org/draft/#sec-The-__Directive-Type
// https://spec.graphql.org/draft/#sec-Type-System.Directives.Built-in-Directives
class DirectiveIntrospectionTests {

	@Test
	fun testBuiltinDirectivesPresent() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("dummy" of String) { resolve { "" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __schema {
			    directives { name }
			  }
			}
				""".trimIndent(),
			),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val schemaData = data["__schema"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val directives = schemaData["directives"] as List<Map<String, Any?>>
		val directiveNames = directives.map { it["name"] }

		assertTrue(
			directiveNames.containsAll(listOf("deprecated", "include", "oneOf", "skip", "specifiedBy")),
			"expected every built-in directive to be returned but got: $directiveNames",
		)
	}

	// https://spec.graphql.org/draft/#sec--skip
	@Test
	fun testSkipDirectiveLocations() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("dummy" of String) { resolve { "" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __schema {
			    directives {
			      name
			      locations
			    }
			  }
			}
				""".trimIndent(),
			),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val schemaData = data["__schema"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val directives = schemaData["directives"] as List<Map<String, Any?>>
		val skipDirective = directives.first { it["name"] == "skip" }

		@Suppress("UNCHECKED_CAST")
		val locations = skipDirective["locations"] as List<String>

		// An exact list, not a `contains`: a dropped location is the whole risk here and `contains` could not fail.
		// The order is Appendix D's and graphql@17.0.2's for `@skip`.
		assertEquals(actual = locations, expected = listOf("FIELD", "FRAGMENT_SPREAD", "INLINE_FRAGMENT"))
	}

	// https://spec.graphql.org/draft/#sec--include
	@Test
	fun testIncludeDirectiveLocations() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("dummy" of String) { resolve { "" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __schema {
			    directives {
			      name
			      locations
			    }
			  }
			}
				""".trimIndent(),
			),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val schemaData = data["__schema"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val directives = schemaData["directives"] as List<Map<String, Any?>>
		val includeDirective = directives.first { it["name"] == "include" }

		@Suppress("UNCHECKED_CAST")
		val locations = includeDirective["locations"] as List<String>

		assertEquals(actual = locations, expected = listOf("FIELD", "FRAGMENT_SPREAD", "INLINE_FRAGMENT"))
	}

	@Test
	fun testDeprecatedDirectiveArgs() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("dummy" of String) { resolve { "" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __schema {
			    directives {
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
		val schemaData = data["__schema"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val directives = schemaData["directives"] as List<Map<String, Any?>>
		val deprecatedDirective = directives.first { it["name"] == "deprecated" }

		@Suppress("UNCHECKED_CAST")
		val args = deprecatedDirective["args"] as List<Map<String, Any?>>
		val argNames = args.map { it["name"] }
		assertTrue(argNames.contains("reason"), "Expected 'reason' arg in @deprecated, got: $argNames")
	}

	// `__Directive` declares `isDeprecated: Boolean!` and `deprecationReason: String`, and `@deprecated` lists
	// `DIRECTIVE_DEFINITION` among its locations.
	// https://spec.graphql.org/draft/#sec-The-__Directive-Type
	// https://spec.graphql.org/draft/#sec-Schema-Introspection.Schema-Introspection-Schema
	@Test
	fun testReportsDirectiveDeprecation() = runTest {
		val schema = GSchema(
			GDocument(
				definitions = listOf(
					GDirectiveDefinition(
						name = "old",
						locations = setOf(GDirectiveLocation.FIELD),
						directives = listOf(
							GDirective(
								name = "deprecated",
								arguments = listOf(GArgument(name = "reason", value = GStringValue("Use @fresh."))),
							),
						),
					),
					GDirectiveDefinition(name = "fresh", locations = setOf(GDirectiveLocation.FIELD)),
					GObjectType(
						name = "Query",
						fieldDefinitions = listOf(GFieldDefinition(name = "dummy", type = GStringTypeRef)),
					),
				),
			),
		)
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __schema {
			    directives(includeDeprecated: true) {
			      name
			      isDeprecated
			      deprecationReason
			    }
			  }
			}
				""".trimIndent(),
			),
		)

		assertNull(result["errors"], "the introspection query must be valid, got: ${result["errors"]}")

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val schemaData = data["__schema"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val directives = schemaData["directives"] as List<Map<String, Any?>>

		val deprecatedDirective = directives.first { it["name"] == "old" }
		assertEquals(actual = deprecatedDirective["isDeprecated"], expected = true)
		assertEquals(actual = deprecatedDirective["deprecationReason"], expected = "Use @fresh.")

		val supportedDirective = directives.first { it["name"] == "fresh" }
		assertEquals(actual = supportedDirective["isDeprecated"], expected = false)
		assertEquals(actual = supportedDirective["deprecationReason"], expected = null)
	}

	// `__Schema.directives` "accepts the argument includeDeprecated which defaults to false. If true, deprecated
	// directives are also returned." The built-in directives are never deprecated, so they survive either branch.
	// https://spec.graphql.org/draft/#sec-The-__Schema-Type
	// https://spec.graphql.org/draft/#sec-Schema-Introspection.Deprecation
	@Test
	fun testFiltersDeprecatedDirectives() = runTest {
		val schema = GSchema(
			GDocument(
				definitions = listOf(
					GDirectiveDefinition(
						name = "old",
						locations = setOf(GDirectiveLocation.FIELD),
						directives = listOf(
							GDirective(
								name = "deprecated",
								arguments = listOf(GArgument(name = "reason", value = GStringValue("Use @fresh."))),
							),
						),
					),
					GDirectiveDefinition(name = "fresh", locations = setOf(GDirectiveLocation.FIELD)),
					GObjectType(
						name = "Query",
						fieldDefinitions = listOf(GFieldDefinition(name = "dummy", type = GStringTypeRef)),
					),
				),
			),
		)
		val executor = GExecutor.default(schema = schema)

		suspend fun directiveNames(argument: String): List<String?> {
			val result = executor.serializeResult(executor.execute("{ __schema { directives$argument { name } } }"))
			assertNull(result["errors"], "the introspection query must be valid, got: ${result["errors"]}")

			@Suppress("UNCHECKED_CAST")
			val data = result["data"] as Map<String, Any?>

			@Suppress("UNCHECKED_CAST")
			val schemaData = data["__schema"] as Map<String, Any?>

			@Suppress("UNCHECKED_CAST")
			val directives = schemaData["directives"] as List<Map<String, Any?>>

			return directives.map { it["name"] as String? }
		}

		for (argument in listOf("", "(includeDeprecated: false)")) {
			val names = directiveNames(argument)
			assertFalse(names.contains("old"), "'$argument' must hide the deprecated directive, got: $names")
			assertTrue(names.contains("fresh"), "'$argument' must keep the supported directive, got: $names")
			assertTrue(names.contains("skip"), "'$argument' must keep the built-in directives, got: $names")
		}

		val includedNames = directiveNames("(includeDeprecated: true)")
		assertTrue(includedNames.contains("old"), "'includeDeprecated: true' must return the deprecated directive, got: $includedNames")
		assertTrue(includedNames.contains("fresh"), "'includeDeprecated: true' must return the supported directive, got: $includedNames")
	}

	@Test
	fun testDirectiveHasNameAndLocations() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("dummy" of String) { resolve { "" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __schema {
			    directives {
			      name
			      locations
			    }
			  }
			}
				""".trimIndent(),
			),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val schemaData = data["__schema"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val directives = schemaData["directives"] as List<Map<String, Any?>>
		assertTrue(directives.isNotEmpty(), "Expected at least one directive")
		for (directive in directives) {
			val name = directive["name"] as String?
			assertNotNull(name, "Directive name should not be null")
			assertTrue(name.isNotEmpty(), "Directive name should not be empty")
			@Suppress("UNCHECKED_CAST")
			val locations = directive["locations"] as List<String>
			assertTrue(locations.isNotEmpty(), "Directive '$name' should have at least one location")
		}
	}

	// `locations` reports the definition's own order, not an alphabetised one — §4.2's Stable Ordering asks for the
	// order "the type system definition document" wrote. Both expectations are graphql@17.0.2's response: `@foo`
	// answers `["INLINE_FRAGMENT", "FIELD", "ENUM_VALUE"]` and `@deprecated` answers Appendix D's five in order.
	// https://spec.graphql.org/draft/#sec-Schema-Introspection.Stable-Ordering
	@Test
	fun directiveLocations_reportSourceOrder() = runTest {
		val locations = introspectedDirectiveLocations("directive @foo on INLINE_FRAGMENT | FIELD | ENUM_VALUE type Query { a: String }")

		assertEquals(actual = locations.getValue("foo"), expected = listOf("INLINE_FRAGMENT", "FIELD", "ENUM_VALUE"))
		assertEquals(
			actual = locations.getValue("deprecated"),
			expected = listOf("FIELD_DEFINITION", "ARGUMENT_DEFINITION", "INPUT_FIELD_DEFINITION", "ENUM_VALUE", "DIRECTIVE_DEFINITION"),
		)
	}

	// The `__Directive` shell itself, the way `IntrospectionSchemaMergeTests.schemaType_matchesTheReferenceShape` pins
	// `__Schema`: the field list in Appendix D's order, `locations` fully unwrapped, and the one `args` argument.
	// https://spec.graphql.org/draft/#sec-Appendix-Type-System-Definitions
	@Suppress("UNCHECKED_CAST")
	@Test
	fun directiveType_matchesTheReferenceShape() = runTest {
		val data = introspect(
			sdl = "type Query { a: String }",
			document = "{ __type(name: \"__Directive\") { fields { name type { kind name ofType { kind name ofType { kind name } } } " +
				"args { name type { kind ofType { name } } } } } }",
		)
		val fields = ((data["__type"] as Map<String, Any?>)["fields"] as List<Map<String, Any?>>).associateBy { it["name"] as String }

		assertEquals(
			actual = fields.keys.toList(),
			expected = listOf("name", "description", "isRepeatable", "locations", "args", "isDeprecated", "deprecationReason"),
		)
		assertEquals(
			actual = fields.getValue("locations")["type"],
			expected = mapOf(
				"kind" to "NON_NULL",
				"name" to null,
				"ofType" to mapOf(
					"kind" to "LIST",
					"name" to null,
					"ofType" to mapOf("kind" to "NON_NULL", "name" to null),
				),
			),
		)
		assertEquals(
			actual = fields.getValue("args")["args"],
			expected = listOf(mapOf("name" to "includeDeprecated", "type" to mapOf("kind" to "NON_NULL", "ofType" to mapOf("name" to "Boolean")))),
		)
	}

	// `__DirectiveLocation` is transcribed independently of `GDirectiveLocation`, so only an assertion over the
	// introspected enum catches a value the second transcription dropped or misspelled. graphql@17.0.2 reports a
	// twenty-first value, `FRAGMENT_VARIABLE_DEFINITION`, which the Working Draft does not list — fluid follows the
	// specification here, so this list is deliberately upstream's minus that one.
	// https://spec.graphql.org/draft/#sec-Appendix-Type-System-Definitions
	@Suppress("UNCHECKED_CAST")
	@Test
	fun directiveLocationEnum_listsAllTwentySpecificationLocations() = runTest {
		val data = introspect(sdl = "type Query { a: String }", document = "{ __type(name: \"__DirectiveLocation\") { enumValues { name } } }")
		val values = ((data["__type"] as Map<String, Any?>)["enumValues"] as List<Map<String, Any?>>).map { it["name"] as String }

		assertEquals(
			actual = values,
			expected = listOf(
				"QUERY",
				"MUTATION",
				"SUBSCRIPTION",
				"FIELD",
				"FRAGMENT_DEFINITION",
				"FRAGMENT_SPREAD",
				"INLINE_FRAGMENT",
				"VARIABLE_DEFINITION",
				"SCHEMA",
				"SCALAR",
				"OBJECT",
				"FIELD_DEFINITION",
				"ARGUMENT_DEFINITION",
				"INTERFACE",
				"UNION",
				"ENUM",
				"ENUM_VALUE",
				"INPUT_OBJECT",
				"INPUT_FIELD_DEFINITION",
				"DIRECTIVE_DEFINITION",
			),
		)
	}

	// Both branches of `isRepeatable`; verified against graphql@17.0.2 for the same SDL.
	@Suppress("UNCHECKED_CAST")
	@Test
	fun isRepeatable_reportsTrueForARepeatableDirective() = runTest {
		val data = introspect(
			sdl = "directive @rep repeatable on FIELD directive @once on FIELD type Query { a: String }",
			document = "{ __schema { directives { name isRepeatable } } }",
		)
		val directives = ((data["__schema"] as Map<String, Any?>)["directives"] as List<Map<String, Any?>>)
			.associate { it["name"] as String to it["isRepeatable"] }

		assertEquals(actual = directives["rep"], expected = true)
		assertEquals(actual = directives["once"], expected = false)
		assertEquals(actual = directives["skip"], expected = false)
	}

	// `__Directive.args` carries the same `includeDeprecated` contract as `__Field.args`, which nothing exercised.
	// Both lists are graphql@17.0.2's response for the same SDL.
	// https://spec.graphql.org/draft/#sec-Schema-Introspection.Deprecation
	@Suppress("UNCHECKED_CAST")
	@Test
	fun directiveArgs_filterDeprecatedArguments() = runTest {
		val data = introspect(
			sdl = "directive @d(kept: String, old: String @deprecated(reason: \"gone\")) on FIELD type Query { a: String }",
			document = "{ __schema { directives { name byDefault: args { name } withDeprecated: args(includeDeprecated: true) " +
				"{ name isDeprecated deprecationReason } } } }",
		)
		val directive = ((data["__schema"] as Map<String, Any?>)["directives"] as List<Map<String, Any?>>).single { it["name"] == "d" }

		assertEquals(actual = directive["byDefault"], expected = listOf(mapOf("name" to "kept")))
		assertEquals(
			actual = directive["withDeprecated"],
			expected = listOf(
				mapOf("name" to "kept", "isDeprecated" to false, "deprecationReason" to null),
				mapOf("name" to "old", "isDeprecated" to true, "deprecationReason" to "gone"),
			),
		)
	}
}

/** Executes [document] against the schema [sdl] describes and returns its `data`, failing on any error. */
@Suppress("UNCHECKED_CAST")
private suspend fun introspect(sdl: String, document: String): Map<String, Any?> {
	val executor = GExecutor.default(schema = GSchema.parse(sdl).valueOrThrow())
	val result = executor.serializeResult(executor.execute(document))
	assertNull(result["errors"], "the introspection query must be valid, got: ${result["errors"]}")

	return result["data"] as Map<String, Any?>
}

/** The `locations` every directive of the schema [sdl] describes reports, keyed by directive name. */
@Suppress("UNCHECKED_CAST")
private suspend fun introspectedDirectiveLocations(sdl: String): Map<String, List<String>> {
	val data = introspect(sdl = sdl, document = "{ __schema { directives { name locations } } }")

	return ((data["__schema"] as Map<String, Any?>)["directives"] as List<Map<String, Any?>>)
		.associate { it["name"] as String to it["locations"] as List<String> }
}
