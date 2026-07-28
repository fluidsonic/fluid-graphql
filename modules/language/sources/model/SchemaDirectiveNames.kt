package io.fluidsonic.graphql

/**
 * Reports [directiveDefinition] if [declaredNames] already holds its name, and adds that name otherwise.
 *
 * One error per definition beyond the first, so three definitions of `@d` yield two errors — the same count
 * graphql-js reports. Call it with the definitions the document *declares*, not the list the [GSchema] factory
 * completes with the specified directives: a specified directive is added only when the document declares none of
 * that name, so it can never collide, and a document that declares `@skip` once legitimately replaces the built-in
 * one.
 *
 * Reported into a list rather than thrown, so that the [GSchema] factory throws these together with the other
 * structural problems it finds, the way graphql-js reports them from one throw.
 */
// https://spec.graphql.org/draft/#sec-Type-System.Directives
internal fun validateDirectiveName(directiveDefinition: GDirectiveDefinition, declaredNames: MutableSet<String>, errors: MutableList<GError>) {
	if (!declaredNames.add(directiveDefinition.name)) {
		errors += GError(
			message = "There can be only one directive named \"@${directiveDefinition.name}\".",
			nodes = listOf(directiveDefinition.nameNode),
		)
	}
}
