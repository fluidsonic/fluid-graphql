package io.fluidsonic.graphql

/**
 * A GraphQL integer value literal.
 *
 * [value] is the literal's raw decimal digit string (an optional leading `-` followed by digits, exactly as written
 * in the source), not a fixed-width number: `IntValue` is a lexical production with no range limit of its own, and
 * the 32-bit bound belongs to the `Int` *scalar*'s input coercion. A fixed-width carrier — `Long` included — would
 * put a ceiling on the production that the grammar does not have, making some syntactically valid literal a syntax
 * error; that would also keep it away from `Float`, whose input coercion is required to accept an integer input
 * value of any magnitude. This mirrors graphql@17.0.2, which stores `IntValue` as an unbounded string for the same
 * reason.
 */
// https://spec.graphql.org/draft/#IntValue
// https://spec.graphql.org/draft/#sec-Int-Value
// https://spec.graphql.org/draft/#sec-Int.Input-Coercion
// https://spec.graphql.org/draft/#sec-Float.Input-Coercion
public class GIntValue(public val value: String, origin: GDocumentPosition? = null, extensions: GNodeExtensionSet<GIntValue> = GNodeExtensionSet.empty()) :
	GValue(
		extensions = extensions,
		origin = origin,
	) {

	override val kind: Kind get() = Kind.INT

	override fun equals(other: Any?): Boolean = this === other || (other is GIntValue && value == other.value)

	override fun equalsNode(other: GNode, includingOrigin: Boolean): Boolean = this === other ||
		(
			other is GIntValue &&
				value == other.value &&
				(!includingOrigin || origin == other.origin)
			)

	override fun hashCode(): Int = value.hashCode()

	override fun unwrap(): String = value

	public companion object
}

/** Creates a [GIntValue] from a [Byte]. */
public fun GIntValue(value: Byte): GIntValue = GIntValue(value.toString())

/** Creates a [GIntValue] from an [Int]. */
public fun GIntValue(value: Int): GIntValue = GIntValue(value.toString())

/** Creates a [GIntValue] without a source origin. */
public fun GIntValue(value: Long): GIntValue = GIntValue(value = value.toString(), origin = null)

/** Creates a [GIntValue] from a [UByte]. */
public fun GIntValue(value: UByte): GIntValue = GIntValue(value.toString())

/** Creates a [GIntValue] from a [Short]. */
public fun GIntValue(value: Short): GIntValue = GIntValue(value.toString())

/** Creates a [GIntValue] from a [UShort]. */
public fun GIntValue(value: UShort): GIntValue = GIntValue(value.toString())
