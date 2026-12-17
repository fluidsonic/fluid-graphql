// The five built-in scalar types Appendix D declares — `String`, `Int`, `Float`, `Boolean` and `ID` — with the
// coercion each of them specifies.
// https://spec.graphql.org/draft/#sec-Appendix-Type-System-Definitions
package io.fluidsonic.graphql

import kotlin.math.floor

/** Renders a value for a coercion failure message: strings are quoted, everything else uses `toString()`. */
private fun describeValue(value: Any?): String = when (value) {
	is String -> "\"$value\""
	else -> value.toString()
}

/**
 * The built-in GraphQL `Boolean` scalar type.
 *
 * Instantiate one per schema rather than sharing a single instance; see [GScalarType] for why.
 *
 * @param extensions Metadata attached to this instance only, e.g. a coercer replacing the coercion below.
 */
// https://spec.graphql.org/draft/#sec-Boolean
// https://spec.graphql.org/draft/#sec-Boolean.Input-Coercion
// https://spec.graphql.org/draft/#sec-Boolean.Result-Coercion
public class GBooleanType(extensions: GNodeExtensionSet<GBooleanType> = GNodeExtensionSet.empty()) :
	GScalarType(
		name = "Boolean",
		description = "The `Boolean` scalar type represents `true` or `false`.",
		extensions = extensions,
	) {

	override fun coerceOutputValue(value: Any): Any = when (value) {
		is Boolean -> value
		is Byte -> value != 0.toByte()
		is Short -> value != 0.toShort()
		is Int -> value != 0
		is Long -> value != 0L
		is UByte -> value != 0.toUByte()
		is UShort -> value != 0.toUShort()
		is UInt -> value != 0u
		is ULong -> value != 0uL
		is Float -> fromNumber(value.toDouble(), described = value)
		is Double -> fromNumber(value, described = value)
		else -> fail(value)
	}

	override fun coerceInputValue(value: Any): Any? = value as? Boolean ?: fail(value)

	override val coerceInputLiteral: (value: GValue) -> Any? = { literal ->
		(literal as? GBooleanValue)?.value ?: fail(literal)
	}

	private fun fail(value: Any?): Nothing = GError(message = "Boolean cannot represent a non boolean value: ${describeValue(value)}").throwException()

	private fun fromNumber(value: Double, described: Any?): Boolean {
		if (!value.isFinite()) {
			fail(described)
		}

		return value != 0.0
	}
}

/**
 * The built-in GraphQL `Float` scalar type.
 *
 * Instantiate one per schema rather than sharing a single instance; see [GScalarType] for why.
 *
 * @param extensions Metadata attached to this instance only, e.g. a coercer replacing the coercion below.
 */
// https://spec.graphql.org/draft/#sec-Float
// https://spec.graphql.org/draft/#sec-Float.Input-Coercion
// https://spec.graphql.org/draft/#sec-Float.Result-Coercion
public class GFloatType(extensions: GNodeExtensionSet<GFloatType> = GNodeExtensionSet.empty()) :
	GScalarType(
		name = "Float",
		description = "The `Float` scalar type represents signed double-precision fractional values as specified by " +
			"[IEEE 754](https://en.wikipedia.org/wiki/IEEE_floating_point).",
		extensions = extensions,
	) {

	override fun coerceOutputValue(value: Any): Any = when (value) {
		is Boolean -> if (value) 1.0 else 0.0
		is String -> fromNumber(jsNumber(value) ?: fail(value), described = value)
		else -> fromValue(value)
	}

	override fun coerceInputValue(value: Any): Any? = fromValue(value)

	// A `GFloatValue` is finite by construction, so the non-finite literal graphql-js accepts here cannot
	// even be represented — fluid rejects non-finite values on all three paths.
	//
	// `GIntValue.value` is a digit string with no magnitude limit, so `toDouble()` here is the one path that can
	// legitimately produce a non-finite result — a literal far beyond `Double`'s range rounds to infinity, the
	// same way graphql-js's `Number()` would. Left unrejected deliberately: unlike `GFloatValue`, whose non-finite
	// literal never gets this far because a `FloatValue` cannot express one, an `IntValue` can, and letting an
	// astronomically large integer literal coerce to `Infinity` mirrors upstream rather than diverging from it.
	override val coerceInputLiteral: (value: GValue) -> Any? = { literal ->
		when (literal) {
			is GFloatValue -> literal.value
			is GIntValue -> literal.value.toDouble()
			else -> fail(literal)
		}
	}

	private fun fail(value: Any?): Nothing = GError(message = "Float cannot represent non numeric value: ${describeValue(value)}").throwException()

	private fun fromValue(value: Any): Double = when (value) {
		is Byte -> value.toDouble()
		is Short -> value.toDouble()
		is Int -> value.toDouble()
		is Long -> value.toDouble()
		is UByte -> value.toDouble()
		is UShort -> value.toDouble()
		is UInt -> value.toDouble()
		is ULong -> value.toDouble()
		is Float -> fromNumber(value.toDouble(), described = value)
		is Double -> fromNumber(value, described = value)
		else -> fail(value)
	}

	private fun fromNumber(value: Double, described: Any?): Double {
		if (!value.isFinite()) {
			fail(described)
		}

		return value
	}
}

