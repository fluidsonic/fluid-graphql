package io.fluidsonic.graphql

/**
 * Reports [directiveExtension] if the document defines no directive of that name.
 *
 * Structural rather than a validation rule, mirroring [validateTypeExtensionTarget]: an extension with nothing to
 * extend leaves the document unable to say what its own `@name` means, so the [GSchema] factory refuses to build a
 * schema from it instead of building one and reporting the problem afterwards.
 *
 * Only the directives the document itself *declares* count as defined — the specified directives the factory adds
 * are not extendable, exactly as a built-in scalar is not, and for the same reason: a document that does not declare
 * `@deprecated` never wrote the definition its extension would attach to. That also decides the suggestion pool.
 *
 * Reported into a list rather than thrown, so that the factory throws these together with the other structural
 * problems it finds.
 *
 * graphql-js accepts and silently discards such an extension as of 17.0.2, so this is deliberately stricter — the
 * specification's first Type Validation rule requires the previous directive to already be defined.
 *
 * @param declaredDirectiveNames The names of the directive definitions the document writes.
 */
// https://spec.graphql.org/draft/#sec-Directive-Extensions.Type-Validation
internal fun validateDirectiveExtensionTarget(directiveExtension: GDirectiveExtension, declaredDirectiveNames: Set<String>, errors: MutableList<GError>) {
	if (directiveExtension.name in declaredDirectiveNames) {
		return
	}

	val suggestion = didYouMean(suggestionList(input = directiveExtension.name, options = declaredDirectiveNames))

	errors += GError(
		message = "Cannot extend directive \"@${directiveExtension.name}\" because it is not defined.$suggestion",
		nodes = listOf(directiveExtension.nameNode),
	)
}
