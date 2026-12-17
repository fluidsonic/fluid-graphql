// GraphQL Spec — The __Type Type, and every per-kind subsection
// https://spec.graphql.org/draft/#sec-The-__Type-Type
// https://spec.graphql.org/draft/#sec-The-__Type-Type.Scalar
// https://spec.graphql.org/draft/#sec-The-__Type-Type.Object
// https://spec.graphql.org/draft/#sec-The-__Type-Type.Union
// https://spec.graphql.org/draft/#sec-The-__Type-Type.Interface
// https://spec.graphql.org/draft/#sec-The-__Type-Type.Enum
// https://spec.graphql.org/draft/#sec-The-__Type-Type.Input-Object
// https://spec.graphql.org/draft/#sec-The-__Type-Type.List
// https://spec.graphql.org/draft/#sec-The-__Type-Type.Non-Null
//
// Each subsection lists the fields its kind answers and then says every other field "must return null". A whole-map
// `assertEquals` is what pins both halves at once, so every test here selects the full field set and compares the
// entire map. Every expectation was produced by executing graphql@17.0.2 on the same SDL and the same document.
package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GSchema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/** The full `__Type` field set, minus `description`, spread over every alias the caller names. */
private const val kindFragment = "fragment F on __Type { kind name specifiedByURL isOneOf ofType { name } fields { name } " +
	"interfaces { name } possibleTypes { name } enumValues { name } inputFields { name } }"

/** The same set with `description` and with `possibleTypes`/`interfaces` reporting `kind` as well. */
private const val describedKindFragment = "fragment F on __Type { kind name description specifiedByURL isOneOf fields { name } " +
	"interfaces { name } possibleTypes { name } enumValues { name } inputFields { name } ofType { name } }"

/** Executes [document] against the schema [sdl] describes and returns its `data`, failing on any error. */
@Suppress("UNCHECKED_CAST")
private suspend fun introspectKinds(sdl: String, document: String): Map<String, Any?> {
	val executor = GExecutor.default(schema = GSchema.parse(sdl).valueOrThrow())
	val result = executor.serializeResult(executor.execute(document))
	assertNull(result["errors"], "the introspection query must be valid, got: ${result["errors"]}")

	return result["data"] as Map<String, Any?>
}

class TypeKindIntrospectionTests {

	// §4.2.2's own table across all eight kinds at once: which fields a kind answers and which it nulls.
	@Test
	fun testKindFieldMatrix() = runTest {
		val names = listOf("String", "Custom", "Query", "Named", "Zoo", "MyUnion", "MyEnum", "MyInput", "OneOfInput")
		val data = introspectKinds(
			sdl = matrixSdl,
			document = names.joinToString(separator = " ", prefix = "{ ", postfix = " } $kindFragment") { "$it: __type(name: \"$it\") { ...F }" },
		)

		assertEquals(actual = data["String"], expected = scalarEntry(name = "String", specifiedByURL = null))
		assertEquals(actual = data["Custom"], expected = scalarEntry(name = "Custom", specifiedByURL = "https://example.com/c"))
		assertEquals(
			actual = data["Query"],
			expected = kindEntry(
				kind = "OBJECT",
				name = "Query",
				fields = listOf("name", "z", "u", "e", "i", "c"),
				interfaces = listOf("Zoo", "Named"),
			),
		)
		assertEquals(
			actual = data["Named"],
			expected = kindEntry(
				kind = "INTERFACE",
				name = "Named",
				fields = listOf("name"),
				// An interface implementing none answers the empty list, not `null`.
				interfaces = emptyList(),
				possibleTypes = listOf("Query", "Bee", "Ant"),
			),
		)
		assertEquals(
			actual = data["Zoo"],
			expected = kindEntry(
				kind = "INTERFACE",
				name = "Zoo",
				fields = listOf("name", "z"),
				interfaces = listOf("Named"),
				possibleTypes = listOf("Query"),
			),
		)
		assertEquals(
			actual = data["MyUnion"],
			expected = kindEntry(kind = "UNION", name = "MyUnion", possibleTypes = listOf("Bee", "Ant")),
		)
		assertEquals(actual = data["MyEnum"], expected = kindEntry(kind = "ENUM", name = "MyEnum", enumValues = listOf("ZED", "ALPHA")))
		assertEquals(
			actual = data["MyInput"],
			expected = kindEntry(kind = "INPUT_OBJECT", name = "MyInput", isOneOf = false, inputFields = listOf("zField")),
		)
		assertEquals(
			actual = data["OneOfInput"],
			expected = kindEntry(kind = "INPUT_OBJECT", name = "OneOfInput", isOneOf = true, inputFields = listOf("a", "b")),
		)
	}

