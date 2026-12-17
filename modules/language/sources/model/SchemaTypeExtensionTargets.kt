package io.fluidsonic.graphql

/**
 * Reports [typeExtension] if it has nothing to extend: no definition of that name among [typeDefinitionsByName], or
 * one whose kind the extension does not match.
 *
 * A built-in scalar counts as undefined, which is why extending `Int` is reported as "not defined" rather than as a
 * kind mismatch: only the document's own definitions are consulted, and a built-in scalar is never among them — the
 * [GSchema] factory refuses a definition of that name. graphql-js reports it identically, and for the same reason: its
 * SDL validation reads the document, never a schema. That also decides the suggestion pool — the document's type
 * names, whatever their kind, and *not* the built-in scalars or the introspection types, which no document can
 * extend.
 *
 * Reported into a list rather than thrown, so that the [GSchema] factory throws these together with the dangling type
 * references it finds — an extension of an undefined type may write a reference of its own, and upstream reports both.
 *
 * @param typeDefinitionsByName The type definitions the document writes, keyed by the name each declares.
 */
// https://spec.graphql.org/draft/#sec-Type-Extensions
// https://spec.graphql.org/draft/#sec-Scalar-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Union-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Enum-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Input-Object-Extensions.Type-Validation
internal fun validateTypeExtensionTarget(typeExtension: GTypeExtension, typeDefinitionsByName: Map<String, GNamedType>, errors: MutableList<GError>) {
	val definition = typeDefinitionsByName[typeExtension.name]
	val message = when {
		definition === null -> {
			val suggestion = didYouMean(suggestionList(input = typeExtension.name, options = typeDefinitionsByName.keys))

			"Cannot extend type \"${typeExtension.name}\" because it is not defined.$suggestion"
		}

		else -> kindMismatchLabel(typeExtension = typeExtension, definition = definition)
			?.let { "Cannot extend $it \"${typeExtension.name}\"." }
			?: return
	}

	errors += GError(message = message, nodes = listOf(typeExtension.nameNode))
}

/**
 * Returns how graphql-js names the kind [typeExtension] requires — `"non-object type"`, `"non-enum type"`, … —
 * or `null` if [definition] is of that kind and the extension therefore applies.
 *
 * Mirrors `extendedBy` exactly, including that only a [GCustomScalarType] can be extended: the built-in scalars
 * are `object`s of a sealed class, so a scalar extension of one has nothing to produce. That arm is reachable
 * only through the internal [GSchema] factory, because the public one refuses a definition named after a
 * built-in scalar.
 */
// https://spec.graphql.org/draft/#sec-Type-Extensions
// https://spec.graphql.org/draft/#sec-Scalar-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Union-Extensions.Type-Validation
private fun kindMismatchLabel(typeExtension: GTypeExtension, definition: GNamedType): String? = when (typeExtension) {
	is GEnumTypeExtension -> "non-enum type".takeIf { definition !is GEnumType }
	is GInputObjectTypeExtension -> "non-input object type".takeIf { definition !is GInputObjectType }
	is GInterfaceTypeExtension -> "non-interface type".takeIf { definition !is GInterfaceType }
	is GObjectTypeExtension -> "non-object type".takeIf { definition !is GObjectType }
	is GScalarTypeExtension -> "non-scalar type".takeIf { definition !is GCustomScalarType }
	is GUnionTypeExtension -> "non-union type".takeIf { definition !is GUnionType }
}