private val integerLikeString = Regex("""^-?(?:0|[1-9][0-9]*)$""")

/**
 * The built-in GraphQL `ID` scalar type.
 *
 * Instantiate one per schema rather than sharing a single instance; see [GScalarType] for why.
 *
 * @param extensions Metadata attached to this instance only, e.g. a coercer replacing the coercion below.
 */
// https://spec.graphql.org/draft/#sec-ID
// https://spec.graphql.org/draft/#sec-ID.Input-Coercion
// https://spec.graphql.org/draft/#sec-ID.Result-Coercion
public class GIdType(extensions: GNodeExtensionSet<GIdType> = GNodeExtensionSet.empty()) :
	GScalarType(
		name = "ID",
		description = "The `ID` scalar type represents a unique identifier, often used to refetch an object or as key for a cache. " +
			"The ID type appears in a JSON response as a String; however, it is not intended to be human-readable. " +
			"When expected as an input type, any string (such as `\"4\"`) or integer (such as `4`) input value will be accepted as an ID.",
		extensions = extensions,
	) {

	override fun coerceOutputValue(value: Any): Any = fromValue(value)

	// The two directions deliberately part company over a `Float`/`Double`. §3.5.5 Input Coercion names `4.0` as a
	// value an `ID` "must raise a request error" for, so no fractional type is accepted here — not even an integral one.
	// Result Coercion only says a numeric value "should" coerce, so [coerceOutputValue] stays lenient and keeps
	// answering `"1"` for `1.0`; that asymmetry is the whole reason the two do not share a helper.
	// https://spec.graphql.org/draft/#sec-ID.Input-Coercion
	override fun coerceInputValue(value: Any): Any? = when (value) {
		is Float, is Double -> fail(value)
		else -> fromValue(value)
	}

	// The literal path uses a second message, distinct from the one the value paths use.
	override val coerceInputLiteral: (value: GValue) -> Any? = { literal ->
		when (literal) {
			is GStringValue -> literal.value
			is GIntValue -> literal.value
			else -> GError(
				message = "ID cannot represent a non-string and non-integer value: ${describeValue(literal)}",
			).throwException()
		}
	}

	override fun valueToLiteral(value: Any?): GValue? = when (value) {
		is String -> literalOf(value)
		is Byte -> GIntValue(value.toInt())
		is Short -> GIntValue(value.toInt())
		is Int -> GIntValue(value)
		is UByte -> GIntValue(value.toInt())
		is UShort -> GIntValue(value.toInt())
		is Long -> literalOf(value.toString())
		is UInt -> literalOf(value.toString())
		is ULong -> literalOf(value.toString())
		is Float -> literalOf(fromNumber(value.toDouble(), described = value))
		is Double -> literalOf(fromNumber(value, described = value))
		else -> null
	}

	private fun fail(value: Any?): Nothing = GError(message = "ID cannot represent value: ${describeValue(value)}").throwException()

	private fun fromValue(value: Any): String = when (value) {
		is String -> value
		is Byte -> value.toString()
		is Short -> value.toString()
		is Int -> value.toString()
		is Long -> value.toString()
		is UByte -> value.toString()
		is UShort -> value.toString()
		is UInt -> value.toString()
		is ULong -> value.toString()
		is Float -> fromNumber(value.toDouble(), described = value)
		is Double -> fromNumber(value, described = value)
		else -> fail(value)
	}

	// The range check is not redundant with the integrality check: `toLong()` saturates at `Long.MIN_VALUE`
	// and `Long.MAX_VALUE`, so without it an integral `1e30` would silently become a *different* identifier.
	// graphql-js renders such a value as "1e+30"; Kotlin's `toString` would spell it "1.0E30", and an ID that
	// two systems spell differently is worse than one that is refused. Deliberate divergence.
	private fun fromNumber(value: Double, described: Any?): String {
		if (!value.isFinite() || value != floor(value)) {
			fail(described)
		}
		if (value < Long.MIN_VALUE.toDouble() || value > Long.MAX_VALUE.toDouble()) {
			fail(described)
		}

		return value.toLong().toString()
	}

	// An integer-looking string becomes an `IntValue`, matching graphql-js — a genuine round-trip hazard
	// for identifiers such as "1". The `Long` bound here is this function's own choice, not `GIntValue`'s —
	// which stores a digit string with no magnitude limit — so an ID beyond `Long`'s range deliberately stays
	// a `StringValue` rather than growing this round-trip hazard to arbitrary precision.
	private fun literalOf(value: String): GValue = when {
		integerLikeString.matches(value) -> value.toLongOrNull()?.let(::GIntValue) ?: GStringValue(value)
		else -> GStringValue(value)
	}
}

/**
 * The built-in GraphQL `Int` scalar type.
 *
 * Instantiate one per schema rather than sharing a single instance; see [GScalarType] for why.
 *
 * @param extensions Metadata attached to this instance only, e.g. a coercer replacing the coercion below.
 */
