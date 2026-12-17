package io.fluidsonic.graphql

/**
 * Reports [node] if its name begins with `__`, which introspection reserves.
 *
 * Every named member of a schema is subject to this rule — a field, an argument, an input field, an enum value
 * and a directive. A reserved *type* name is not: the [GSchema] factory refuses to build such a schema, so no
 * type reaching validation can carry one.
 */
// §4's Reserved Names restates the same prohibition and adds the reason: `__` is what introspection's own names use.
// https://spec.graphql.org/draft/#sec-Names.Reserved-Names
// https://spec.graphql.org/draft/#sec-Introspection.Reserved-Names
internal fun validateName(node: GNode.WithName, errors: MutableList<GError>) {
	// Deliberately `startsWith` rather than `GLanguage.isValidIntrospectionName`, which additionally requires the
	// rest of the name to be a valid identifier: graphql-js reports on the prefix alone, and a name that is not an
	// identifier at all cannot reach here through the parser anyway.
	if (!node.name.startsWith("__")) {
		return
	}

	errors += GError(
		message = "Name \"${node.name}\" must not begin with \"__\", which is reserved by GraphQL introspection.",
		nodes = listOf(node.nameNode),
	)
}
