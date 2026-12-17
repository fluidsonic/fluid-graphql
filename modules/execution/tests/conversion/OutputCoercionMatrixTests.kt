/*
 * Characterisation tests for the OUTPUT coercion table.
 *
 * Mirrors `GScalarType.coerceOutputValue` on the five built-in scalars
 * (modules/language/sources/model/nodes/BuiltinScalarTypes.kt), reached through
 * `OutputConverter.coerceLeafValue`. Every cell records what the library does TODAY, captured by
 * running it — not what the GraphQL specification requires.
 *
 * A changed cell is a BEHAVIOURAL CHANGE. Investigate it and decide deliberately whether the new
 * behaviour is wanted; never re-paste an actual value to make the test green again.
 *
 * Six cells are the exception to "not what the specification requires" and MUST NOT change:
 * `"Int <- Boolean true"` and `"Int <- String '1'"` are §3.5.1's own worked examples of permitted internal-type
 * coercion, and `"Int <- Double 1.5"`, `"Int <- Float 1.5f"`, `"Int <- Long Long.MAX_VALUE"` and
 * `"Int <- ULong ULong.MAX_VALUE"` are its mandate that a lossy coercion must raise a field error.
 * https://spec.graphql.org/draft/#sec-Scalars.Result-Coercion-and-Serialization
 * https://spec.graphql.org/draft/#sec-String.Result-Coercion
 *
 * Notable characterised behaviour:
 *   - Output coercion is deliberately lenient, mirroring graphql-js: `Int` and `Float` accept a
 *     `Boolean` and a numeric `String`, `Boolean` accepts any finite number, and `String` renders any
 *     finite number and any `Boolean`. The variable-input table rejects all of those, so the two tables
 *     differ in exactly those cells.
 *   - `Int <- String …` parses with JS `Number(string)` semantics, so `"1"` is accepted and `"abc"` is not.
 *   - Non-finite `Double`s are rejected by every built-in scalar.
 *   - Enum output has a coercion of its own: `coerceLeafValue` accepts only a `String` naming one of the
 *     declared values and rejects everything else, so `Color <- String 'RED'` is the one `Color` row that
 *     passes. A `Custom` scalar with no coercion attached really is a pass-through, so the two differ.
 *   - The scalar contributes only the bare parenthetical; the surrounding wording and the JVM qualified
 *     class name come from `OutputConverter.Context.invalid`.
 */
package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GTypeRef
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

private const val ENUM_TYPE = "Color"
private const val CUSTOM_TYPE = "Custom"

/** Every Kotlin value fed to the output table, labelled for the matrix key. */
private val kotlinValues: List<Pair<String, Any>> = listOf(
	"Boolean true" to true,
	"Boolean false" to false,
	"Byte 1" to 1.toByte(),
	"Short 1" to 1.toShort(),
	"Int 1" to 1,
	"Int -1" to -1,
	"Long 1L" to 1L,
	"Long Long.MAX_VALUE" to Long.MAX_VALUE,
	"Float 1.5f" to 1.5f,
	"Double 1.5" to 1.5,
	"Double 1.0" to 1.0,
	"Double NaN" to Double.NaN,
	"Double POSITIVE_INFINITY" to Double.POSITIVE_INFINITY,
	"Double NEGATIVE_INFINITY" to Double.NEGATIVE_INFINITY,
	"UByte 1u" to 1.toUByte(),
	"UShort 1u" to 1.toUShort(),
	"UInt 1u" to 1u,
	"ULong 1uL" to 1uL,
	"ULong ULong.MAX_VALUE" to ULong.MAX_VALUE,
	"String '1'" to "1",
	"String 'abc'" to "abc",
	"String ''" to "",
	"List listOf(1)" to listOf(1),
	"Map mapOf('a' to 1)" to mapOf("a" to 1),
	"String 'RED'" to "RED",
)

