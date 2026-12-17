package testing

import io.fluidsonic.graphql.GArgument
import io.fluidsonic.graphql.GBooleanValue
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GEnumValue
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GFloatValue
import io.fluidsonic.graphql.GIntValue
import io.fluidsonic.graphql.GListValue
import io.fluidsonic.graphql.GNullValue
import io.fluidsonic.graphql.GObjectValue
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GStringValue
import io.fluidsonic.graphql.GVariableRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// GraphQL Spec — Input Values
// https://spec.graphql.org/draft/#sec-Input-Values
// https://spec.graphql.org/draft/#Value
// https://spec.graphql.org/draft/#sec-Boolean-Value
// https://spec.graphql.org/draft/#sec-String-Value
// https://spec.graphql.org/draft/#StringValue
// https://spec.graphql.org/draft/#sec-Null-Value
// https://spec.graphql.org/draft/#sec-Enum-Value
// https://spec.graphql.org/draft/#sec-List-Value
// https://spec.graphql.org/draft/#sec-Input-Object-Values
class InputValueTests {

	// -- Int values --

	@Test
	fun testIntValueZero() {
		val arg = parseArgument("{ f(a: 0) }")
		val intVal = arg.value as GIntValue
		assertEquals("0", intVal.value)
	}

	@Test
	fun testIntValuePositive() {
		val arg = parseArgument("{ f(a: 42) }")
		val intVal = arg.value as GIntValue
		assertEquals("42", intVal.value)
	}

	@Test
	fun testIntValueNegative() {
		val arg = parseArgument("{ f(a: -1) }")
		val intVal = arg.value as GIntValue
		assertEquals("-1", intVal.value)
	}

	@Test
	fun testInvalidIntLeadingZeros() {
		val result = GDocument.parse("{ f(a: 00) }")
		assertTrue(result.errors.isNotEmpty(), "Expected parse error for leading zeros in integer")
	}

	// `IntegerPart : NonZeroDigit Digit*` — the more general rule of which `00` is only a special case: a leading `0`
	// must not be followed by any digit, not just a second `0`.
	// https://spec.graphql.org/draft/#IntegerPart
	@Test
	fun testInvalidIntLeadingZerosNonZeroTrailingDigit() {
		assertTrue(GDocument.parse("{ f(a: 01) }").errors.isNotEmpty())
	}

	// The leading-zero rule applies whether or not a `NegativeSign` precedes the `0`.
	// https://spec.graphql.org/draft/#NonZeroDigit
	@Test
	fun testInvalidIntLeadingZerosWithNegativeSign() {
		assertTrue(GDocument.parse("{ f(a: -013) }").errors.isNotEmpty())
	}

	// `NegativeSign :: -` is optional, but once written it must be followed by an `IntegerPart`'s digits — a bare or
	// doubled sign is a syntax error rather than an incomplete IntValue.
	// https://spec.graphql.org/draft/#NegativeSign
	@Test
	fun testBareNegativeSignIsASyntaxError() {
		assertTrue(GDocument.parse("{ f(a: -) }").errors.isNotEmpty())
	}

	// https://spec.graphql.org/draft/#NegativeSign
	@Test
	fun testDoubleNegativeSignIsASyntaxError() {
		assertTrue(GDocument.parse("{ f(a: --5) }").errors.isNotEmpty())
	}

	@Test
	fun testInvalidIntWithDecimalIsFloat() {
		// 1.0 is a Float literal, not an invalid Int
		val arg = parseArgument("{ f(a: 1.0) }")
		assertTrue(arg.value is GFloatValue, "Expected GFloatValue for '1.0'")
	}

	// -- Float values --

	@Test
	fun testFloatWithDecimal() {
		val arg = parseArgument("{ f(a: 1.0) }")
		val floatVal = arg.value as GFloatValue
		assertEquals(1.0, floatVal.value)
	}

	@Test
	fun testFloatWithExponent() {
		val arg = parseArgument("{ f(a: 1e10) }")
		val floatVal = arg.value as GFloatValue
		assertEquals(1e10, floatVal.value)
	}

