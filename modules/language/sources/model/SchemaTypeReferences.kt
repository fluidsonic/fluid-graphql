package io.fluidsonic.graphql

/**
 * Reports every type reference written anywhere in [node] that names a type [definedTypeNames] does not hold.
 *
 * Deliberately stricter than the specification and matching graphql-js, whose `buildASTSchema` fails the same way: a
 * reference nothing defines leaves the schema unable to say what the position means, so it is refused rather than
 * reported as data. One error is added per written occurrence, as upstream reports one per occurrence rather than one
 * per missing name.
 *
 * Call it with a type definition, a type extension or a directive definition as written — never a merged
 * definition, which would hide a reference an extension wrote. Every node is still visited exactly once, because
 * merging copies member nodes rather than duplicating them.
 */
// https://spec.graphql.org/draft/#sec-Type-References.Semantics
internal fun validateTypeReferences(node: GNode, definedTypeNames: Set<String>, errors: MutableList<GError>) {
	// Deliberately recursive, for the same reason `referencedTypeNames` is: it walks one type or directive definition,
	// whose nesting is bounded by how deeply a type reference can wrap and therefore by the parser.
	if (node is GNamedTypeRef) {
		validateTypeReference(ref = node, definedTypeNames = definedTypeNames, errors = errors)
	}

	node.children().forEach { validateTypeReferences(node = it, definedTypeNames = definedTypeNames, errors = errors) }
}

/**
 * Reports every root operation type of [operationTypeDefinitions] that names a type [definedTypeNames] does not hold.
 *
 * Separate from [validateTypeReferences] because a schema definition and a schema extension are checked for the
 * references they declare explicitly and nothing else — a *conventional* root type name is not a reference at all: a
 * document that declares no `Query` type and no `schema { … }` builds, and `GSchema.validate()` reports the missing
 * query root type instead.
 */
// https://spec.graphql.org/draft/#sec-Root-Operation-Types
internal fun validateRootOperationTypeReferences(
	operationTypeDefinitions: List<GOperationTypeDefinition>,
	definedTypeNames: Set<String>,
	errors: MutableList<GError>,
) {
	for (operationTypeDefinition in operationTypeDefinitions) {
		validateTypeReference(ref = operationTypeDefinition.type, definedTypeNames = definedTypeNames, errors = errors)
	}
}

/**
 * Reports [ref] if [definedTypeNames] does not hold the name it writes, naming the defined types closest to it.
 *
 * The suggestion pool is [definedTypeNames] itself — the document's own type names plus the built-in scalars and the
 * introspection types — which is the pool upstream's `KnownTypeNamesRule` uses when it validates SDL, and why a
 * mistyped `Type` is answered with `__Type`.
 */
// https://spec.graphql.org/draft/#sec-Type-References.Semantics
private fun validateTypeReference(ref: GNamedTypeRef, definedTypeNames: Set<String>, errors: MutableList<GError>) {
	if (ref.name in definedTypeNames) {
		return
	}

	val suggestion = didYouMean(suggestionList(input = ref.name, options = definedTypeNames))

	errors += GError(message = "Unknown type \"${ref.name}\".$suggestion", nodes = listOf(ref))
}
