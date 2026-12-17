package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.type
import io.fluidsonic.graphql.value
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// GraphQL Spec — Coercing Results
// "Coercing Results" requires the result of an Enum-typed field to be coerced by the type system, and an enum's
// result coercion accepts only a value naming one of its declared values. A resolver answering anything else is
// a field error, so the field becomes null and the error carries that field's position — a non-null position
// propagates it outwards like any other execution error.
//
// Verified against graphql@17.0.2 with the same enum and the same four documents:
//   { ok }     -> data: {"ok":"RED"}, 0 errors
//   { bad }    -> data: {"bad":null},  1 error  `Enum "Color" cannot represent value: "BLUE"`  path=["bad"]
//   { num }    -> data: {"num":null},  1 error  `Enum "Color" cannot represent value: 7`       path=["num"]
//   { badNN }  -> data: null,          1 error  `Enum "Color" cannot represent value: "BLUE"`  path=["badNN"]
// The message wording is fluid's own output-coercion shape rather than upstream's, the same wording fluid already
// uses for a failing *scalar* result coercion, so no new divergence class is introduced here.
// https://spec.graphql.org/draft/#sec-Enums.Result-Coercion
// https://spec.graphql.org/draft/#sec-Value-Completion.Coercing-Results
// https://spec.graphql.org/draft/#CoerceResult()
class EnumResultCoercionTests {

	private val schema = GraphQL.schema {
		val Color by type

		Enum(Color) {
			value("RED")
			value("GREEN")
		}

		Query {
			field("ok" of Color) { resolve { "RED" } }
			field("bad" of Color) { resolve { "BLUE" } }
			field("num" of Color) { resolve { 7 } }
			field("badNN" of !Color) { resolve { "BLUE" } }
		}
	}

	private suspend fun serialize(document: String): Map<String, Any?> {
		val executor = GExecutor.default(schema = schema)

		return executor.serializeResult(executor.execute(document))
	}

	private fun assertSingleErrorPath(result: Map<String, Any?>, expected: List<Any>) {
		val errors = result["errors"] as List<*>
		assertEquals(actual = errors.size, expected = 1, message = "expected exactly one error but got: $result")
		assertEquals(actual = (errors.single() as Map<*, *>)["path"], expected = expected)
	}

	// Guards the coercion against over-reaching: a value that does name a declared enum value must still pass.
	@Test
	fun testValidEnumNameIsCompleted() = runTest {
		val result = serialize("{ ok }")

		assertEquals(actual = result, expected = mapOf("data" to mapOf("ok" to "RED")))
	}

	@Test
	fun testUndefinedEnumNameIsAFieldError() = runTest {
		val result = serialize("{ bad }")

		assertEquals(actual = result["data"], expected = mapOf("bad" to null))
		assertSingleErrorPath(result, listOf("bad"))
	}

	@Test
	fun testWrongTypeForEnumIsAFieldError() = runTest {
		val result = serialize("{ num }")

		assertEquals(actual = result["data"], expected = mapOf("num" to null))
		assertSingleErrorPath(result, listOf("num"))
	}

	// The new error must travel the same path a failing scalar coercion already does, so a non-null frame nullifies
	// outwards instead of the error escaping. Mirrors `NullPropagationTests.testRootNonNullFailingOutputCoercion_nullifiesData`.
	@Test
	fun testUndefinedEnumNameInNonNullPositionNullifiesData() = runTest {
		val result = serialize("{ badNN }")

		assertTrue(result.containsKey("data"), "expected the 'data' key to be present but got: $result")
		assertEquals(actual = result["data"], expected = null)
		assertSingleErrorPath(result, listOf("badNN"))
	}
}
