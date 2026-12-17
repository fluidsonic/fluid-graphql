package io.fluidsonic.graphql

/**
 * Reports every member and every field or directive argument that [schema]'s document declares twice, in the order
 * the document declares them.
 *
 * A member is a field for an object and an interface, an input field for an input object, and a value for an enum.
 * A union member and an implemented interface are not checked here: both accumulate when an extension is merged, so
 * [validateUnionMembers] and [validateInterfaces] see them all and report them from the merged type.
 *
 * The document is walked rather than the merged types, because merging replaces a colliding member in place and
 * leaves no trace of the collision: `extend type Foo { seven: Int }` over a base `seven: String` merges to a single
 * `seven`. Walking it in order is what puts each report where the offending declaration is written — a definition
 * and its extension interleave with the other types rather than grouping under their shared name, which is how
 * upstream's uniqueness rules come out of their single traversal.
 *
 * Per declaring node, the type's member names are checked before any of that node's fields' arguments are, which is
 * the order upstream's two separate SDL rules produce for one node.
 *
 * Reading the document means a type or directive definition [schema] was constructed with programmatically, without a
 * matching node in its document, is not covered — upstream's rule reads the document too, and the rules that read the
 * built schema, such as [validateDirectiveDefinitions], do cover it.
 */
// https://spec.graphql.org/draft/#sec-Objects.Type-Validation
// https://spec.graphql.org/draft/#sec-Interfaces.Type-Validation
// https://spec.graphql.org/draft/#sec-Enums.Type-Validation
// https://spec.graphql.org/draft/#sec-Input-Objects.Type-Validation
// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Enum-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Input-Object-Extensions.Type-Validation
internal fun validateMemberNameUniqueness(schema: GSchema, errors: MutableList<GError>) {
	val declaredMemberNameNodesByTypeName = hashMapOf<String, MutableMap<String, GName>>()

	fun declaredMemberNameNodes(typeName: String) = declaredMemberNameNodesByTypeName.getOrPut(typeName) { hashMapOf() }

	for (definition in schema.document.definitions) {
		when (definition) {
			is GDirectiveDefinition ->
				validateDirectiveArgumentNameUniqueness(directiveDefinition = definition, errors = errors)

			is GNamedType ->
				validateDeclaredMemberNames(
					typeName = definition.name,
					declaration = definition,
					declaredMemberNameNodes = declaredMemberNameNodes(definition.name),
					errors = errors,
				)

			is GTypeExtension ->
				validateDeclaredMemberNames(
					typeName = definition.name,
					declaration = definition,
					declaredMemberNameNodes = declaredMemberNameNodes(definition.name),
					errors = errors,
				)

			// An executable definition declares no type member; a schema definition or extension declares only root
			// operation types, whose uniqueness is not checked here.
			else -> Unit
		}
	}
}

/**
 * Reports every argument [directiveDefinition] declares more than once.
 *
 * Separate from [validateDeclaredMemberNames] because a directive definition is not a type: it cannot be extended,
 * so its arguments are all written in the one node.
 */
// https://spec.graphql.org/draft/#sec-Type-System.Directives.Type-Validation
internal fun validateDirectiveArgumentNameUniqueness(directiveDefinition: GDirectiveDefinition, errors: MutableList<GError>) {
	reportDuplicatedNames(members = directiveDefinition.argumentDefinitions, errors = errors) { name ->
		"Argument \"@${directiveDefinition.name}($name:)\" can only be defined once."
	}
}

/**
 * Reports every member [declaration] declares whose name [declaredMemberNames] already holds, and then every
 * argument one of its fields declares twice.
 *
 * @param typeName The name of the type [declaration] defines or extends, as it is named in a message.
 * @param declaredMemberNameNodes The name node of the first declaration of each member name already declared for that
 *   type, added to as they are seen — shared across the type's definition and every one of its extensions, which is
 *   what makes a name declared by two of them a repeat and lets the report point across both nodes.
 */
private fun validateDeclaredMemberNames(
	typeName: String,
	declaration: GNode,
	declaredMemberNameNodes: MutableMap<String, GName>,
	errors: MutableList<GError>,
) {
	when {
		declaration is GEnumType || declaration is GEnumTypeExtension ->
			reportRepeatedNames(members = declaredEnumValues(declaration), declaredNameNodes = declaredMemberNameNodes, errors = errors) { name ->
				"Enum value \"$typeName.$name\" can only be defined once."
			}

		declaration is GNode.WithFieldDefinitions -> {
			reportRepeatedNames(members = declaration.fieldDefinitions, declaredNameNodes = declaredMemberNameNodes, errors = errors) { name ->
				"Field \"$typeName.$name\" can only be defined once."
			}

			for (field in declaration.fieldDefinitions) {
				reportDuplicatedNames(members = field.argumentDefinitions, errors = errors) { name ->
					"Argument \"$typeName.${field.name}($name:)\" can only be defined once."
				}
			}
		}

		// graphql-js reports an input field as a "Field" too, so the message does not name the kind.
		declaration is GNode.WithArgumentDefinitions ->
			reportRepeatedNames(members = declaration.argumentDefinitions, declaredNameNodes = declaredMemberNameNodes, errors = errors) { name ->
				"Field \"$typeName.$name\" can only be defined once."
			}

		// A scalar and a union declare no member this rule covers.
		else -> Unit
	}
}

/**
 * Returns the enum values [node] declares, or an empty list if it declares none.
 *
 * A [GEnumType] and a [GEnumTypeExtension] both carry `values` without sharing an interface that exposes it,
 * which is why this cannot be a `filterIsInstance` like the field and input-field cases.
 */
private fun declaredEnumValues(node: GNode): List<GEnumValueDefinition> = when (node) {
	is GEnumType -> node.values
	is GEnumTypeExtension -> node.values
	else -> emptyList()
}

/**
 * Reports every element of [members] whose name [declaredNameNodes] already holds, recording the name node of each
 * name's first occurrence as it is seen.
 *
 * One error per *repeated* occurrence, so a name written three times yields two errors — how upstream reports a
 * field, an enum value and an input field. Each error points at both the occurrence that repeats a name and the one
 * it collides with, so every repeat names the same first occurrence.
 */
private fun reportRepeatedNames(
	members: List<GNode.WithName>,
	declaredNameNodes: MutableMap<String, GName>,
	errors: MutableList<GError>,
	message: (name: String) -> String,
) {
	for (member in members) {
		val firstNameNode = declaredNameNodes[member.name]

		if (firstNameNode === null) {
			declaredNameNodes[member.name] = member.nameNode
		} else {
			errors += GError(message = message(member.name), nodes = listOf(firstNameNode, member.nameNode))
		}
	}
}

/**
 * Reports every name that more than one element of [members] carries, once per name and in order of first
 * occurrence, pointing at every occurrence of that name.
 *
 * One error per duplicated *name* rather than per repeat, so a name written three times still yields one error —
 * how upstream's `UniqueArgumentDefinitionNamesRule` reports an argument, unlike the per-repeat rules above.
 */
private fun reportDuplicatedNames(members: List<GNode.WithName>, errors: MutableList<GError>, message: (name: String) -> String) {
	if (members.size < 2) {
		return
	}

	val nameNodesByName = linkedMapOf<String, MutableList<GName>>()

	for (member in members) {
		nameNodesByName.getOrPut(member.name) { mutableListOf() } += member.nameNode
	}

	for ((name, nameNodes) in nameNodesByName) {
		if (nameNodes.size > 1) {
			errors += GError(message = message(name), nodes = nameNodes)
		}
	}
}
