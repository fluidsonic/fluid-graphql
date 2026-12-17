/*
 * §3.11.2's own table, walked on BOTH input paths — the literal path (`NodeInputConverter.coerceValueForList`) and
 * the variable path (`VariableInputConverter.coerceValueForList`).
 *
 * Expected Type   Provided Value    Coerced Value
 * [Int]           [1, 2, 3]         [1, 2, 3]
 * [Int]           [1, "b", true]    Error: Incorrect item value
 * [Int]           1                 [1]
 * [Int]           null              null
 * [[Int]]         [[1], [2, 3]]     [[1], [2, 3]]
 * [[Int]]         [1, 2, 3]         [[1], [2], [3]]
 * [[Int]]         [1, null, 3]      [[1], null, [3]]
 * [[Int]]         [[1], ["b"]]      Error: Incorrect item value
 * [[Int]]         1                 [[1]]
 * [[Int]]         null              null
 *
 * The document is parsed and executed WITHOUT validation so that coercion, not the validator, decides every cell.
 * The `echo` resolver renders the coerced argument as `<simpleName>:<toString>`, so the value never passes back
 * through output coercion. Every cell was captured by running the library; a changed cell is a behavioural change.
 *
 * `GTypeRef("[Int]")` does NOT parse a wrapper and throws `Unknown type "[Int]"`, so the wrapping types are built
 * with `GListTypeRef` explicitly.
 */
package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GListTypeRef
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GTypeRef
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.arguments
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

private val intListRef = GListTypeRef(GTypeRef("Int"))
private val intListListRef = GListTypeRef(GListTypeRef(GTypeRef("Int")))

private fun render(value: Any?): String = when (value) {
	null -> "null"
	is List<*> -> value.joinToString(prefix = "[", postfix = "]") { render(it) }
	else -> "${value::class.simpleName}:$value"
}

private fun echoSchema(type: GTypeRef): GSchema = GraphQL.schema {
	Query {
		field("echo" of String) {
			argument("value" of type)
			resolve { render(arguments["value"]) }
		}
	}
}

@Suppress("UNCHECKED_CAST")
private fun readCell(result: Map<String, Any?>): String {
	val message = (result["errors"] as List<Map<String, Any?>>?)?.firstOrNull()?.get("message") as String?

	return when {
		!result.containsKey("data") -> "REQUEST-ERROR: ${message?.lineSequence()?.first()}"
		message !== null -> "ERROR: ${message.lineSequence().first()}"
		else -> (result["data"] as Map<String, Any?>?)?.get("echo") as String? ?: "ABSENT"
	}
}

private suspend fun literalCell(type: GTypeRef, literal: String): String {
	val executor = GExecutor.default(schema = echoSchema(type))
	val result = executor.serializeResult(executor.execute(GDocument.parse("{ echo(value: $literal) }").valueOrThrow()))

	return readCell(result)
}

private suspend fun variableCell(type: GTypeRef, typeName: String, value: Any?): String {
	val executor = GExecutor.default(schema = echoSchema(type))
	val result = executor.serializeResult(
		executor.execute(
			document = GDocument.parse("query q(\$v: $typeName) { echo(value: \$v) }").valueOrThrow(),
			variableValues = mapOf("v" to value),
		),
	)

	return readCell(result)
}

// https://spec.graphql.org/draft/#sec-List.Input-Coercion
class ListInputCoercionMatrixTests {

	@Test
	fun testLiteralPathMatchesTheSpecificationTable() = runTest {
		assertEquals(
			actual = mapOf(
				"[Int] <- [1, 2, 3]" to literalCell(intListRef, "[1, 2, 3]"),
				"""[Int] <- [1, "b", true]""" to literalCell(intListRef, """[1, "b", true]"""),
				"[Int] <- 1" to literalCell(intListRef, "1"),
				"[Int] <- null" to literalCell(intListRef, "null"),
				"[[Int]] <- [[1], [2, 3]]" to literalCell(intListListRef, "[[1], [2, 3]]"),
				"[[Int]] <- [1, 2, 3]" to literalCell(intListListRef, "[1, 2, 3]"),
				"[[Int]] <- [1, null, 3]" to literalCell(intListListRef, "[1, null, 3]"),
				"""[[Int]] <- [[1], ["b"]]""" to literalCell(intListListRef, """[[1], ["b"]]"""),
				"[[Int]] <- 1" to literalCell(intListListRef, "1"),
				"[[Int]] <- null" to literalCell(intListListRef, "null"),
			),
			expected = mapOf(
				"[Int] <- [1, 2, 3]" to "[Int:1, Int:2, Int:3]",
				// "Error: Incorrect item value". The `List value` prefix names the value the ARGUMENT was given —
				// the whole list — while the parenthetical names the item that failed.
				"""[Int] <- [1, "b", true]""" to
					"""ERROR: List value is not valid for type 'Int' in argument 'value' with type '[Int]' """ +
					"""(Int cannot represent non-integer value: "b").""",
				// "the result of input coercion is a list of size one"
				"[Int] <- 1" to "[Int:1]",
				"[Int] <- null" to "null",
				"[[Int]] <- [[1], [2, 3]]" to "[[Int:1], [Int:2, Int:3]]",
				// "note this may apply recursively for nested lists"
				"[[Int]] <- [1, 2, 3]" to "[[Int:1], [Int:2], [Int:3]]",
				"[[Int]] <- [1, null, 3]" to "[[Int:1], null, [Int:3]]",
				"""[[Int]] <- [[1], ["b"]]""" to
					"""ERROR: List value is not valid for type 'Int' in argument 'value' with type '[[Int]]' """ +
					"""(Int cannot represent non-integer value: "b").""",
				"[[Int]] <- 1" to "[[Int:1]]",
				"[[Int]] <- null" to "null",
			),
		)
	}

