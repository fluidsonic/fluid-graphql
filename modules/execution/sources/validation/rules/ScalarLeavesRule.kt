package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Leaf-Field-Selections
// https://spec.graphql.org/draft/#sec-Leaf-Field-Selections.Formal-Specification
internal class ScalarLeavesRule(context: GValidationContext) : ValidationRule(context) {

	override fun onFieldSelection(selection: GFieldSelection, visit: GValidationVisit) {
		// Leaf-ness is decided on the underlying named type, but the message names the full wrapped type — as `graphql-js` does.
		val type = context.relatedType ?: return
		val selectionSet = selection.selectionSet

		when (type.underlyingNamedType) {
			is GLeafType ->
				if (selectionSet !== null) {
					context.reportError(
						message = "Field \"${selection.name}\" must not have a selection since type \"${type.name}\" has no subfields.",
						nodes = listOf(selectionSet),
					)
				}

			else ->
				if (selectionSet === null) {
					context.reportError(
						message = "Field \"${selection.name}\" of type \"${type.name}\" must have a selection of subfields. " +
							"Did you mean \"${selection.name} { ... }\"?",
						nodes = listOf(selection),
					)
				}
		}
	}
}
