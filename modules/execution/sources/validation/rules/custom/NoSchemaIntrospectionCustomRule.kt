package io.fluidsonic.graphql

// Ports graphql-js' `NoSchemaIntrospectionCustomRule`, including its exact message. Not a specification rule, and
// deliberately outside `GValidationRule.specified` — upstream keeps it out of `specifiedRules` too, because forbidding
// introspection is deployment policy rather than something a document can be wrong about.
//
// It reports introspection, it does not disable it: `GSchema.fieldDefinition` and `DefaultFieldSelectionExecutor` both
// resolve `__schema` and `__type` by name, so nothing here reaches the executor. The limitation is documented on the
// public handle, `GValidationRule.noSchemaIntrospection`, and pinned by `IntrospectionLimitingTests`.
@OptIn(InternalGraphqlApi::class)
internal class NoSchemaIntrospectionCustomRule(context: GValidationContext) : ValidationRule(context) {

	override fun onFieldSelection(selection: GFieldSelection, visit: GValidationVisit) {
		// A field the schema does not define has no type to judge; `FieldSelectionExistenceRule` owns that error.
		val type = context.relatedType ?: return
		if (type.underlyingNamedType.name !in introspectionTypeNames) {
			return
		}

		context.reportError(
			message = "GraphQL introspection has been disabled, but the requested query contained the field \"${selection.name}\".",
			nodes = listOf(selection),
		)
	}

	private companion object {

		/** The eight `__`-prefixed introspection types, matching upstream's `isIntrospectionType`. */
		val introspectionTypeNames = GIntrospection.typeNames.toSet()
	}
}