/** Renders a coerced output value as `<simple class name>:<toString>`, or `null`. */
private fun render(value: Any?): String = when (value) {
	null -> "null"
	is List<*> -> "List:$value"
	is Map<*, *> -> "Map:$value"
	else -> "${value::class.simpleName}:$value"
}

/**
 * The full wording of `OutputConverter.Context.invalid`.
 *
 * [details] is the bare message the scalar itself threw; [resolvedValue] is the qualified class name and
 * `toString()` of the value the resolver returned, which only the converter knows.
 */
private fun outputError(typeName: String, details: String, resolvedValue: String): String =
	"ERROR: Output coercion encountered an invalid resolved value for field 'value' of type '$typeName' " +
		"in type 'Query' ($details):\n$resolvedValue"

private fun outputSchema(typeName: String, resolvedValue: Any): GSchema = GraphQL.schema {
	Enum(GTypeRef(ENUM_TYPE)) {
		value("RED")
		value("GREEN")
		value("BLUE")
	}
	Scalar(GTypeRef(CUSTOM_TYPE))

	Query {
		field("value" of GTypeRef(typeName)) {
			resolve { resolvedValue }
		}
	}
}

@Suppress("UNCHECKED_CAST")
private suspend fun outputCell(typeName: String, resolvedValue: Any): String {
	val executor = GExecutor.default(schema = outputSchema(typeName = typeName, resolvedValue = resolvedValue))
	val result = executor.serializeResult(executor.execute("{ value }"))
	val message = (result["errors"] as List<Map<String, Any?>>?)?.firstOrNull()?.get("message") as String?

	return when {
		// Output coercion runs during field execution, so its failures are execution errors and the "data"
		// key stays present. A missing "data" key would mean a request error instead.
		!result.containsKey("data") -> "REQUEST-ERROR: $message"
		message !== null -> "ERROR: $message"
		else -> render((result["data"] as Map<String, Any?>?)?.get("value"))
	}
}

private suspend fun outputMatrix(typeNames: List<String>): Map<String, String> = buildMap {
	for (typeName in typeNames) {
		for ((label, value) in kotlinValues) {
			put("$typeName <- $label", outputCell(typeName = typeName, resolvedValue = value))
		}
	}
}

/** Every finite number is truthy unless it is zero; only the non-finite ones are rejected. */
// https://spec.graphql.org/draft/#sec-Boolean.Result-Coercion
private val expectedBooleanCells = mapOf(
	"Boolean <- Boolean true" to "Boolean:true",
	"Boolean <- Boolean false" to "Boolean:false",
	"Boolean <- Byte 1" to "Boolean:true",
	"Boolean <- Short 1" to "Boolean:true",
	"Boolean <- Int 1" to "Boolean:true",
	"Boolean <- Int -1" to "Boolean:true",
	"Boolean <- Long 1L" to "Boolean:true",
	"Boolean <- Long Long.MAX_VALUE" to "Boolean:true",
	"Boolean <- Float 1.5f" to "Boolean:true",
	"Boolean <- Double 1.5" to "Boolean:true",
	"Boolean <- Double 1.0" to "Boolean:true",
	"Boolean <- Double NaN" to outputError("Boolean", "Boolean cannot represent a non boolean value: NaN", "kotlin.Double: NaN"),
	"Boolean <- Double POSITIVE_INFINITY" to
		outputError("Boolean", "Boolean cannot represent a non boolean value: Infinity", "kotlin.Double: Infinity"),
	"Boolean <- Double NEGATIVE_INFINITY" to
		outputError("Boolean", "Boolean cannot represent a non boolean value: -Infinity", "kotlin.Double: -Infinity"),
	"Boolean <- UByte 1u" to "Boolean:true",
	"Boolean <- UShort 1u" to "Boolean:true",
	"Boolean <- UInt 1u" to "Boolean:true",
	"Boolean <- ULong 1uL" to "Boolean:true",
	"Boolean <- ULong ULong.MAX_VALUE" to "Boolean:true",
	"Boolean <- String '1'" to outputError("Boolean", "Boolean cannot represent a non boolean value: \"1\"", "kotlin.String: 1"),
	"Boolean <- String 'abc'" to outputError("Boolean", "Boolean cannot represent a non boolean value: \"abc\"", "kotlin.String: abc"),
	"Boolean <- String ''" to outputError("Boolean", "Boolean cannot represent a non boolean value: \"\"", "kotlin.String: "),
	"Boolean <- List listOf(1)" to
		outputError("Boolean", "Boolean cannot represent a non boolean value: [1]", "java.util.Collections.SingletonList: [1]"),
	"Boolean <- Map mapOf('a' to 1)" to
		outputError("Boolean", "Boolean cannot represent a non boolean value: {a=1}", "java.util.Collections.SingletonMap: {a=1}"),
	"Boolean <- String 'RED'" to outputError("Boolean", "Boolean cannot represent a non boolean value: \"RED\"", "kotlin.String: RED"),
)