// https://spec.graphql.org/draft/#sec-Int
// https://spec.graphql.org/draft/#sec-Int.Input-Coercion
// https://spec.graphql.org/draft/#sec-Int.Result-Coercion
public class GIntType(extensions: GNodeExtensionSet<GIntType> = GNodeExtensionSet.empty()) :
	GScalarType(
		name = "Int",
		description = "The `Int` scalar type represents non-fractional signed whole numeric values. " +
			"Int can represent values between -(2^31) and 2^31 - 1.",
		extensions = extensions,
	) {

	override fun coerceOutputValue(value: Any): Any = when (value) {
		is Boolean -> if (value) 1 else 0
		is String -> fromNumber(jsNumber(value) ?: failNonInteger(value), described = value)
		else -> fromValue(value)
	}

	override fun coerceInputValue(value: Any): Any? = fromValue(value)

	// `GIntValue` carries a digit string with no magnitude limit, so the 32-bit range check is made here rather than
	// by the parser — which is where §3.5.1 puts it, and what lets an out-of-range integer literal still reach
	// `Float`. A literal that does not even fit a `Long` is checked directly against the digit string: it is
	// necessarily outside the much narrower 32-bit range too, so there is no need to parse it as anything wider.
	override val coerceInputLiteral: (value: GValue) -> Any? = { literal ->
		when (literal) {
			is GIntValue -> literal.value.toLongOrNull()?.let(::fromValue) ?: failOutOfRange(literal.value)
			else -> failNonInteger(literal)
		}
	}

	private fun failNonInteger(value: Any?): Nothing = GError(message = "Int cannot represent non-integer value: ${describeValue(value)}").throwException()

	private fun failOutOfRange(value: Any?): Nothing =
		GError(message = "Int cannot represent non 32-bit signed integer value: ${describeValue(value)}").throwException()

	// A dedicated overload for the raw digit string of a literal beyond `Long`'s range: it is GraphQL `IntValue`
	// syntax, not a GraphQL string value, so it must print bare — routing it through `describeValue(Any?)` above
	// would misleadingly wrap it in quotes as though a `StringValue` had been passed instead.
	private fun failOutOfRange(value: String): Nothing = GError(message = "Int cannot represent non 32-bit signed integer value: $value").throwException()

	private fun fromValue(value: Any): Int = when (value) {
		is Byte -> value.toInt()
		is Short -> value.toInt()
		is Int -> value
		is Long -> if (value in Int.MIN_VALUE.toLong()..Int.MAX_VALUE.toLong()) value.toInt() else failOutOfRange(value)
		is UByte -> value.toInt()
		is UShort -> value.toInt()
		is UInt -> if (value <= Int.MAX_VALUE.toUInt()) value.toInt() else failOutOfRange(value)
		is ULong -> if (value <= Int.MAX_VALUE.toULong()) value.toInt() else failOutOfRange(value)
		is Float -> fromNumber(value.toDouble(), described = value)
		is Double -> fromNumber(value, described = value)
		else -> failNonInteger(value)
	}

	private fun fromNumber(value: Double, described: Any?): Int {
		if (!value.isFinite() || value != floor(value)) {
			failNonInteger(described)
		}
		if (value < Int.MIN_VALUE.toDouble() || value > Int.MAX_VALUE.toDouble()) {
			failOutOfRange(described)
		}

		return value.toInt()
	}
}

/**
 * The built-in GraphQL `String` scalar type.
 *
 * Instantiate one per schema rather than sharing a single instance; see [GScalarType] for why.
 *
 * @param extensions Metadata attached to this instance only, e.g. a coercer replacing the coercion below.
 */
// https://spec.graphql.org/draft/#sec-String
// https://spec.graphql.org/draft/#sec-String.Input-Coercion
// https://spec.graphql.org/draft/#sec-String.Result-Coercion
public class GStringType(extensions: GNodeExtensionSet<GStringType> = GNodeExtensionSet.empty()) :
	GScalarType(
		name = "String",
		description = "The `String` scalar type represents textual data, represented as UTF-8 character sequences. " +
			"The String type is most often used by GraphQL to represent free-form human-readable text.",
		extensions = extensions,
	) {

	override fun coerceOutputValue(value: Any): Any = when (value) {
		is String -> value
		is Boolean -> value.toString()
		is Byte, is Short, is Int, is Long, is UByte, is UShort, is UInt, is ULong -> value.toString()
		is Float -> if (value.isFinite()) value.toString() else failOutput(value)
		is Double -> if (value.isFinite()) value.toString() else failOutput(value)
		else -> failOutput(value)
	}

	override fun coerceInputValue(value: Any): Any? = value as? String ?: failInput(value)

	override val coerceInputLiteral: (value: GValue) -> Any? = { literal ->
		(literal as? GStringValue)?.value ?: failInput(literal)
	}

	// The two directions deliberately use different wording, mirroring graphql-js.
	private fun failOutput(value: Any?): Nothing = GError(message = "String cannot represent value: ${describeValue(value)}").throwException()

	private fun failInput(value: Any?): Nothing = GError(message = "String cannot represent a non string value: ${describeValue(value)}").throwException()
}