	// "`ofType` must return a type of any kind except Non-Null" — and a wrapper's own `name` is `null` at every level,
	// so the chain is the only way to read one. `[Int!]!` unwraps NON_NULL → LIST → NON_NULL → SCALAR Int, and no
	// NON_NULL's `ofType` is itself a NON_NULL.
	@Suppress("UNCHECKED_CAST")
	@Test
	fun testNestedWrapperOfTypeChain() = runTest {
		val data = introspectKinds(
			sdl = "type Query { ln: [Int!]! }",
			document = "{ __type(name: \"Query\") { fields { name type { ...F ofType { ...F ofType { ...F ofType { ...F } } } } } } } " +
				"fragment F on __Type { kind name description specifiedByURL isOneOf fields { name } interfaces { name } " +
				"possibleTypes { name } enumValues { name } inputFields { name } }",
		)
		val field = ((data["__type"] as Map<String, Any?>)["fields"] as List<Map<String, Any?>>).single { it["name"] == "ln" }

		val chain = generateSequence(field["type"] as Map<String, Any?>) { it["ofType"] as Map<String, Any?>? }.toList()

		assertEquals(actual = chain.map { it["kind"] }, expected = listOf("NON_NULL", "LIST", "NON_NULL", "SCALAR"))

		for (wrapper in chain.dropLast(1)) {
			assertEquals(
				actual = wrapper.filterKeys { it != "ofType" },
				expected = mapOf(
					"kind" to wrapper["kind"],
					"name" to null,
					"description" to null,
					"specifiedByURL" to null,
					"isOneOf" to null,
					"fields" to null,
					"interfaces" to null,
					"possibleTypes" to null,
					"enumValues" to null,
					"inputFields" to null,
				),
				message = "a wrapping type must answer null for its own name and for every field of every other kind",
			)
		}
		assertEquals(actual = chain.last()["name"], expected = "Int")
		assertNull(chain.last()["ofType"], "the innermost type wraps nothing")
	}

	// LIST and NON_NULL answer nothing but `kind` and `ofType`, and a wrapper may wrap a wrapper.
	@Suppress("UNCHECKED_CAST")
	@Test
	fun testWrapperTypesReportOnlyKindAndOfType() = runTest {
		val data = introspectKinds(
			sdl = "type Query { lst: [String] lstOfNonNull: [String!]! }",
			document = "{ __type(name: \"Query\") { fields { name type { kind name description specifiedByURL isOneOf fields { name } " +
				"interfaces { name } possibleTypes { name } enumValues { name } inputFields { name } " +
				"ofType { kind name ofType { kind name } } } } } }",
		)
		val fields = ((data["__type"] as Map<String, Any?>)["fields"] as List<Map<String, Any?>>).associateBy { it["name"] as String }

		assertEquals(
			actual = fields.getValue("lst")["type"],
			expected = wrapperEntry(kind = "LIST", ofType = mapOf("kind" to "SCALAR", "name" to "String", "ofType" to null)),
		)
		assertEquals(
			actual = fields.getValue("lstOfNonNull")["type"],
			expected = wrapperEntry(
				kind = "NON_NULL",
				ofType = mapOf("kind" to "LIST", "name" to null, "ofType" to mapOf("kind" to "NON_NULL", "name" to null)),
			),
		)
	}