// https://spec.graphql.org/draft/#sec-Float.Result-Coercion
private val expectedFloatCells = mapOf(
	"Float <- Boolean true" to "Double:1.0",
	"Float <- Boolean false" to "Double:0.0",
	"Float <- Byte 1" to "Double:1.0",
	"Float <- Short 1" to "Double:1.0",
	"Float <- Int 1" to "Double:1.0",
	"Float <- Int -1" to "Double:-1.0",
	"Float <- Long 1L" to "Double:1.0",
	"Float <- Long Long.MAX_VALUE" to "Double:9.223372036854776E18",
	"Float <- Float 1.5f" to "Double:1.5",
	"Float <- Double 1.5" to "Double:1.5",
	"Float <- Double 1.0" to "Double:1.0",
	"Float <- Double NaN" to outputError("Float", "Float cannot represent non numeric value: NaN", "kotlin.Double: NaN"),
	"Float <- Double POSITIVE_INFINITY" to
		outputError("Float", "Float cannot represent non numeric value: Infinity", "kotlin.Double: Infinity"),
	"Float <- Double NEGATIVE_INFINITY" to
		outputError("Float", "Float cannot represent non numeric value: -Infinity", "kotlin.Double: -Infinity"),
	"Float <- UByte 1u" to "Double:1.0",
	"Float <- UShort 1u" to "Double:1.0",
	"Float <- UInt 1u" to "Double:1.0",
	"Float <- ULong 1uL" to "Double:1.0",
	"Float <- ULong ULong.MAX_VALUE" to "Double:1.8446744073709552E19",
	// A numeric String is parsed with JS `Number(string)` semantics.
	"Float <- String '1'" to "Double:1.0",
	"Float <- String 'abc'" to outputError("Float", "Float cannot represent non numeric value: \"abc\"", "kotlin.String: abc"),
	"Float <- String ''" to outputError("Float", "Float cannot represent non numeric value: \"\"", "kotlin.String: "),
	"Float <- List listOf(1)" to
		outputError("Float", "Float cannot represent non numeric value: [1]", "java.util.Collections.SingletonList: [1]"),
	"Float <- Map mapOf('a' to 1)" to
		outputError("Float", "Float cannot represent non numeric value: {a=1}", "java.util.Collections.SingletonMap: {a=1}"),
	"Float <- String 'RED'" to outputError("Float", "Float cannot represent non numeric value: \"RED\"", "kotlin.String: RED"),
)

