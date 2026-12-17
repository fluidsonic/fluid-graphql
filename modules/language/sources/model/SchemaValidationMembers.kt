package io.fluidsonic.graphql

/**
 * Reports [type] if it defines no member at all, and reports nothing for a scalar, which has none to define.
 *
 * A member is a field for an object and an interface, an input field for an input object, a member type for a
 * union, and a value for an enum. graphql-js names the kind in the message for an input object, a union and an
 * enum but not for an object or an interface; that asymmetry is reproduced here deliberately.
 */
// https://spec.graphql.org/draft/#sec-Objects.Type-Validation
// https://spec.graphql.org/draft/#sec-Interfaces.Type-Validation
// https://spec.graphql.org/draft/#sec-Unions.Type-Validation
// https://spec.graphql.org/draft/#sec-Enums.Type-Validation
// https://spec.graphql.org/draft/#sec-Input-Objects.Type-Validation
internal fun validateTypeHasMembers(type: GNamedType, errors: MutableList<GError>) {
	val message = when (type) {
		is GEnumType ->
			"Enum type ${type.name} must define one or more values."
				.takeIf { type.values.isEmpty() }

		is GInputObjectType ->
			"Input Object type ${type.name} must define one or more fields."
				.takeIf { type.argumentDefinitions.isEmpty() }

		is GInterfaceType ->
			"Type ${type.name} must define one or more fields."
				.takeIf { type.fieldDefinitions.isEmpty() }

		is GObjectType ->
			"Type ${type.name} must define one or more fields."
				.takeIf { type.fieldDefinitions.isEmpty() }

		is GUnionType ->
			"Union type ${type.name} must define one or more member types."
				.takeIf { type.possibleTypes.isEmpty() }

		is GScalarType -> null
	}

	if (message !== null) {
		errors += GError(message = message, nodes = listOf(type.nameNode))
	}
}

/**
 * Reports every member type [type] includes more than once, and every one that is not an object type.
 *
 * A union is a choice between concrete object types, so an interface, a union, an enum, a scalar or an input
 * object cannot be a member. A repeated member is reported at its second occurrence and then skipped, so a type
 * included twice yields one duplication error rather than a second non-object error as well.
 *
 * That [type] includes no member at all is reported by [validateTypeHasMembers] instead, which runs first.
 */
// Reading the MERGED union is what makes this the extension rule as well: a member an extension adds is in
// `possibleTypes` here, so repeating a base member — or adding a non-object one — is caught from this one walk.
// https://spec.graphql.org/draft/#sec-Unions.Type-Validation
// https://spec.graphql.org/draft/#sec-Union-Extensions.Type-Validation
internal fun validateUnionMembers(schema: GSchema, type: GUnionType, errors: MutableList<GError>) {
	val includedNames = hashSetOf<String>()

	for (memberRef in type.possibleTypes) {
		if (!includedNames.add(memberRef.name)) {
			errors += GError(message = "Union type ${type.name} can only include type ${memberRef.name} once.", nodes = listOf(memberRef))

			continue
		}

		// A reference that does not resolve is skipped: that is a different problem, and reporting it here would
		// double up on it.
		val memberType = schema.resolveType(memberRef)

		if (memberType !== null && memberType !is GObjectType) {
			errors += GError(
				message = "Union type ${type.name} can only include Object types, it cannot include ${memberType.name}.",
				nodes = listOf(memberRef),
			)
		}
	}
}

/**
 * Reports every value of [type] whose name introspection reserves.
 *
 * A value [type] declares twice is checked once, in its later declaration — see [lastOfEachName]. That the name is
 * declared twice at all is reported by [validateMemberNameUniqueness] instead.
 *
 * That [type] defines no value at all is reported by [validateTypeHasMembers] instead, which runs first.
 */
// https://spec.graphql.org/draft/#sec-Names.Reserved-Names
internal fun validateEnumValues(schema: GSchema, type: GEnumType, errors: MutableList<GError>) {
	for (value in type.values.lastOfEachName()) {
		validateName(node = value, errors = errors)

		validateDirectiveApplicationUniqueness(
			schema = schema,
			directives = value.directives,
			subjectLabel = "enum value ${type.name}.${value.name}",
			subjectNode = value.nameNode,
			errors = errors,
		)
	}
}
