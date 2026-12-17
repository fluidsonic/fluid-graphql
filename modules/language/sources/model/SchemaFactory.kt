package io.fluidsonic.graphql

/**
 * Builds a [GSchema] from an already-parsed [GDocument], optionally permitting reserved type names.
 *
 * Behaves exactly like the [GSchema] factory taking only a document, except that [allowsReservedTypeNames]
 * turns off the check for reserved and duplicate type names.
 *
 * This exists to reach the deduplication [GSchema.types] performs, which no document the public factory
 * accepts can trigger: a definition that shadows a built-in scalar or an introspection type is dropped in
 * favour of the library's own type.
 *
 * [allowsReservedTypeNames] turns off the reserved-and-duplicate *type* name check only; the structural checks
 * for duplicate directive names, surplus schema definitions, orphan type extensions and dangling type references
 * always apply.
 *
 * @param allowsReservedTypeNames Whether to accept type names the specification reserves.
 * @throws GErrorException if the document defines a reserved or duplicate type name and
 *   [allowsReservedTypeNames] is `false`.
 */
internal fun GSchema(document: GDocument, allowsReservedTypeNames: Boolean): GSchema {
	// Every structural check reports into one list and the throw comes once, so that a single
	// `extend type Nope { y: Missing }` yields both its problems and a document with several yields all of them, the
	// way upstream's SDL validation does. See [validateStructure] for why the order is the document's.
	val structuralErrors = mutableListOf<GError>()

	validateStructure(document = document, allowsReservedTypeNames = allowsReservedTypeNames, errors = structuralErrors)

	if (structuralErrors.isNotEmpty()) {
		throw GErrorException(structuralErrors)
	}

	val typeSystemDefinitions = document.definitions.filterIsInstance<GTypeSystemDefinition>()
	val typeSystemExtensions = document.definitions.filterIsInstance<GTypeSystemExtension>()

	// Directive extensions merge before the specified directives are added, so that `extend directive @deprecated …`
	// has nothing to extend and is refused rather than silently extending the library's own definition.
	val directiveDefinitions = mergeDirectiveExtensions(
		directiveDefinitions = typeSystemDefinitions.filterIsInstance<GDirectiveDefinition>(),
		directiveExtensions = typeSystemExtensions.filterIsInstance<GDirectiveExtension>(),
	).toMutableList()

	// Specified directives are added only when the document does not declare one of the same name.
	// https://spec.graphql.org/draft/#sec-Type-System.Directives.Built-in-Directives
	val defaultDirectiveDefinitions = listOf(
		GLanguage.defaultDeprecatedDirective,
		GLanguage.defaultIncludeDirective,
		GLanguage.defaultOneOfDirective,
		GLanguage.defaultSkipDirective,
		GLanguage.defaultSpecifiedByDirective,
	)

	for (defaultDirectiveDefinition in defaultDirectiveDefinitions) {
		if (directiveDefinitions.none { it.name == defaultDirectiveDefinition.name }) {
			directiveDefinitions += defaultDirectiveDefinition
		}
	}

	// The first, and therefore the only one: [validateStructure] has already refused a document carrying a second.
	// `GSchema.description` reads it the same way, so the description and the root operation types can never be taken
	// from different definitions.
	val schemaDefinition = typeSystemDefinitions.filterIsInstance<GSchemaDefinition>().firstOrNull()
	val schemaExtensions = typeSystemExtensions.filterIsInstance<GSchemaExtension>()

	// Extensions must be merged here rather than in the constructor: the constructor derives interface and
	// union membership from the types it receives, which would go out of sync with the merged ones.
	val typeDefinitions = mergeTypeExtensions(
		typeDefinitions = typeSystemDefinitions.filterIsInstance<GNamedType>(),
		typeExtensions = typeSystemExtensions.filterIsInstance<GTypeExtension>(),
	)

	// This is the "may omit the schema definition" reading rule: with no schema definition present, the conventional
	// type name stands in, so a plain `type Query { … }` is the query root.
	//
	// Deliberate divergence from graphql-js: fluid lets a schema *extension* override the conventional name, whereas
	// `buildASTSchema` applies the default-name assignment last and so overwrites an extension-declared root whenever
	// the document has no schema-definition node. `extend schema { query: MyQuery }` alongside a `type Query`
	// therefore resolves to `MyQuery` here and to `Query` upstream. The specification is silent, and honouring an
	// explicit declaration over a naming convention is the reading fluid keeps; pinned by
	// `SchemaDefinitionTests.testSchemaExtensionOverridesTheDefaultRootTypeName`.
	// https://spec.graphql.org/draft/#sec-Root-Operation-Types.Default-Root-Operation-Type-Names
	fun rootTypeRef(operationType: GOperationType, conventionalTypeName: String): GNamedTypeRef? =
		schemaExtensions.asReversed().firstNotNullOfOrNull { it.operationTypeDefinition(operationType) }?.type
			?: when (schemaDefinition) {
				null -> GTypeRef(conventionalTypeName)
				else -> schemaDefinition.operationTypeDefinition(operationType)?.type
			}

	return GSchema(
		directiveDefinitions = directiveDefinitions,
		document = document,
		mutationType = rootTypeRef(operationType = GOperationType.mutation, conventionalTypeName = GLanguage.defaultMutationTypeName),
		queryType = rootTypeRef(operationType = GOperationType.query, conventionalTypeName = GLanguage.defaultQueryTypeName),
		subscriptionType = rootTypeRef(operationType = GOperationType.subscription, conventionalTypeName = GLanguage.defaultSubscriptionTypeName),
		types = typeDefinitions,
	)
}
