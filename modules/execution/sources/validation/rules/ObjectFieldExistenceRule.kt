package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Input-Object-Field-Names
internal class ObjectFieldExistenceRule(context: GValidationContext) : ValidationRule(context) {

	override fun onArgument(argument: GArgument, visit: GValidationVisit) {
		val parentType = context.relatedParentType as? GInputObjectType
			?: return // Cannot validate unknown or incorrect type.

		// `inputFieldDefinition must exist`.
		// https://spec.graphql.org/draft/#sec-Input-Object-Field-Names.Formal-Specification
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
