package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Field-Selections
// https://spec.graphql.org/draft/#sec-Field-Selections.Formal-Specification
internal class FieldSelectionExistenceRule(context: GValidationContext) : ValidationRule(context) {

	override fun onFieldSelection(selection: GFieldSelection, visit: GValidationVisit) {
		// §5.3.1 scopes the check to Object, Interface and Union types, so a selection set below a leaf-typed field is
		// none of this rule's business — `ScalarLeavesRule` (§5.3.3) owns that document, and upstream's `TypeInfo`
		// likewise leaves the parent type unset for a non-composite scope so its rule stays silent.
		val parentType = context.relatedParentType?.underlyingNamedType as? GCompositeType ?: return
		val fieldDefinition = context.relatedFieldDefinition
		if (fieldDefinition != null) {
			return
		}

		context.reportError(
			message = "Cannot select nonexistent field '${selection.name}' on type '${parentType.name}'.",
			nodes = listOf(selection.nameNode),
		)
	}
}