// https://spec.graphql.org/draft/#sec-ID.Result-Coercion
private val expectedIdCells = mapOf(
	"ID <- Boolean true" to outputError("ID", "ID cannot represent value: true", "kotlin.Boolean: true"),
	"ID <- Boolean false" to outputError("ID", "ID cannot represent value: false", "kotlin.Boolean: false"),
	"ID <- Byte 1" to "String:1",
	"ID <- Short 1" to "String:1",
	"ID <- Int 1" to "String:1",
	"ID <- Int -1" to "String:-1",
	"ID <- Long 1L" to "String:1",
	"ID <- Long Long.MAX_VALUE" to "String:9223372036854775807",
	"ID <- Float 1.5f" to outputError("ID", "ID cannot represent value: 1.5", "kotlin.Float: 1.5"),
	"ID <- Double 1.5" to outputError("ID", "ID cannot represent value: 1.5", "kotlin.Double: 1.5"),
	// An integral Double is accepted and rendered without its fractional part.
	"ID <- Double 1.0" to "String:1",
	"ID <- Double NaN" to outputError("ID", "ID cannot represent value: NaN", "kotlin.Double: NaN"),
	"ID <- Double POSITIVE_INFINITY" to outputError("ID", "ID cannot represent value: Infinity", "kotlin.Double: Infinity"),
	"ID <- Double NEGATIVE_INFINITY" to outputError("ID", "ID cannot represent value: -Infinity", "kotlin.Double: -Infinity"),
	"ID <- UByte 1u" to "String:1",
	"ID <- UShort 1u" to "String:1",
	"ID <- UInt 1u" to "String:1",
	"ID <- ULong 1uL" to "String:1",
	"ID <- ULong ULong.MAX_VALUE" to "String:18446744073709551615",
	"ID <- String '1'" to "String:1",
	"ID <- String 'abc'" to "String:abc",
	"ID <- String ''" to "String:",
	"ID <- List listOf(1)" to outputError("ID", "ID cannot represent value: [1]", "java.util.Collections.SingletonList: [1]"),
	"ID <- Map mapOf('a' to 1)" to outputError("ID", "ID cannot represent value: {a=1}", "java.util.Collections.SingletonMap: {a=1}"),
	"ID <- String 'RED'" to "String:RED",
)

/** `Int` has two distinct messages: a value that is not a whole number, and one that will not fit. */
// https://spec.graphql.org/draft/#sec-Int.Result-Coercion
private val expectedIntCells = mapOf(
	"Int <- Boolean true" to "Int:1",
	"Int <- Boolean false" to "Int:0",
	"Int <- Byte 1" to "Int:1",
	"Int <- Short 1" to "Int:1",
	"Int <- Int 1" to "Int:1",
	"Int <- Int -1" to "Int:-1",
	"Int <- Long 1L" to "Int:1",
	"Int <- Long Long.MAX_VALUE" to
		outputError("Int", "Int cannot represent non 32-bit signed integer value: 9223372036854775807", "kotlin.Long: 9223372036854775807"),
	"Int <- Float 1.5f" to outputError("Int", "Int cannot represent non-integer value: 1.5", "kotlin.Float: 1.5"),
	"Int <- Double 1.5" to outputError("Int", "Int cannot represent non-integer value: 1.5", "kotlin.Double: 1.5"),
	"Int <- Double 1.0" to "Int:1",
	"Int <- Double NaN" to outputError("Int", "Int cannot represent non-integer value: NaN", "kotlin.Double: NaN"),
	"Int <- Double POSITIVE_INFINITY" to outputError("Int", "Int cannot represent non-integer value: Infinity", "kotlin.Double: Infinity"),
	"Int <- Double NEGATIVE_INFINITY" to outputError("Int", "Int cannot represent non-integer value: -Infinity", "kotlin.Double: -Infinity"),
	"Int <- UByte 1u" to "Int:1",
	"Int <- UShort 1u" to "Int:1",
	"Int <- UInt 1u" to "Int:1",
	"Int <- ULong 1uL" to "Int:1",
	"Int <- ULong ULong.MAX_VALUE" to
		outputError("Int", "Int cannot represent non 32-bit signed integer value: 18446744073709551615", "kotlin.ULong: 18446744073709551615"),
	// A numeric String is parsed with JS `Number(string)` semantics; the message quotes the original.
	"Int <- String '1'" to "Int:1",
	"Int <- String 'abc'" to outputError("Int", "Int cannot represent non-integer value: \"abc\"", "kotlin.String: abc"),
	"Int <- String ''" to outputError("Int", "Int cannot represent non-integer value: \"\"", "kotlin.String: "),
	"Int <- List listOf(1)" to outputError("Int", "Int cannot represent non-integer value: [1]", "java.util.Collections.SingletonList: [1]"),
	"Int <- Map mapOf('a' to 1)" to
		outputError("Int", "Int cannot represent non-integer value: {a=1}", "java.util.Collections.SingletonMap: {a=1}"),
	"Int <- String 'RED'" to outputError("Int", "Int cannot represent non-integer value: \"RED\"", "kotlin.String: RED"),
)

