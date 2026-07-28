package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Field-Selections
internal class FieldSelectionExistenceRule(context: GValidationContext) : ValidationRule(context) {

	override fun onFieldSelection(selection: GFieldSelection, visit: GValidationVisit) {
		val parentType = context.relatedParentType ?: return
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
