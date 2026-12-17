// GraphQL Spec — Appendix: Type System Definitions
// https://spec.graphql.org/draft/#sec-Appendix-Type-System-Definitions
//
// The appendix lists every type system definition the specification itself declares: five scalars, five directives,
// six introspection object types and two introspection enums. This class asserts all of it against one live
// introspection result, transcribed literally from `/tmp/claude-501/spec/sec-Appendix-Type-System-Definitions.txt`.
//
// "The order of types, fields, arguments, values and directives is non-normative", so names are compared as sets and
// fields as a map keyed by name — but each field's *rendered type* is compared exactly, since the appendix does fix
// those. Ordering within a schema is a separate, stronger claim and lives in `StableOrderingTests`.
//
// graphql@17.0.2's `printType(introspectionTypes)` and `specifiedDirectives` agree with every line below except one:
// it lists a twenty-first `__DirectiveLocation` value, `FRAGMENT_VARIABLE_DEFINITION`, which the Working Draft does
// not have. Asserting the set *and* its size is what keeps a later pass from "fixing" fluid toward upstream there.
package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GSchema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AppendixDReferenceSchemaTests {

	@Test
	fun appendixDeclaresEveryTypeWithItsKind() = runTest {
		val data = introspectAppendixD()

		assertEquals(
			actual = typeKinds(data),
			expected = mapOf(
				// The schema's own root, which is everything the SDL below declares.
				"Query" to "OBJECT",
				"String" to "SCALAR",
				"Int" to "SCALAR",
				"Float" to "SCALAR",
				"Boolean" to "SCALAR",
				"ID" to "SCALAR",
				"__Schema" to "OBJECT",
				"__Type" to "OBJECT",
				"__Field" to "OBJECT",
				"__InputValue" to "OBJECT",
				"__EnumValue" to "OBJECT",
				"__Directive" to "OBJECT",
				"__TypeKind" to "ENUM",
				"__DirectiveLocation" to "ENUM",
			),
			message = "every definition the appendix declares must be in the schema, with the kind it gives it",
		)
	}

	@Test
	fun appendixDeclaresEveryIntrospectionFieldsType() = runTest {
		val data = introspectAppendixD()

		assertEquals(
			actual = fieldTypes(data, "__Schema"),
			expected = mapOf(
				"description" to "String",
				"types" to "[__Type!]!",
				"queryType" to "__Type!",
				"mutationType" to "__Type",
				"subscriptionType" to "__Type",
				"directives" to "[__Directive!]!",
			),
		)
		assertEquals(
			actual = fieldTypes(data, "__Type"),
			expected = mapOf(
				"kind" to "__TypeKind!",
				"name" to "String",
				"description" to "String",
				"specifiedByURL" to "String",
				"fields" to "[__Field!]",
				"interfaces" to "[__Type!]",
				"possibleTypes" to "[__Type!]",
				"enumValues" to "[__EnumValue!]",
				"inputFields" to "[__InputValue!]",
				"ofType" to "__Type",
				"isOneOf" to "Boolean",
			),
		)
		assertEquals(
			actual = fieldTypes(data, "__Field"),
			expected = mapOf(
				"name" to "String!",
				"description" to "String",
				"args" to "[__InputValue!]!",
				"type" to "__Type!",
				"isDeprecated" to "Boolean!",
				"deprecationReason" to "String",
			),
		)
	}

	@Test
	fun appendixDeclaresEveryIntrospectionFieldsTypeContinued() = runTest {
		val data = introspectAppendixD()

		assertEquals(
			actual = fieldTypes(data, "__InputValue"),
			expected = mapOf(
				"name" to "String!",
				"description" to "String",
				"type" to "__Type!",
				"defaultValue" to "String",
				"isDeprecated" to "Boolean!",
				"deprecationReason" to "String",
			),
		)
		assertEquals(
			actual = fieldTypes(data, "__EnumValue"),
			expected = mapOf(
				"name" to "String!",
				"description" to "String",
				"isDeprecated" to "Boolean!",
				"deprecationReason" to "String",
			),
		)
		assertEquals(
			actual = fieldTypes(data, "__Directive"),
			expected = mapOf(
				"name" to "String!",
				"description" to "String",
				"isRepeatable" to "Boolean!",
				"locations" to "[__DirectiveLocation!]!",
				"args" to "[__InputValue!]!",
				"isDeprecated" to "Boolean!",
				"deprecationReason" to "String",
			),
		)
	}

	// The six `includeDeprecated`-bearing fields, and only those six, take an argument at all.
	@Test
	fun appendixDeclaresIncludeDeprecatedOnSixFieldsOnly() = runTest {
		val data = introspectAppendixD()

		assertEquals(
			actual = fieldArguments(data),
			expected = mapOf(
				"__Schema.directives" to listOf("includeDeprecated: Boolean! = false"),
				"__Type.fields" to listOf("includeDeprecated: Boolean! = false"),
				"__Type.enumValues" to listOf("includeDeprecated: Boolean! = false"),
				"__Type.inputFields" to listOf("includeDeprecated: Boolean! = false"),
				"__Field.args" to listOf("includeDeprecated: Boolean! = false"),
				"__Directive.args" to listOf("includeDeprecated: Boolean! = false"),
			),
		)
	}

	@Test
	fun appendixDeclaresBothIntrospectionEnums() = runTest {
		val data = introspectAppendixD()

		assertEquals(
			actual = enumValues(data, "tk"),
			expected = setOf("SCALAR", "OBJECT", "INTERFACE", "UNION", "ENUM", "INPUT_OBJECT", "LIST", "NON_NULL"),
		)

		val directiveLocations = enumValues(data, "dl")

		assertEquals(actual = directiveLocations.size, expected = 20, message = "the appendix lists twenty directive locations")
		assertEquals(
			actual = directiveLocations,
			expected = setOf(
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

	@Test
	fun appendixDeclaresTheFiveBuiltinDirectives() = runTest {
		val data = introspectAppendixD()

		assertEquals(
			actual = directives(data),
			expected = mapOf(
				"include" to (listOf("if: Boolean!") to setOf("FIELD", "FRAGMENT_SPREAD", "INLINE_FRAGMENT")),
				"skip" to (listOf("if: Boolean!") to setOf("FIELD", "FRAGMENT_SPREAD", "INLINE_FRAGMENT")),
				"deprecated" to (
					listOf("reason: String! = \"No longer supported\"") to
						setOf("FIELD_DEFINITION", "ARGUMENT_DEFINITION", "INPUT_FIELD_DEFINITION", "ENUM_VALUE", "DIRECTIVE_DEFINITION")
					),
				"specifiedBy" to (listOf("url: String!") to setOf("SCALAR")),
				"oneOf" to (emptyList<String>() to setOf("INPUT_OBJECT")),
			),
		)
	}
}

// The five built-in scalars are registered only when the schema refers to them, so the query root names all five.
// That behaviour is `SchemaIntrospectionTests.testSchemaTypesOmitUnreferencedBuiltinScalars`'s subject, not this one's.
private const val appendixDSdl = "type Query { s: String i: Int f: Float b: Boolean id: ID }"

/** Unwraps `kind`/`name`/`ofType` up to four levels, which covers every type the appendix declares. */
private const val typeFragment = "fragment T on __Type { kind name ofType { kind name ofType { kind name ofType { kind name } } } }"

private const val fieldsFragment = "fragment Fields on __Type { fields { name type { ...T } args { name defaultValue type { ...T } } } }"

/** Executes the one introspection query every assertion above reads, and returns its `data`. */
@Suppress("UNCHECKED_CAST")
private suspend fun introspectAppendixD(): Map<String, Any?> {
	val executor = GExecutor.default(schema = GSchema.parse(appendixDSdl).valueOrThrow())
	val result = executor.serializeResult(
		executor.execute(
			"""
			{
			  __schema {
			    types { name kind }
			    directives { name locations args { name defaultValue type { ...T } } }
			  }
			  Schema: __type(name: "__Schema") { ...Fields }
			  Type: __type(name: "__Type") { ...Fields }
			  Field: __type(name: "__Field") { ...Fields }
			  InputValue: __type(name: "__InputValue") { ...Fields }
			  EnumValue: __type(name: "__EnumValue") { ...Fields }
			  Directive: __type(name: "__Directive") { ...Fields }
			  tk: __type(name: "__TypeKind") { enumValues { name } }
			  dl: __type(name: "__DirectiveLocation") { enumValues { name } }
			}
			$fieldsFragment
			$typeFragment
			""".trimIndent(),
		),
	)
	assertNull(result["errors"], "the introspection query must be valid, got: ${result["errors"]}")

	return result["data"] as Map<String, Any?>
}

/** Renders the `...T` answer [type] as GraphQL type syntax — `[__Type!]!` and so on. */
private fun renderType(type: Map<String, Any?>): String {
	@Suppress("UNCHECKED_CAST")
	val ofType = type["ofType"] as Map<String, Any?>?

	return when (type["kind"]) {
		"NON_NULL" -> renderType(checkNotNull(ofType)) + "!"
		"LIST" -> "[" + renderType(checkNotNull(ofType)) + "]"
		else -> type["name"] as String
	}
}

/** The `kind` of every type the schema reports, keyed by type name. */
@Suppress("UNCHECKED_CAST")
private fun typeKinds(data: Map<String, Any?>): Map<String, String> = ((data["__schema"] as Map<String, Any?>)["types"] as List<Map<String, Any?>>)
	.associate { it["name"] as String to it["kind"] as String }

/** The rendered type of every field of the introspection type [name], keyed by field name. */
@Suppress("UNCHECKED_CAST")
private fun fieldTypes(data: Map<String, Any?>, name: String): Map<String, String> =
	((data[name.removePrefix("__")] as Map<String, Any?>)["fields"] as List<Map<String, Any?>>)
		.associate { it["name"] as String to renderType(it["type"] as Map<String, Any?>) }

/** Every `<type>.<field>` that declares an argument, mapped to its arguments rendered as `name: Type = default`. */
@Suppress("UNCHECKED_CAST")
private fun fieldArguments(data: Map<String, Any?>): Map<String, List<String>> =
	listOf("__Schema", "__Type", "__Field", "__InputValue", "__EnumValue", "__Directive")
		.flatMap { typeName ->
			((data[typeName.removePrefix("__")] as Map<String, Any?>)["fields"] as List<Map<String, Any?>>).mapNotNull { field ->
				val arguments = field["args"] as List<Map<String, Any?>>

				arguments
					.takeIf { it.isNotEmpty() }
					?.let { "$typeName.${field["name"]}" to it.map(::renderArgument) }
			}
		}
		.toMap()

/** The `enumValues` of the aliased introspection enum [alias], as a set. */
@Suppress("UNCHECKED_CAST")
private fun enumValues(data: Map<String, Any?>, alias: String): Set<String> = ((data[alias] as Map<String, Any?>)["enumValues"] as List<Map<String, Any?>>)
	.mapTo(mutableSetOf()) { it["name"] as String }

/** Every directive the schema reports, mapped to its rendered arguments and its set of locations. */
@Suppress("UNCHECKED_CAST")
private fun directives(data: Map<String, Any?>): Map<String, Pair<List<String>, Set<String>>> =
	((data["__schema"] as Map<String, Any?>)["directives"] as List<Map<String, Any?>>)
		.associate { directive ->
			directive["name"] as String to (
				(directive["args"] as List<Map<String, Any?>>).map(::renderArgument) to
					(directive["locations"] as List<String>).toSet()
				)
		}

/** Renders one `__InputValue` answer as `name: Type` or `name: Type = default`. */
@Suppress("UNCHECKED_CAST")
private fun renderArgument(argument: Map<String, Any?>): String {
	val rendered = "${argument["name"]}: ${renderType(argument["type"] as Map<String, Any?>)}"

	return when (val defaultValue = argument["defaultValue"] as String?) {
		null -> rendered
		else -> "$rendered = $defaultValue"
	}
}