private val expectedStringCells = mapOf(
	"String <- Boolean true" to "String:true",
	"String <- Boolean false" to "String:false",
	"String <- Byte 1" to "String:1",
	"String <- Short 1" to "String:1",
	"String <- Int 1" to "String:1",
	"String <- Int -1" to "String:-1",
	"String <- Long 1L" to "String:1",
	"String <- Long Long.MAX_VALUE" to "String:9223372036854775807",
	// Kotlin's `toString()` keeps the fractional part that JS drops for a whole Double.
	"String <- Float 1.5f" to "String:1.5",
	"String <- Double 1.5" to "String:1.5",
	"String <- Double 1.0" to "String:1.0",
	"String <- Double NaN" to outputError("String", "String cannot represent value: NaN", "kotlin.Double: NaN"),
	"String <- Double POSITIVE_INFINITY" to outputError("String", "String cannot represent value: Infinity", "kotlin.Double: Infinity"),
	"String <- Double NEGATIVE_INFINITY" to outputError("String", "String cannot represent value: -Infinity", "kotlin.Double: -Infinity"),
	"String <- UByte 1u" to "String:1",
	"String <- UShort 1u" to "String:1",
	"String <- UInt 1u" to "String:1",
	"String <- ULong 1uL" to "String:1",
	"String <- ULong ULong.MAX_VALUE" to "String:18446744073709551615",
	"String <- String '1'" to "String:1",
	"String <- String 'abc'" to "String:abc",
	"String <- String ''" to "String:",
	"String <- List listOf(1)" to
		outputError("String", "String cannot represent value: [1]", "java.util.Collections.SingletonList: [1]"),
	"String <- Map mapOf('a' to 1)" to
		outputError("String", "String cannot represent value: {a=1}", "java.util.Collections.SingletonMap: {a=1}"),
	"String <- String 'RED'" to "String:RED",
)

/**
 * An enum's result coercion accepts only a `String` naming one of its declared values, so `"RED"` is the single
 * cell that passes and every other value is this field's execution error. Mirrors fluid's enum *input* coercion,
 * and matches graphql@17.0.2, which answers `Enum "Color" cannot represent value: <value>` for each of these
 * (fluid's wording is its own, the same wording a failing scalar result coercion already uses).
 *
 * Deliberately NOT identical to [expectedCustomScalarCells] any more: a custom scalar with no coercion attached
 * really does pass everything through, but an enum has a coercion of its own.
 * https://spec.graphql.org/draft/#sec-Value-Completion.Coercing-Results
 * https://spec.graphql.org/draft/#CoerceResult()
 */
