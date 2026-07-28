package io.fluidsonic.graphql

/**
 * Reports every problem with the directive definitions of [schema].
 *
 * Per directive, in this order: its name, whether it declares any location at all, and then, per argument, the
 * argument's name, its type — which must be usable in an input position — and whether it is a required argument
 * marked `@deprecated`.
 *
 * That a directive declares one argument name twice is reported by [validateMemberNameUniqueness] instead, which
 * runs over the whole document before this — the placement upstream's SDL rules have.
 *
 * Runs after the root operation types and before any type, which is where graphql-js places it.
 */
// https://spec.graphql.org/draft/#sec-Type-System.Directives
internal fun validateDirectiveDefinitions(schema: GSchema, errors: MutableList<GError>) {
	for (directiveDefinition in schema.directiveDefinitions) {
		validateName(node = directiveDefinition, errors = errors)

		// Unreachable through SDL — the parser rejects an unknown location name outright — but a directive built
		// programmatically can end up with an empty location set, and graphql-js reports that too.
		if (directiveDefinition.locations.isEmpty()) {
			errors += GError(
				message = "Directive @${directiveDefinition.name} must include 1 or more locations.",
				nodes = listOf(directiveDefinition.nameNode),
			)
		}

		// An argument the definition declares twice is checked once, in its later declaration — see [lastOfEachName].
		for (argument in directiveDefinition.argumentDefinitions.lastOfEachName()) {
			validateArgumentDefinition(
				schema = schema,
				label = "@${directiveDefinition.name}(${argument.name}:)",
				kindLabel = "Required argument",
				argument = argument,
				errors = errors,
			)
		}
	}
}
