package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GSchema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// GraphQL Spec — Stable Ordering
// https://spec.graphql.org/draft/#sec-Schema-Introspection.Stable-Ordering
//
// "Fields, arguments, values, and directives should be ordered in the same order as they appear in the type system
// definition document" — so every list below must come back in *source* order, and every expectation is deliberately
// non-alphabetical to make an alphabetising implementation fail. Each one is the raw response of graphql@17.0.2 for
// this very SDL.
class StableOrderingTests {

	@Suppress("UNCHECKED_CAST")
	@Test
	fun everyIntrospectedListKeepsItsSourceOrder() = runTest {
		val executor = GExecutor.default(schema = GSchema.parse(sdl).valueOrThrow())
		val result = executor.serializeResult(
			executor.execute(
				"""
				{
				  q: __type(name: "Query") { fields { name args { name } } interfaces { name } }
				  e: __type(name: "MyEnum") { enumValues { name } }
				  i: __type(name: "MyInput") { inputFields { name } }
				  u: __type(name: "MyUnion") { possibleTypes { name } }
				  n: __type(name: "Named") { possibleTypes { name } }
				  __schema { directives { name locations } }
				}
				""".trimIndent(),
			),
		)
		assertNull(result["errors"], "the introspection query must be valid, got: ${result["errors"]}")

		val data = result["data"] as Map<String, Any?>
		val queryType = data["q"] as Map<String, Any?>
		val queryFields = queryType["fields"] as List<Map<String, Any?>>

		assertEquals(actual = queryFields.map { it["name"] }, expected = listOf("name", "z", "zzz", "u", "e", "i"))
		assertEquals(
			actual = queryFields.single { it["name"] == "zzz" }["args"],
			expected = listOf(mapOf("name" to "zArg"), mapOf("name" to "aArg")),
		)
		assertEquals(actual = queryType["interfaces"], expected = listOf(mapOf("name" to "Zoo"), mapOf("name" to "Named")))
		assertEquals(
			actual = (data["e"] as Map<String, Any?>)["enumValues"],
			expected = listOf(mapOf("name" to "ZED"), mapOf("name" to "ALPHA"), mapOf("name" to "MIDDLE")),
		)
		assertEquals(
			actual = (data["i"] as Map<String, Any?>)["inputFields"],
			expected = listOf(mapOf("name" to "zField"), mapOf("name" to "aField")),
		)
		assertEquals(
			actual = (data["u"] as Map<String, Any?>)["possibleTypes"],
			expected = listOf(mapOf("name" to "Bee"), mapOf("name" to "Ant")),
		)
		assertEquals(
			actual = (data["n"] as Map<String, Any?>)["possibleTypes"],
			expected = listOf(mapOf("name" to "Query"), mapOf("name" to "Bee"), mapOf("name" to "Ant")),
			message = "an interface's possible types follow the document's own declaration order",
		)

		val directives = (data["__schema"] as Map<String, Any?>)["directives"] as List<Map<String, Any?>>

		assertEquals(
			actual = directives.map { it["name"] },
			expected = listOf("zLast", "deprecated", "include", "oneOf", "skip", "specifiedBy"),
			message = "the document's own directive comes before the library's built-ins",
		)
		assertEquals(
			actual = directives.single { it["name"] == "zLast" }["locations"],
			expected = listOf("FIELD", "QUERY", "OBJECT", "SCALAR"),
		)
	}
}

private val sdl = """
	directive @zLast on FIELD | QUERY | OBJECT | SCALAR

	interface Named { name: String }
	interface Zoo implements Named { name: String z: Int }

	type Query implements Zoo & Named { name: String z: Int zzz(zArg: Int, aArg: Int): Int u: MyUnion e: MyEnum i(x: MyInput): Int }

	type Bee implements Named { name: String }
	type Ant implements Named { name: String }

	union MyUnion = Bee | Ant

	enum MyEnum { ZED ALPHA MIDDLE }

	input MyInput { zField: Int aField: Int }
""".trimIndent()