	// `ExponentIndicator :: one of e E` — the uppercase spelling denotes the same production as the lowercase one.
	// https://spec.graphql.org/draft/#ExponentIndicator
	@Test
	fun testFloatWithUppercaseExponentIndicator() {
		val arg = parseArgument("{ f(a: 1E10) }")
		assertEquals(1e10, (arg.value as GFloatValue).value)
	}

	// `ExponentPart :: ExponentIndicator Sign? Digit+` — a signed exponent following a `FractionalPart` parses to the
	// correspondingly signed double value.
	// https://spec.graphql.org/draft/#ExponentPart
	@Test
	fun testFloatWithSignedFractionalExponent() {
		assertEquals(1.2e-5, (parseArgument("{ f(a: 1.2e-5) }").value as GFloatValue).value)
		assertEquals(1.2e+5, (parseArgument("{ f(a: 1.2e+5) }").value as GFloatValue).value)
	}

	// `Sign :: one of + -` — both alternatives parse to the correspondingly signed exponent.
	// https://spec.graphql.org/draft/#Sign
	@Test
	fun testFloatWithSignedExponent() {
		assertEquals(1e+10, (parseArgument("{ f(a: 1e+10) }").value as GFloatValue).value)
		assertEquals(1e-10, (parseArgument("{ f(a: 1e-10) }").value as GFloatValue).value)
	}

	@Test
	fun testFloatNegative() {
		val arg = parseArgument("{ f(a: -1.5) }")
		val floatVal = arg.value as GFloatValue
		assertEquals(-1.5, floatVal.value)
	}

	@Test
	fun testInvalidFloatLeadingDot() {
		val result = GDocument.parse("{ f(a: .5) }")
		assertTrue(result.errors.isNotEmpty(), "Expected parse error for float starting with dot")
	}

	// A `FloatValue` must not have any leading 0, matching `IntegerPart`'s rule.
	// https://spec.graphql.org/draft/#sec-Float-Value
	@Test
	fun testInvalidFloatLeadingZero() {
		assertTrue(GDocument.parse("{ f(a: 01.5) }").errors.isNotEmpty())
		assertTrue(GDocument.parse("{ f(a: 01e5) }").errors.isNotEmpty())
	}

	// The `[lookahead != {Digit, ., NameStart}]` restriction applies after a `FloatValue` exactly as after an
	// `IntValue`, so a name-like suffix — including the specification's own `0x1.2p3` worked counter-example — is a
	// syntax error rather than a `FloatValue` token followed by a stray `Name`.
	// https://spec.graphql.org/draft/#FloatValue
	@Test
	fun testFloatValueMustNotBeFollowedByNameStart() {
		assertTrue(GDocument.parse("{ f(a: 1.5abc) }").errors.isNotEmpty())
		assertTrue(GDocument.parse("{ f(a: 1e10abc) }").errors.isNotEmpty())
		assertTrue(GDocument.parse("{ f(a: 0x1.2p3) }").errors.isNotEmpty())
	}

	// -- String values --

	@Test
	fun testStringValue() {
		val arg = parseArgument("""{ f(a: "hello") }""")
		val strVal = arg.value as GStringValue
		assertEquals("hello", strVal.value)
		assertFalse(strVal.isBlock)
	}

	// Characters that are `Ignored` elsewhere in the document — here, internal spaces — are significant within a run
	// of `StringCharacter` and must be preserved verbatim rather than collapsed.
	// https://spec.graphql.org/draft/#StringValue
	@Test
	fun testStringValuePreservesInternalWhitespace() {
		val arg = parseArgument("""{ f(a: "a   b") }""")
		assertEquals("a   b", (arg.value as GStringValue).value)
	}

	@Test
	fun testStringEscapeNewline() {
		val arg = parseArgument("{ f(a: \"a\\nb\") }")
		val strVal = arg.value as GStringValue
		assertEquals("a\nb", strVal.value)
	}

	@Test
	fun testStringEscapeTab() {
		val arg = parseArgument("{ f(a: \"a\\tb\") }")
		val strVal = arg.value as GStringValue
		assertEquals("a\tb", strVal.value)
	}

	@Test
	fun testStringEscapeUnicode() {
		val arg = parseArgument("{ f(a: \"a\\u0041b\") }")
		val strVal = arg.value as GStringValue
		assertEquals("aAb", strVal.value)
	}

