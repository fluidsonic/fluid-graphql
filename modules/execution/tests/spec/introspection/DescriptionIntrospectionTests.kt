// GraphQL Spec — Type System Descriptions
// https://spec.graphql.org/draft/#sec-Type-System-Descriptions
//
// "All types and directives … as well as the schema itself, may be described … Descriptions are made available via
// introspection." Two halves, tested separately below: a description the *document* writes must reach introspection at
// every position that admits one (Example № 36), and the descriptions the *library* owns — the built-in scalars and
// the introspection types — must be there too.
//
// Every expectation was produced by executing graphql@17.0.2 on the same input.
package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GSchema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

@Suppress("UNCHECKED_CAST")
private suspend fun introspect(sdl: String, document: String): Map<String, Any?> {
	val executor = GExecutor.default(schema = GSchema.parse(sdl).valueOrThrow())

	return executor.serializeResult(executor.execute(document))["data"] as Map<String, Any?>
}

/** The `description` of every type the schema reports, keyed by type name. */
@Suppress("UNCHECKED_CAST")
private suspend fun typeDescriptions(sdl: String): Map<String, String?> {
	val data = introspect(sdl = sdl, document = "{ __schema { types { name description } } }")
	val types = (data["__schema"] as Map<String, Any?>)["types"] as List<Map<String, Any?>>

	return types.associate { it["name"] as String to it["description"] as String? }
}

class DescriptionIntrospectionTests {

