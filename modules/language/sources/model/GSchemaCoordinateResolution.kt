package io.fluidsonic.graphql

/**
 * Resolves [coordinate] to the schema element it identifies within this schema.
 *
 * Returns `null` if the element the coordinate identifies does not exist — for example a field this schema's
 * type does not define. Throws [GErrorException] if a *non-leaf* part of the coordinate cannot be resolved —
 * for example a coordinate naming a type this schema does not define at all, or a field this schema's type does
 * not define when the coordinate goes on to name one of that field's arguments — because such a coordinate
 * cannot be interpreted in the context of this schema at all, unlike a leaf that simply does not exist.
 *
 * Resolving a coordinate that describes a meta-field or an element of the introspection schema (e.g.
 * `Business.__typename` or `__Type.fields(includeDeprecated:)`) has no behavior the specification defines; this
 * implementation resolves it exactly as it would any other coordinate, since [GSchema.types] lists the
 * introspection types as ordinary members of the type map.
 */
// https://spec.graphql.org/draft/#sec-Schema-Coordinates.Resolving-a-Schema-Coordinate
public fun GSchema.resolve(coordinate: GSchemaCoordinate): GSchemaElement? = when (coordinate) {
	is GSchemaCoordinate.TypeCoordinate ->
		resolveType(coordinate.typeName)?.let { GSchemaElement.Type(it) }

	is GSchemaCoordinate.MemberCoordinate ->
		resolveMemberCoordinate(coordinate)

	is GSchemaCoordinate.ArgumentCoordinate ->
		resolveArgumentCoordinate(coordinate)

	is GSchemaCoordinate.DirectiveCoordinate ->
		directiveDefinition(coordinate.directiveName)?.let { GSchemaElement.Directive(it) }

	is GSchemaCoordinate.DirectiveArgumentCoordinate ->
		resolveDirectiveArgumentCoordinate(coordinate)
}

// MemberCoordinate → Name.Name
// https://spec.graphql.org/draft/#MemberCoordinate
private fun GSchema.resolveMemberCoordinate(coordinate: GSchemaCoordinate.MemberCoordinate): GSchemaElement? {
	val type = resolveType(coordinate.typeName)
		?: nonLeafNotFound("Type \"${coordinate.typeName}\" referenced by schema coordinate \"$coordinate\" is not defined in this schema.")

	return when (type) {
		is GEnumType -> type.value(coordinate.memberName)?.let { GSchemaElement.EnumValue(it) }
		is GInputObjectType -> type.argumentDefinition(coordinate.memberName)?.let { GSchemaElement.InputField(it) }
		is GNode.WithFieldDefinitions -> type.fieldDefinition(coordinate.memberName)?.let { GSchemaElement.Field(it) }
		else -> nonLeafNotFound(
			"Type \"${coordinate.typeName}\" referenced by schema coordinate \"$coordinate\" is a ${type.kind} type, " +
				"but a member coordinate requires an Enum, Input Object, Object or Interface type.",
		)
	}
}

// ArgumentCoordinate → Name.Name(Name:)
// https://spec.graphql.org/draft/#ArgumentCoordinate
private fun GSchema.resolveArgumentCoordinate(coordinate: GSchemaCoordinate.ArgumentCoordinate): GSchemaElement? {
	val type = resolveType(coordinate.typeName)
		?: nonLeafNotFound("Type \"${coordinate.typeName}\" referenced by schema coordinate \"$coordinate\" is not defined in this schema.")

	val fieldOwner = type as? GNode.WithFieldDefinitions
		?: nonLeafNotFound(
			"Type \"${coordinate.typeName}\" referenced by schema coordinate \"$coordinate\" is a ${type.kind} type, " +
				"but an argument coordinate requires an Object or Interface type.",
		)

	val field = fieldOwner.fieldDefinition(coordinate.fieldName)
		?: nonLeafNotFound("Field \"${coordinate.fieldName}\" referenced by schema coordinate \"$coordinate\" is not defined on type \"${coordinate.typeName}\".")

	return field.argumentDefinition(coordinate.argumentName)?.let { GSchemaElement.FieldArgument(it) }
}

// DirectiveArgumentCoordinate → @Name(Name:)
// https://spec.graphql.org/draft/#DirectiveArgumentCoordinate
private fun GSchema.resolveDirectiveArgumentCoordinate(coordinate: GSchemaCoordinate.DirectiveArgumentCoordinate): GSchemaElement? {
	val directive = directiveDefinition(coordinate.directiveName)
		?: nonLeafNotFound("Directive \"@${coordinate.directiveName}\" referenced by schema coordinate \"$coordinate\" is not defined in this schema.")

	return directive.argumentDefinition(coordinate.argumentName)?.let { GSchemaElement.DirectiveArgument(it) }
}

private fun nonLeafNotFound(message: String): Nothing = GError(message = message).throwException()
