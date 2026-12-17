package io.fluidsonic.graphql

/**
 * Reports every structural problem of [document] into [errors], in the order the document writes them.
 *
 * A structural problem is one that leaves the document unable to say what one of its own positions means, so no
 * schema can be built from it: a reserved or duplicate type name, a duplicate directive name, a second
 * `schema { … }` definition, one root operation type kind declared twice, an `extend` with nothing to extend, and a
 * type reference naming no definition. All of them report into the one list, so the [GSchema] factory throws every
 * problem the document has rather than the first — which is what `validateSDL` inside graphql-js's `buildSchema`
 * reports, and why the order has to be the document's rather than one group per rule: upstream runs every rule in a
 * single traversal, so a duplicate type name precedes the dangling reference written inside that very definition and
 * follows the one written above it.
 *
 * The duplicate-root-operation-type check is the one exception to that order: it needs every schema definition and
 * extension at once, so it runs after the walk rather than inside it.
 *
 * The nodes are read as written rather than merged. Merging drops an extension of a type nothing defines and replaces
 * a colliding member in place, so a problem written in either would go unseen.
 *
 * @param allowsReservedTypeNames Whether to accept type names the specification reserves. Turns off the reserved-and-
 *   duplicate *type* name check only; every other check here always applies.
 */
// https://spec.graphql.org/draft/#sec-Schema
internal fun validateStructure(document: GDocument, allowsReservedTypeNames: Boolean, errors: MutableList<GError>) {
	val typeDefinitions = document.definitions.filterIsInstance<GNamedType>()

	// The built-in scalars and the introspection types count as defined whether or not the document declares them,
	// and are suggestible for the same reason. Only what the document itself defines can be *extended*, though, which
	// is why the extension check gets the narrower map — upstream draws the same distinction.
	@OptIn(InternalGraphqlApi::class)
	val definedTypeNames = typeDefinitions.mapTo(hashSetOf()) { it.name } +
		builtinScalarTypeNames +
		GIntrospection.types().map { it.name }

	val typeDefinitionsByName = typeDefinitions.associateBy { it.name }
	val declaredTypeNames = hashSetOf<String>()
	val declaredDirectiveNames = hashSetOf<String>()

	// Collected up front rather than as the loop goes, because an `extend directive` may precede the definition it
	// extends — the same reason [typeDefinitionsByName] is built before the loop.
	val definedDirectiveNames = document.definitions.filterIsInstance<GDirectiveDefinition>().mapTo(hashSetOf()) { it.name }
	var schemaDefinitionCount = 0

	for (definition in document.definitions) {
		when (definition) {
			// Deliberately the directive definitions the document *declares*, not the list the [GSchema] factory
			// completes with the specified directives: those are only added when the document declares none of that
			// name, so they can neither collide nor write a reference to anything but a built-in scalar.
			is GDirectiveDefinition -> {
				validateDirectiveName(directiveDefinition = definition, declaredNames = declaredDirectiveNames, errors = errors)
				validateTypeReferences(node = definition, definedTypeNames = definedTypeNames, errors = errors)
			}

			is GDirectiveExtension -> validateDirectiveExtensionTarget(
				directiveExtension = definition,
				declaredDirectiveNames = definedDirectiveNames,
				errors = errors,
			)

			is GNamedType -> {
				if (!allowsReservedTypeNames) {
					validateTypeName(type = definition, declaredNames = declaredTypeNames, errors = errors)
				}

				validateTypeReferences(node = definition, definedTypeNames = definedTypeNames, errors = errors)
			}

			is GSchemaDefinition -> {
				schemaDefinitionCount += 1

				validateLoneSchemaDefinition(schemaDefinition = definition, isFirst = schemaDefinitionCount == 1, errors = errors)
				validateRootOperationTypeReferences(
					operationTypeDefinitions = definition.operationTypeDefinitions,
					definedTypeNames = definedTypeNames,
					errors = errors,
				)
			}

			is GSchemaExtension -> validateRootOperationTypeReferences(
				operationTypeDefinitions = definition.operationTypeDefinitions,
				definedTypeNames = definedTypeNames,
				errors = errors,
			)

			is GTypeExtension -> {
				validateTypeExtensionTarget(typeExtension = definition, typeDefinitionsByName = typeDefinitionsByName, errors = errors)
				validateTypeReferences(node = definition, definedTypeNames = definedTypeNames, errors = errors)
			}

			// An executable definition — an operation or a fragment — writes nothing this checks. It is validated
			// against a schema instead, which is a different pipeline.
			else -> Unit
		}
	}

	// Needs the whole document, so it cannot join the walk above: a repeat may be written in a schema extension that
	// precedes the definition it repeats, or in a second extension.
	validateOperationTypeUniqueness(
		schemaDefinition = document.definitions.filterIsInstance<GSchemaDefinition>().firstOrNull(),
		schemaExtensions = document.definitions.filterIsInstance<GSchemaExtension>(),
		errors = errors,
	)
}

/**
 * Reports [schemaDefinition] unless it is the first one the document writes.
 *
 * One error per definition beyond the first, so three of them yield two errors — the count graphql-js's
 * `LoneSchemaDefinitionRule` reports. The root operation types of *every* schema definition are still checked,
 * because the document has written them whether or not they can all be honoured; the factory then reads the first
 * definition, which is the only one a document it accepts can have.
 */
// https://spec.graphql.org/draft/#sec-Root-Operation-Types
private fun validateLoneSchemaDefinition(schemaDefinition: GSchemaDefinition, isFirst: Boolean, errors: MutableList<GError>) {
	if (!isFirst) {
		errors += GError(message = "Must provide only one schema definition.", nodes = listOf(schemaDefinition))
	}
}
