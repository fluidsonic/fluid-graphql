package io.fluidsonic.graphql

/**
 * Reports every root operation type kind that [schemaDefinition] and [schemaExtensions] declare more than once,
 * counting the definition's declarations before each extension's and the extensions' in document order.
 *
 * A structural problem rather than a spec-rule violation, and reported from [validateStructure] for that reason: a
 * document declaring `query` twice cannot say which declaration governs, so no schema can be built from it. Placing
 * it here also makes the first-wins/last-wins precedence question — which fluid and graphql-js answer differently —
 * unobservable, because neither answer is ever reached.
 *
 * One error per repeat beyond the first, so three declarations of one kind yield two errors, matching the
 * [validateLoneSchemaDefinition] convention and the count graphql-js's `validateSDL` reports.
 *
 * @param schemaDefinition The document's first schema definition, or `null` if it writes none. A second one is
 *   [validateLoneSchemaDefinition]'s problem, and the document is refused for it either way.
 */
// https://spec.graphql.org/draft/#sec-Root-Operation-Types
// https://spec.graphql.org/draft/#sec-Schema-Extension
internal fun validateOperationTypeUniqueness(schemaDefinition: GSchemaDefinition?, schemaExtensions: List<GSchemaExtension>, errors: MutableList<GError>) {
	val firstDeclarations = hashMapOf<GOperationType, GOperationTypeDefinition>()

	val declarations = schemaDefinition?.operationTypeDefinitions.orEmpty() +
		schemaExtensions.flatMap { it.operationTypeDefinitions }

	for (declaration in declarations) {
		val firstDeclaration = firstDeclarations.putIfAbsent(declaration.operationType, declaration) ?: continue

		errors += GError(
			message = "There can be only one ${declaration.operationType.name} type in schema.",
			nodes = listOf(firstDeclaration, declaration),
		)
	}
}