private val expectedEnumCells = enumCells(
	"Boolean true" to "kotlin.Boolean: true",
	"Boolean false" to "kotlin.Boolean: false",
	"Byte 1" to "kotlin.Byte: 1",
	"Short 1" to "kotlin.Short: 1",
	"Int 1" to "kotlin.Int: 1",
	"Int -1" to "kotlin.Int: -1",
	"Long 1L" to "kotlin.Long: 1",
	"Long Long.MAX_VALUE" to "kotlin.Long: 9223372036854775807",
	"Float 1.5f" to "kotlin.Float: 1.5",
	"Double 1.5" to "kotlin.Double: 1.5",
	"Double 1.0" to "kotlin.Double: 1.0",
	"Double NaN" to "kotlin.Double: NaN",
	"Double POSITIVE_INFINITY" to "kotlin.Double: Infinity",
	"Double NEGATIVE_INFINITY" to "kotlin.Double: -Infinity",
	"UByte 1u" to "kotlin.UByte: 1",
	"UShort 1u" to "kotlin.UShort: 1",
	"UInt 1u" to "kotlin.UInt: 1",
	"ULong 1uL" to "kotlin.ULong: 1",
	"ULong ULong.MAX_VALUE" to "kotlin.ULong: 18446744073709551615",
	"String '1'" to "kotlin.String: 1",
	"String 'abc'" to "kotlin.String: abc",
	"String ''" to "kotlin.String: ",
	"List listOf(1)" to "java.util.Collections.SingletonList: [1]",
	"Map mapOf('a' to 1)" to "java.util.Collections.SingletonMap: {a=1}",
) + mapOf("Color <- String 'RED'" to "String:RED")

/** Builds the `Color <- …` rows that fail, all with the same details and differing only in the rendered value. */
private fun enumCells(vararg rejected: Pair<String, String>): Map<String, String> = rejected.associate { (label, resolvedValue) ->
	"Color <- $label" to outputError(ENUM_TYPE, "valid values: BLUE, GREEN, RED", resolvedValue)
}

/** A custom scalar's default output coercion is the identity, so it too passes everything through. */
private val expectedCustomScalarCells = mapOf(
	"Custom <- Boolean true" to "Boolean:true",
	"Custom <- Boolean false" to "Boolean:false",
	"Custom <- Byte 1" to "Byte:1",
	"Custom <- Short 1" to "Short:1",
	"Custom <- Int 1" to "Int:1",
	"Custom <- Int -1" to "Int:-1",
	"Custom <- Long 1L" to "Long:1",
	"Custom <- Long Long.MAX_VALUE" to "Long:9223372036854775807",
	"Custom <- Float 1.5f" to "Float:1.5",
	"Custom <- Double 1.5" to "Double:1.5",
	"Custom <- Double 1.0" to "Double:1.0",
	"Custom <- Double NaN" to "Double:NaN",
	"Custom <- Double POSITIVE_INFINITY" to "Double:Infinity",
	"Custom <- Double NEGATIVE_INFINITY" to "Double:-Infinity",
	"Custom <- UByte 1u" to "UByte:1",
	"Custom <- UShort 1u" to "UShort:1",
	"Custom <- UInt 1u" to "UInt:1",
	"Custom <- ULong 1uL" to "ULong:1",
	"Custom <- ULong ULong.MAX_VALUE" to "ULong:18446744073709551615",
	"Custom <- String '1'" to "String:1",
	"Custom <- String 'abc'" to "String:abc",
	"Custom <- String ''" to "String:",
	"Custom <- List listOf(1)" to "List:[1]",
	"Custom <- Map mapOf('a' to 1)" to "Map:{a=1}",
	"Custom <- String 'RED'" to "String:RED",
)

class OutputCoercionMatrixTests {

	@Test
	fun testOutputMatrix_booleanAndFloat() = runTest {
		assertEquals(
			actual = outputMatrix(listOf("Boolean", "Float")),
			expected = expectedBooleanCells + expectedFloatCells,
		)
	}

	@Test
	fun testOutputMatrix_idAndInt() = runTest {
		assertEquals(
			actual = outputMatrix(listOf("ID", "Int")),
			expected = expectedIdCells + expectedIntCells,
		)
	}

	@Test
	fun testOutputMatrix_stringEnumAndCustomScalar() = runTest {
		assertEquals(
			actual = outputMatrix(listOf("String", ENUM_TYPE, CUSTOM_TYPE)),
			expected = expectedStringCells + expectedEnumCells + expectedCustomScalarCells,
		)
	}
}
