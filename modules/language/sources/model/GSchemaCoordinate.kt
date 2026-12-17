package io.fluidsonic.graphql

/**
 * A human-readable reference to a schema element within a GraphQL schema — for example `Business`,
 * `Business.name`, `Query.searchBusiness(criteria:)`, `SearchFilter.OPEN_NOW`, `@private`, or `@private(scope:)`.
 *
 * A schema coordinate is a self-contained grammar with its own lexical tokens; it is not part of a [GDocument]
 * and carries no [GNode.origin]. Use [parse] to read one from text, and call [GSchema.resolve] to interpret it
 * against a schema. [toString] renders it back to its canonical textual form.
 *
 * @see GSchema.resolve
 */
// https://spec.graphql.org/draft/#sec-Schema-Coordinates
// https://spec.graphql.org/draft/#SchemaCoordinate
public sealed class GSchemaCoordinate {

	public abstract override fun toString(): String

	/** A coordinate referring to a named type, e.g. `Business`. */
	// https://spec.graphql.org/draft/#TypeCoordinate
	public data class TypeCoordinate(public val typeName: String) : GSchemaCoordinate() {

		override fun toString(): String = typeName
	}

	/**
	 * A coordinate referring to a field, input field, or enum value of a type, e.g. `Business.name`,
	 * `SearchCriteria.filter`, or `SearchFilter.OPEN_NOW`.
	 */
	// https://spec.graphql.org/draft/#MemberCoordinate
	public data class MemberCoordinate(public val typeName: String, public val memberName: String) : GSchemaCoordinate() {

		override fun toString(): String = "$typeName.$memberName"
	}

	/** A coordinate referring to an argument of a field, e.g. `Query.searchBusiness(criteria:)`. */
	// https://spec.graphql.org/draft/#ArgumentCoordinate
	public data class ArgumentCoordinate(public val typeName: String, public val fieldName: String, public val argumentName: String) : GSchemaCoordinate() {

		override fun toString(): String = "$typeName.$fieldName($argumentName:)"
	}

	/** A coordinate referring to a directive, e.g. `@private`. */
	// https://spec.graphql.org/draft/#DirectiveCoordinate
	public data class DirectiveCoordinate(public val directiveName: String) : GSchemaCoordinate() {

		override fun toString(): String = "@$directiveName"
	}

	/** A coordinate referring to an argument of a directive, e.g. `@private(scope:)`. */
	// https://spec.graphql.org/draft/#DirectiveArgumentCoordinate
	public data class DirectiveArgumentCoordinate(public val directiveName: String, public val argumentName: String) : GSchemaCoordinate() {

		override fun toString(): String = "@$directiveName($argumentName:)"
	}

	public companion object {

		/**
		 * Parses a schema coordinate from [text].
		 *
		 * Returns a [GResult.Success] with the parsed coordinate, or a [GResult.Failure] with a syntax error if
		 * [text] is not one of the five schema coordinate forms — for example if it contains whitespace, which a
		 * schema coordinate must never contain, unlike other GraphQL source text.
		 */
		// https://spec.graphql.org/draft/#sec-Schema-Coordinates.Parsing-a-Schema-Coordinate
		public fun parse(text: String): GResult<GSchemaCoordinate> = parseSchemaCoordinate(text)
	}
}