	@Test
	fun testVariablePathMatchesTheSpecificationTable() = runTest {
		assertEquals(
			actual = mapOf(
				"[Int] <- [1, 2, 3]" to variableCell(intListRef, "[Int]", listOf(1, 2, 3)),
				"""[Int] <- [1, "b", true]""" to variableCell(intListRef, "[Int]", listOf(1, "b", true)),
				"[Int] <- 1" to variableCell(intListRef, "[Int]", 1),
				"[Int] <- null" to variableCell(intListRef, "[Int]", null),
				"[[Int]] <- [[1], [2, 3]]" to variableCell(intListListRef, "[[Int]]", listOf(listOf(1), listOf(2, 3))),
				"[[Int]] <- [1, 2, 3]" to variableCell(intListListRef, "[[Int]]", listOf(1, 2, 3)),
				"[[Int]] <- [1, null, 3]" to variableCell(intListListRef, "[[Int]]", listOf(1, null, 3)),
				"""[[Int]] <- [[1], ["b"]]""" to variableCell(intListListRef, "[[Int]]", listOf(listOf(1), listOf("b"))),
				"[[Int]] <- 1" to variableCell(intListListRef, "[[Int]]", 1),
				"[[Int]] <- null" to variableCell(intListListRef, "[[Int]]", null),
			),
			expected = mapOf(
				"[Int] <- [1, 2, 3]" to "[Int:1, Int:2, Int:3]",
				// "Error: Incorrect item value", reached before execution begins, hence a REQUEST error. The variable
				// path names the failing item's own path (`v[1]`) where the literal path named the argument.
				"""[Int] <- [1, "b", true]""" to
					"REQUEST-ERROR: String value is not valid for type 'Int' in variable 'v[1]' with type '[Int]' " +
					"(Int cannot represent non-integer value: \"b\").",
				"[Int] <- 1" to "[Int:1]",
				"[Int] <- null" to "null",
				"[[Int]] <- [[1], [2, 3]]" to "[[Int:1], [Int:2, Int:3]]",
				"[[Int]] <- [1, 2, 3]" to "[[Int:1], [Int:2], [Int:3]]",
				"[[Int]] <- [1, null, 3]" to "[[Int:1], null, [Int:3]]",
				"""[[Int]] <- [[1], ["b"]]""" to
					"REQUEST-ERROR: String value is not valid for type 'Int' in variable 'v[1][0]' with type '[[Int]]' " +
					"(Int cannot represent non-integer value: \"b\").",
				"[[Int]] <- 1" to "[[Int:1]]",
				"[[Int]] <- null" to "null",
			),
		)
	}

	// The variable path must accept every shape the OUTPUT side already accepts as a list — `Iterable`, `Sequence`,
	// `Array` and the primitive arrays — mirroring graphql-js's `isIterableObject`. A narrower predicate would coerce
	// each of these to a one-element list holding the container itself, which then fails against the item type: the
	// "var args" rule is for a single *value*, not for a container the converter simply did not recognise.
	// See `DefaultFieldSelectionExecutor.listElementsOrNull` for the output-side set this mirrors.
	// https://spec.graphql.org/draft/#sec-List.Input-Coercion
	@Test
	fun testVariablePathAcceptsEveryIterableShape() = runTest {
		assertEquals(
			actual = mapOf(
				"IntArray" to variableCell(intListRef, "[Int]", intArrayOf(1, 2, 3)),
				"Array" to variableCell(intListRef, "[Int]", arrayOf(1, 2, 3)),
				"Sequence" to variableCell(intListRef, "[Int]", sequenceOf(1, 2, 3)),
				"Iterable" to variableCell(intListRef, "[Int]", Iterable { listOf(1, 2, 3).iterator() }),
			),
			expected = mapOf(
				"IntArray" to "[Int:1, Int:2, Int:3]",
				"Array" to "[Int:1, Int:2, Int:3]",
				"Sequence" to "[Int:1, Int:2, Int:3]",
				"Iterable" to "[Int:1, Int:2, Int:3]",
			),
		)
	}
}