	// Example № 36 — a description written at every position the example uses must be readable through introspection.
	@Test
	fun example36Descriptions_reachIntrospection() = runTest {
		val data = introspect(
			sdl = example36Sdl,
			document = "{ __schema { description } " +
				"q: __type(name: \"Query\") { description fields { name description args { name description } } } " +
				"l: __type(name: \"Language\") { description enumValues { name description } } }",
		)

		@Suppress("UNCHECKED_CAST")
		val schemaData = data["__schema"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val queryType = data["q"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val languageType = data["l"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val translateField = (queryType["fields"] as List<Map<String, Any?>>).single { it["name"] == "translate" }

		@Suppress("UNCHECKED_CAST")
		val translateArguments = (translateField["args"] as List<Map<String, Any?>>)
			.associate { it["name"] as String to it["description"] as String? }

		@Suppress("UNCHECKED_CAST")
		val languageValues = (languageType["enumValues"] as List<Map<String, Any?>>)
			.associate { it["name"] as String to it["description"] as String? }

		assertEquals(actual = schemaData["description"], expected = "A simple GraphQL schema which is well described.")
		assertEquals(actual = queryType["description"], expected = "Root type for all your query operations")
		assertEquals(actual = translateField["description"], expected = "Translates a string from a given language into a different language.")
		assertEquals(
			actual = translateArguments,
			expected = mapOf(
				"fromLanguage" to "The language that the string is currently in.",
				"toLanguage" to "The language that the string should be translated to.",
				"text" to "The text to be translated.",
			),
		)
		assertEquals(actual = languageType["description"], expected = "The set of languages you can choose from.")
		assertEquals(
			actual = languageValues,
			expected = mapOf(
				"ENGLISH" to "The English language",
				"FRENCH" to "The French language",
				"GERMAN" to "The German language",
			),
		)
	}

	// The library-owned half. Every built-in scalar and every introspection type carries the description graphql-js
	// gives it; a type the document writes without one reports `null`.
	@Test
	fun everyDescribableTypeReachesIntrospectionWithItsDescription() = runTest {
		val descriptions = typeDescriptions("type Query { a: Int, b: Float, c: String, d: Boolean, e: ID, u: Undescribed } type Undescribed { x: Int }")

		assertEquals(
			actual = descriptions,
			expected = mapOf(
				"Query" to null,
				"Undescribed" to null,
				"Boolean" to "The `Boolean` scalar type represents `true` or `false`.",
				"Float" to "The `Float` scalar type represents signed double-precision fractional values as specified by " +
					"[IEEE 754](https://en.wikipedia.org/wiki/IEEE_floating_point).",
				"ID" to "The `ID` scalar type represents a unique identifier, often used to refetch an object or as key for a cache. " +
					"The ID type appears in a JSON response as a String; however, it is not intended to be human-readable. " +
					"When expected as an input type, any string (such as `\"4\"`) or integer (such as `4`) input value will be accepted as an ID.",
				"Int" to "The `Int` scalar type represents non-fractional signed whole numeric values. " +
					"Int can represent values between -(2^31) and 2^31 - 1.",
				"String" to "The `String` scalar type represents textual data, represented as UTF-8 character sequences. " +
					"The String type is most often used by GraphQL to represent free-form human-readable text.",
				"__Directive" to "A Directive provides a way to describe alternate runtime execution and type validation behavior " +
					"in a GraphQL document.\n\nIn some cases, you need to provide options to alter GraphQL's execution behavior in ways " +
					"field arguments will not suffice, such as conditionally including or skipping a field. Directives provide this by " +
					"describing additional information to the executor.",
				"__DirectiveLocation" to "A Directive can be adjacent to many parts of the GraphQL language, a __DirectiveLocation " +
					"describes one such possible adjacencies.",
				"__EnumValue" to "One possible value for a given Enum. Enum values are unique values, not a placeholder for a string " +
					"or numeric value. However an Enum value is returned in a JSON response as a string.",
				"__Field" to "Object and Interface types are described by a list of Fields, each of which has a name, potentially a list " +
					"of arguments, and a return type.",
				"__InputValue" to "Arguments provided to Fields or Directives and the input fields of an InputObject are represented as " +
					"Input Values which describe their type and optionally a default value.",
				"__Schema" to "A GraphQL Schema defines the capabilities of a GraphQL server. It exposes all available types and " +
					"directives on the server, as well as the entry points for query, mutation, and subscription operations.",
				"__Type" to "The fundamental unit of any GraphQL Schema is the type. There are many kinds of types in GraphQL as " +
					"represented by the `__TypeKind` enum.\n\nDepending on the kind of a type, certain fields describe information about " +
					"that type. Scalar types provide no information beyond a name, description and optional `specifiedByURL`, while Enum " +
					"types provide their values. Object and Interface types provide the fields they describe. Abstract types, Union and " +
					"Interface, provide the Object types possible at runtime. List and NonNull types compose other types.",
				"__TypeKind" to "An enum describing what kind of type a given `__Type` is.",
			),
		)
	}

	// "All types in the introspection system provide a `description` field of type `String`" — nullable `String`, so a
	// `String!` regression must fail. `__TypeKind` and `__DirectiveLocation` are the two introspection types the claim
	// cannot reach: an enum has no `fields` at all, which is why they are asserted separately here. Every expectation is
	// graphql@17.0.2's response for the same schema.
	// https://spec.graphql.org/draft/#sec-Schema-Introspection.First-Class-Documentation
	@Test
	fun everyIntrospectionTypeDeclaresANullableStringDescription() = runTest {
		val objectTypeNames = listOf("__Schema", "__Type", "__Field", "__InputValue", "__EnumValue", "__Directive")
		val enumTypeNames = listOf("__TypeKind", "__DirectiveLocation")
		val document = (objectTypeNames + enumTypeNames)
			.joinToString(separator = " ", prefix = "{ ", postfix = " }") { name ->
				"$name: __type(name: \"$name\") { kind fields { name type { kind name ofType { kind name } } } }"
			}
		val data = introspect(sdl = "type Query { a: Int }", document = document)

		val nullableString = mapOf("kind" to "SCALAR", "name" to "String", "ofType" to null)
		val actual = (objectTypeNames + enumTypeNames).associateWith { name ->
			@Suppress("UNCHECKED_CAST")
			val type = data[name] as Map<String, Any?>

			@Suppress("UNCHECKED_CAST")
			val fields = type["fields"] as List<Map<String, Any?>>?

			type["kind"] to fields?.singleOrNull { it["name"] == "description" }?.get("type")
		}

		assertEquals(
			actual = actual,
			expected = mapOf(
				"__Schema" to ("OBJECT" to nullableString),
				"__Type" to ("OBJECT" to nullableString),
				"__Field" to ("OBJECT" to nullableString),
				"__InputValue" to ("OBJECT" to nullableString),
				"__EnumValue" to ("OBJECT" to nullableString),
				"__Directive" to ("OBJECT" to nullableString),
				// An enum reports no `fields` at all, which is why the claim above is scoped to the six object types.
				"__TypeKind" to ("ENUM" to null),
				"__DirectiveLocation" to ("ENUM" to null),
			),
		)
	}
}

private val example36Sdl = """
	${"\"\"\""}
	A simple GraphQL schema which is well described.
	${"\"\"\""}
	schema {
	  query: Query
	}

	"Root type for all your query operations"
	type Query {
	  "Translates a string from a given language into a different language."
	  translate(
	    "The language that the string is currently in."
	    fromLanguage: Language

	    "The language that the string should be translated to."
	    toLanguage: Language

	    "The text to be translated."
	    text: String
	  ): String
	}

	"The set of languages you can choose from."
	enum Language {
	  "The English language"
	  ENGLISH

	  "The French language"
	  FRENCH

	  "The German language"
	  GERMAN
	}
""".trimIndent()
