package io.fluidsonic.graphql

/**
 * A schema element that a [GSchemaCoordinate] can resolve to within a [GSchema]: a named type, a field, an
 * input field, an enum value, a field argument, a directive, or a directive argument.
 *
 * @see GSchema.resolve
 */
// https://spec.graphql.org/draft/#sec-Schema-Coordinates
public sealed class GSchemaElement {

	/** A named type, resolved from a [GSchemaCoordinate.TypeCoordinate]. */
	public data class Type(public val type: GNamedType) : GSchemaElement()

	/** A field of an object or interface type, resolved from a [GSchemaCoordinate.MemberCoordinate]. */
	public data class Field(public val field: GFieldDefinition) : GSchemaElement()

	/** An input field of an input object type, resolved from a [GSchemaCoordinate.MemberCoordinate]. */
	public data class InputField(public val inputField: GInputObjectArgumentDefinition) : GSchemaElement()

	/** A value of an enum type, resolved from a [GSchemaCoordinate.MemberCoordinate]. */
	public data class EnumValue(public val enumValue: GEnumValueDefinition) : GSchemaElement()

	/** An argument of a field, resolved from a [GSchemaCoordinate.ArgumentCoordinate]. */
	public data class FieldArgument(public val argument: GFieldArgumentDefinition) : GSchemaElement()

	/** A directive, resolved from a [GSchemaCoordinate.DirectiveCoordinate]. */
	public data class Directive(public val directive: GDirectiveDefinition) : GSchemaElement()

	/** An argument of a directive, resolved from a [GSchemaCoordinate.DirectiveArgumentCoordinate]. */
	public data class DirectiveArgument(public val argument: GDirectiveArgumentDefinition) : GSchemaElement()
}