	// SCALAR: `name`, `description` and `specifiedByURL`; everything else null. `Custom` and `Bare` between them cover
	// both halves of each optional pair.
	@Test
	fun scalarKind_reportsOnlyItsOwnFields() = runTest {
		val data = introspectKinds(
			sdl = "scalar Custom @specifiedBy(url: \"https://example.com/custom\") \"a scalar\" scalar Bare type Query { a: Custom b: Bare }",
			document = "{ Custom: __type(name: \"Custom\") { ...F } Bare: __type(name: \"Bare\") { ...F } } $describedKindFragment",
		)

		assertEquals(
			actual = data["Custom"],
			expected = describedEntry(
				kind = "SCALAR",
				name = "Custom",
				description = null,
				specifiedByURL = "https://example.com/custom",
			),
		)
		assertEquals(actual = data["Bare"], expected = describedEntry(kind = "SCALAR", name = "Bare", description = "a scalar"))
	}

	// OBJECT: `name`, `description`, `fields` and `interfaces`; everything else null — including `isOneOf`.
	@Test
	fun objectKind_reportsOnlyItsOwnFields() = runTest {
		val data = introspectKinds(
			sdl = "\"an object\" type Plain { a: String } type Query { p: Plain }",
			document = "{ __type(name: \"Plain\") { ...F } } $describedKindFragment",
		)

		assertEquals(
			actual = data["__type"],
			expected = describedEntry(
				kind = "OBJECT",
				name = "Plain",
				description = "an object",
				fields = listOf("a"),
				interfaces = emptyList(),
			),
		)
	}

	// UNION: `name`, `description` and `possibleTypes`; `fields` and `interfaces` are null too. Selecting `kind` inside
	// `possibleTypes` is what pins "they must be object types", and the exact list pins that nothing extra leaks.
	@Suppress("UNCHECKED_CAST")
	@Test
	fun unionKind_reportsOnlyItsOwnFields() = runTest {
		val data = introspectKinds(
			sdl = "\"a union\" union U = O type O { keep: String } type Query { u: U }",
			document = "{ __type(name: \"U\") { kind name description specifiedByURL isOneOf fields { name } interfaces { name } " +
				"possibleTypes { name kind } enumValues { name } inputFields { name } ofType { name } } }",
		)

		assertEquals(
			actual = data["__type"],
			expected = mapOf(
				"kind" to "UNION",
				"name" to "U",
				"description" to "a union",
				"specifiedByURL" to null,
				"isOneOf" to null,
				"fields" to null,
				"interfaces" to null,
				"possibleTypes" to listOf(mapOf("name" to "O", "kind" to "OBJECT")),
				"enumValues" to null,
				"inputFields" to null,
				"ofType" to null,
			),
		)
	}