	@Test
	fun testBlockString() {
		val arg = parseArgument("{ f(a: \"\"\"hello\"\"\") }")
		val strVal = arg.value as GStringValue
		assertEquals("hello", strVal.value)
		assertTrue(strVal.isBlock)
	}

	// -- Boolean values --

	@Test
	fun testBooleanTrue() {
		val arg = parseArgument("{ f(a: true) }")
		val boolVal = arg.value as GBooleanValue
		assertTrue(boolVal.value)
	}

	@Test
	fun testBooleanFalse() {
		val arg = parseArgument("{ f(a: false) }")
		val boolVal = arg.value as GBooleanValue
		assertFalse(boolVal.value)
	}

	// `BooleanValue :: one of true false` — exactly those two lowercase keywords. Any other casing falls through to
	// `EnumValue`, which is what makes the production's case sensitivity observable.
	// https://spec.graphql.org/draft/#sec-Boolean-Value
	// https://spec.graphql.org/draft/#BooleanValue
	@Test
	fun testBooleanKeywordsAreCaseSensitive() {
		assertEquals(actual = (parseArgument("{ f(a: True) }").value as GEnumValue).name, expected = "True")
		assertEquals(actual = (parseArgument("{ f(a: TRUE) }").value as GEnumValue).name, expected = "TRUE")
	}

	// -- Null value --

	@Test
	fun testNullValue() {
		val arg = parseArgument("{ f(a: null) }")
		assertTrue(arg.value is GNullValue)
	}

	// `NullValue :: null` — the lowercase keyword only; other casings are enum values.
	// https://spec.graphql.org/draft/#sec-Null-Value
	@Test
	fun testNullKeywordIsCaseSensitive() {
		assertEquals(actual = (parseArgument("{ f(a: NULL) }").value as GEnumValue).name, expected = "NULL")
		assertEquals(actual = (parseArgument("{ f(a: Null) }").value as GEnumValue).name, expected = "Null")
	}

	// -- Enum value --

	@Test
	fun testEnumValue() {
		val arg = parseArgument("{ f(a: ACTIVE) }")
		val enumVal = arg.value as GEnumValue
		assertEquals("ACTIVE", enumVal.name)
	}

	// `EnumValue :: Name but not true or false or null`. In value position the three exclusions produce their own
	// value nodes; in definition position they are refused outright.
	// https://spec.graphql.org/draft/#sec-Enum-Value
	@Test
	fun testEnumValueExcludesTrueFalseAndNull() {
		assertTrue(parseArgument("{ f(a: true) }").value is GBooleanValue, "`true` is a BooleanValue, not an EnumValue.")
		assertTrue(parseArgument("{ f(a: false) }").value is GBooleanValue, "`false` is a BooleanValue, not an EnumValue.")
		assertTrue(parseArgument("{ f(a: null) }").value is GNullValue, "`null` is a NullValue, not an EnumValue.")

		for (name in listOf("true", "false", "null")) {
			assertEquals(
				actual = GDocument.parse("enum E { $name }").errors.single().message,
				expected = "Syntax Error: Name \"$name\" is reserved and cannot be used for an enum value.",
			)
		}

		assertTrue(GDocument.parse("enum E { TRUE }").errors.isEmpty(), "`TRUE` is a valid enum value name.")
	}

	// -- List values --
	//
	// `ListValue : [ ] | [ Value+ ]`. A comma between elements is `Ignored`, so repeated and trailing commas neither
	// add nor remove elements. A list in a `ValueConst` position refuses a variable element.
	// https://spec.graphql.org/draft/#sec-List-Value

	@Test
	fun testEmptyList() {
		val arg = parseArgument("{ f(a: []) }")
		val listVal = arg.value as GListValue
		assertEquals(0, listVal.elements.size)
	}

	@Test
	fun testIntList() {
		val arg = parseArgument("{ f(a: [1, 2, 3]) }")
		val listVal = arg.value as GListValue
		assertEquals(3, listVal.elements.size)
		assertTrue(listVal.elements[0] is GIntValue)
		assertTrue(listVal.elements[1] is GIntValue)
		assertTrue(listVal.elements[2] is GIntValue)
		assertEquals("1", (listVal.elements[0] as GIntValue).value)
		assertEquals("2", (listVal.elements[1] as GIntValue).value)
		assertEquals("3", (listVal.elements[2] as GIntValue).value)
	}

