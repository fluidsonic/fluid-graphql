package io.fluidsonic.graphql

internal class ObjectFieldExistenceRule(context: GValidationContext) : ValidationRule(context) {

	override fun onArgument(argument: GArgument, visit: GValidationVisit) {
		val parentType = context.relatedParentType as? GInputObjectType
			?: return // Cannot validate unknown or incorrect type.

		val argumentDefinition = context.relatedArgumentDefinition
		if (argumentDefinition !== null) {
			return // Field exists.
		}

		context.reportError(
			message = "Unknown field '${argument.name}' for ${parentType.kind} type '${parentType.name}'.",
			nodes = listOf(argument.nameNode, parentType.nameNode),
		)
	}
}