	// INTERFACE: `fields` (with the `includeDeprecated` filter), `interfaces` and `possibleTypes`. `Node` implements
	// `Named`, so asserting `Named`'s possible types exactly is what pins that an *interface* implementor must not
	// appear among them — only object types may.
	@Test
	fun interfaceKind_reportsOnlyItsOwnFields() = runTest {
		val data = introspectKinds(
			sdl = "\"an iface\" interface Named { name: String } " +
				"interface Node implements Named { id: String name: String old: String @deprecated(reason: \"gone\") } " +
				"type ImplA implements Node & Named { id: String name: String old: String @deprecated(reason: \"gone\") } " +
				"type ImplB implements Named { name: String } type Query { n: Node m: Named }",
			document = "{ Node: __type(name: \"Node\") { kind name description specifiedByURL isOneOf byDefault: fields { name } " +
				"withDep: fields(includeDeprecated: true) { name } interfaces { name kind } possibleTypes { name kind } " +
				"enumValues { name } inputFields { name } ofType { name } } " +
				"Named: __type(name: \"Named\") { description interfaces { name } possibleTypes { name kind } } }",
		)

		assertEquals(
			actual = data["Node"],
			expected = mapOf(
				"kind" to "INTERFACE",
				"name" to "Node",
				"description" to null,
				"specifiedByURL" to null,
				"isOneOf" to null,
				"byDefault" to listOf(mapOf("name" to "id"), mapOf("name" to "name")),
				"withDep" to listOf(mapOf("name" to "id"), mapOf("name" to "name"), mapOf("name" to "old")),
				"interfaces" to listOf(mapOf("name" to "Named", "kind" to "INTERFACE")),
				"possibleTypes" to listOf(mapOf("name" to "ImplA", "kind" to "OBJECT")),
				"enumValues" to null,
				"inputFields" to null,
				"ofType" to null,
			),
		)
		assertEquals(
			actual = data["Named"],
			expected = mapOf(
				"description" to "an iface",
				// The empty-set clause: an interface implementing no other interface answers `[]`.
				"interfaces" to emptyList<Map<String, Any?>>(),
				"possibleTypes" to listOf(mapOf("name" to "ImplA", "kind" to "OBJECT"), mapOf("name" to "ImplB", "kind" to "OBJECT")),
			),
		)
	}

	// ENUM: `name`, `description` and `enumValues`; everything else null.
	@Test
	fun enumKind_reportsOnlyItsOwnFields() = runTest {
		val data = introspectKinds(
			sdl = "\"an enum\" enum E { A B } type Query { e: E }",
			document = "{ __type(name: \"E\") { ...F } } $describedKindFragment",
		)

		assertEquals(
			actual = data["__type"],
			expected = describedEntry(kind = "ENUM", name = "E", description = "an enum", enumValues = listOf("A", "B")),
		)
	}

	// INPUT_OBJECT: `inputFields` (with the `includeDeprecated` filter) and `isOneOf`, which is the only kind that
	// answers it at all — `true` for a `@oneOf` input object and `false` for a plain one.
	@Test
	fun testInputObjectTypeReportsEveryField() = runTest {
		val selection = "kind name description specifiedByURL isOneOf fields { name } interfaces { name } possibleTypes { name } " +
			"enumValues { name } ofType { name } inputFields { name } " +
			"withDeprecated: inputFields(includeDeprecated: true) { name isDeprecated deprecationReason }"
		val data = introspectKinds(
			sdl = "input Point @oneOf { x: Int y: Int } input Plain { a: String f: String @deprecated(reason: \"gone\") } " +
				"type Query { p(a: Plain, b: Point): String }",
			document = "{ Point: __type(name: \"Point\") { $selection } Plain: __type(name: \"Plain\") { $selection } }",
		)

		assertEquals(
			actual = data["Point"],
			expected = inputObjectEntry(
				name = "Point",
				isOneOf = true,
				inputFields = listOf("x", "y"),
				withDeprecated = listOf(
					mapOf("name" to "x", "isDeprecated" to false, "deprecationReason" to null),
					mapOf("name" to "y", "isDeprecated" to false, "deprecationReason" to null),
				),
			),
		)
		assertEquals(
			actual = data["Plain"],
			expected = inputObjectEntry(
				name = "Plain",
				isOneOf = false,
				// `f` is absent, which is the `includeDeprecated` default of `false`.
				inputFields = listOf("a"),
				withDeprecated = listOf(
					mapOf("name" to "a", "isDeprecated" to false, "deprecationReason" to null),
					mapOf("name" to "f", "isDeprecated" to true, "deprecationReason" to "gone"),
				),
			),
		)
	}
}