	@Test
	fun testNestedList() {
		val arg = parseArgument("{ f(a: [[1]]) }")
		val outerList = arg.value as GListValue
		assertEquals(1, outerList.elements.size)
		val innerList = outerList.elements.single() as GListValue
		assertEquals(1, innerList.elements.size)
		assertEquals("1", (innerList.elements.single() as GIntValue).value)
	}

	@Test
	fun testListAllowsTrailingComma() {
		val listVal = parseArgument("{ f(a: [1, 2, 3,]) }").value as GListValue

		assertEquals(actual = listVal.elements.size, expected = 3)
		assertEquals(actual = listVal.elements.map { (it as GIntValue).value }, expected = listOf("1", "2", "3"))
	}

	@Test
	fun testRepeatedCommasAreNotMissingValues() {
		val listVal = parseArgument("{ f(a: [1,,,2,]) }").value as GListValue

		assertEquals(actual = listVal.elements.size, expected = 2)
		assertEquals(actual = listVal.elements.map { (it as GIntValue).value }, expected = listOf("1", "2"))

		assertTrue((parseArgument("{ f(a: [,]) }").value as GListValue).elements.isEmpty(), "`[,]` is the empty list.")
	}

	@Test
	fun testListElementMayBeAVariable() {
		val listVal = parseArgument("query Q(\$x: Int) { f(a: [1, \$x]) }").value as GListValue
		val second = listVal.elements[1]

		assertTrue(second is GVariableRef, "The second element must be a variable reference.")
		assertEquals(actual = second.name, expected = "x")
	}

	@Test
	fun testConstListRejectsVariableElement() {
		assertTrue(
			GDocument.parse("query Q(\$y: [Int] = [\$x]) { f }").errors.isNotEmpty(),
			"A variable is not permitted in a ValueConst list.",
		)
	}

	// -- Input Object values --
	//
	// `ObjectValue : { } | { ObjectField+ }` with `ObjectField : Name : Value`. Commas between fields are `Ignored`,
	// and a `ValueConst` object refuses a variable field value.
	// https://spec.graphql.org/draft/#sec-Input-Object-Values

	@Test
	fun testEmptyObject() {
		val arg = parseArgument("{ f(a: {}) }")
		val objVal = arg.value as GObjectValue
		assertEquals(0, objVal.arguments.size)
	}

	@Test
	fun testObjectWithField() {
		val arg = parseArgument("{ f(a: {key: 1}) }")
		val objVal = arg.value as GObjectValue
		assertEquals(1, objVal.arguments.size)
		val field = objVal.arguments.single()
		assertEquals("key", field.name)
		assertEquals("1", (field.value as GIntValue).value)
	}

	@Test
	fun testObjectAllowsTrailingAndRepeatedCommas() {
		val objVal = parseArgument("{ f(a: {x: 1,,, y: 2,}) }").value as GObjectValue

		assertEquals(actual = objVal.arguments.map { it.name }, expected = listOf("x", "y"))
		assertEquals(actual = objVal.arguments.map { (it.value as GIntValue).value }, expected = listOf("1", "2"))
	}

	@Test
	fun testObjectFieldValueMayBeAVariable() {
		val objVal = parseArgument("query Q(\$v: Int) { f(a: {x: \$v}) }").value as GObjectValue
		val field = objVal.argument("x")

		assertNotNull(field)
		val value = field.value
		assertTrue(value is GVariableRef, "The field's value must be a variable reference.")
		assertEquals(actual = value.name, expected = "v")
	}

	@Test
	fun testConstObjectRejectsVariableFieldValue() {
		assertTrue(
			GDocument.parse("query Q(\$y: I = {a: \$x}) { f }").errors.isNotEmpty(),
			"A variable is not permitted as a ValueConst object field value.",
		)
	}

	private fun parseArgument(source: String): GArgument {
		val doc = GDocument.parse(source).valueWithoutErrorsOrThrow()
		return doc.definitions.single()
			.let { it as GOperationDefinition }
			.selectionSet.selections.single()
			.let { it as GFieldSelection }
			.arguments.single()
	}
}
