package io.fluidsonic.graphql

/**
 * Returns the [GFieldDefinition] for [name] on [parentType], including built-in introspection fields
 * (`__schema`, `__type`, `__typename`).
 *
 * Returns `null` if [parentType] has no field with that name.
 */
// The `takeIf { parentType == queryType }` guards below are the "`__schema` and `__type` … are accessible only in the
// root of a query operation" rule; `__typename` has no such guard because it is available on every object, interface
// and union type.
// https://spec.graphql.org/draft/#sec-Schema-Introspection
// https://spec.graphql.org/draft/#sec-Type-Name-Introspection
public fun GSchema.fieldDefinition(name: String, parentType: GNamedType): GFieldDefinition? = when (name) {
	Introspection.schemaField.name ->
		Introspection.schemaField.takeIf { parentType == queryType }

	Introspection.typeField.name ->
		Introspection.typeField.takeIf { parentType == queryType }

	Introspection.typenameField.name ->
		Introspection.typenameField

	else ->
		(parentType as? GNode.WithFieldDefinitions)?.fieldDefinition(name)
}