private val matrixSdl = """
	scalar Custom @specifiedBy(url: "https://example.com/c")

	interface Named { name: String }
	interface Zoo implements Named { name: String z: Int }

	type Query implements Zoo & Named { name: String z: Int u: MyUnion e: MyEnum i(x: MyInput): Int c: Custom }

	type Bee implements Named { name: String }
	type Ant implements Named { name: String }

	union MyUnion = Bee | Ant

	enum MyEnum { ZED ALPHA }

	input MyInput { zField: Int }
	input OneOfInput @oneOf { a: Int b: String }
""".trimIndent()

/** One [kindFragment] answer, with every unnamed field defaulting to the `null` its subsection requires. */
private fun kindEntry(
	kind: String,
	name: String?,
	specifiedByURL: String? = null,
	isOneOf: Boolean? = null,
	ofType: Map<String, Any?>? = null,
	fields: List<String>? = null,
	interfaces: List<String>? = null,
	possibleTypes: List<String>? = null,
	enumValues: List<String>? = null,
	inputFields: List<String>? = null,
): Map<String, Any?> = mapOf(
	"kind" to kind,
	"name" to name,
	"specifiedByURL" to specifiedByURL,
	"isOneOf" to isOneOf,
	"ofType" to ofType,
	"fields" to fields?.map { mapOf("name" to it) },
	"interfaces" to interfaces?.map { mapOf("name" to it) },
	"possibleTypes" to possibleTypes?.map { mapOf("name" to it) },
	"enumValues" to enumValues?.map { mapOf("name" to it) },
	"inputFields" to inputFields?.map { mapOf("name" to it) },
)

/** A SCALAR [kindEntry]: every list field, `ofType` and `isOneOf` are null. */
private fun scalarEntry(name: String, specifiedByURL: String?): Map<String, Any?> = kindEntry(kind = "SCALAR", name = name, specifiedByURL = specifiedByURL)

/** One [describedKindFragment] answer, with every unnamed field defaulting to `null`. */
private fun describedEntry(
	kind: String,
	name: String?,
	description: String? = null,
	specifiedByURL: String? = null,
	isOneOf: Boolean? = null,
	fields: List<String>? = null,
	interfaces: List<String>? = null,
	possibleTypes: List<String>? = null,
	enumValues: List<String>? = null,
	inputFields: List<String>? = null,
): Map<String, Any?> = mapOf(
	"kind" to kind,
	"name" to name,
	"description" to description,
	"specifiedByURL" to specifiedByURL,
	"isOneOf" to isOneOf,
	"fields" to fields?.map { mapOf("name" to it) },
	"interfaces" to interfaces?.map { mapOf("name" to it) },
	"possibleTypes" to possibleTypes?.map { mapOf("name" to it) },
	"enumValues" to enumValues?.map { mapOf("name" to it) },
	"inputFields" to inputFields?.map { mapOf("name" to it) },
	"ofType" to null,
)

/** A wrapping type's answer: `kind` and `ofType`, and `null` for every field of every other kind. */
private fun wrapperEntry(kind: String, ofType: Map<String, Any?>): Map<String, Any?> = mapOf(
	"kind" to kind,
	"name" to null,
	"description" to null,
	"specifiedByURL" to null,
	"isOneOf" to null,
	"fields" to null,
	"interfaces" to null,
	"possibleTypes" to null,
	"enumValues" to null,
	"inputFields" to null,
	"ofType" to ofType,
)

/** An INPUT_OBJECT answer over the selection `testInputObjectTypeReportsEveryField` uses. */
private fun inputObjectEntry(name: String, isOneOf: Boolean, inputFields: List<String>, withDeprecated: List<Map<String, Any?>>): Map<String, Any?> = mapOf(
	"kind" to "INPUT_OBJECT",
	"name" to name,
	"description" to null,
	"specifiedByURL" to null,
	"isOneOf" to isOneOf,
	"fields" to null,
	"interfaces" to null,
	"possibleTypes" to null,
	"enumValues" to null,
	"ofType" to null,
	"inputFields" to inputFields.map { mapOf("name" to it) },
	"withDeprecated" to withDeprecated,
)
