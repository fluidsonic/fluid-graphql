package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Fragment-Spread-Is-Possible
internal class FragmentSelectionPossibilityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onFragmentSelection(selection: GFragmentSelection, visit: GValidationVisit) {
		val definition = context.relatedFragmentDefinition
			?: return // Cannot validate nonexistent fragment.

		val parentType = context.relatedParentType as? GCompositeType
			?: return // Cannot validate nonexistent or invalid type.

		val type = context.relatedType as? GCompositeType
			?: return // Cannot validate nonexistent or invalid type.

		val possibleParentTypes = context.schema.getPossibleTypes(parentType).toHashSet()
		val possibleTypes = context.schema.getPossibleTypes(type)
		val intersectionTypes = possibleTypes.intersect(possibleParentTypes)
		if (intersectionTypes.isNotEmpty()) {
			return // Fragment type condition can match.
		}

		context.reportError(
			message = "Fragment '${selection.name}' on '${type.name}' will never match the unrelated type '${parentType.name}'.",
			nodes = listOf(selection.nameNode, definition.typeCondition, type.nameNode, parentType.nameNode),
		)
	}

	override fun onInlineFragmentSelection(selection: GInlineFragmentSelection, visit: GValidationVisit) {
		val typeCondition = selection.typeCondition
			?: return // Fragment always matches.

		val parentType = context.relatedParentType as? GCompositeType
			?: return // Cannot validate nonexistent or invalid type.

		val type = context.relatedType as? GCompositeType
			?: return // Cannot validate nonexistent or invalid type.

		val possibleParentTypes = context.schema.getPossibleTypes(parentType).toHashSet()
		val possibleTypes = context.schema.getPossibleTypes(type)
		val intersectionTypes = possibleTypes.intersect(possibleParentTypes)
		if (intersectionTypes.isNotEmpty()) {
			return // Fragment type condition can match.
		}

		val relatedNodes = mutableListOf<GNode>(typeCondition)

		val relatedFieldSelection = context.relatedFieldSelection
		val relatedFragmentDefinition = context.relatedFragmentDefinition

		if (relatedFieldSelection !== null) {
			relatedNodes += relatedFieldSelection.nameNode
			context.relatedFieldDefinition?.let { relatedNodes += it.type }
		} else if (relatedFragmentDefinition !== null) {
			relatedNodes += relatedFragmentDefinition.typeCondition
		}

		relatedNodes += parentType.nameNode
		relatedNodes += type.nameNode

		context.reportError(
			message = "Inline fragment on '${type.name}' will never match the unrelated type '${parentType.name}'.",
			nodes = relatedNodes,
		)
	}
}
