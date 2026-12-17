package io.fluidsonic.graphql

/**
 * Reports a non-repeatable directive that [schema]'s schema definition and its extensions apply more than once
 * between them.
 *
 * The *merged* definition is read, which is what makes one check cover both §3.3.2's "must not already apply to the
 * previous Schema" and the plain `schema @foo @foo` case — the same argument [validateDirectiveApplicationUniqueness]
 * makes for a directive definition and its extensions.
 *
 * A schema whose document writes no `schema { … }` definition and no extension has no directive list to check, which
 * is every schema that relies on the default root operation type names.
 */
// https://spec.graphql.org/draft/#sec-Schema-Extension.Schema-Validation
// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location
internal fun validateSchemaDirectives(schema: GSchema, errors: MutableList<GError>) {
	val schemaDefinition = mergeSchemaExtensions(
		schemaDefinition = schema.document.definitions.filterIsInstance<GSchemaDefinition>().firstOrNull(),
		schemaExtensions = schema.document.definitions.filterIsInstance<GSchemaExtension>(),
	) ?: return

	validateDirectiveApplicationUniqueness(
		schema = schema,
		directives = schemaDefinition.directives,
		subjectLabel = "the schema",
		subjectNode = schemaDefinition,
		errors = errors,
	)
}
