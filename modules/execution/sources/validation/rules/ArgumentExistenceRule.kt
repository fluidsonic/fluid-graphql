package io.fluidsonic.graphql

internal class ArgumentExistenceRule(context: GValidationContext) : ValidationRule(context) {

	override fun onArgument(argument: GArgument, visit: GValidationVisit) {
		val argumentDefinition = context.relatedArgumentDefinition
		if (argumentDefinition !== null) {
			return // Exists.
		}

		when (context.parentNode) {
			is GDirective -> {
				val directiveDefinition = context.relatedDirectiveDefinition ?: return

				context.reportError(
					message = "Unknown argument '${argument.name}' for directive '${directiveDefinition.name}'.",
					nodes = listOf(argument.nameNode),
				)

				return
			}

			is GFieldSelection -> {
				val fieldDefinition = context.relatedFieldDefinition ?: return
				val parentType = context.relatedParentType ?: return

				context.reportError(
					message = "Unknown argument '${argument.name}' for field '${parentType.name}.${fieldDefinition.name}'.",
					nodes = listOf(argument.nameNode),
				)
			}

			is GObjectValue -> {
				val parentType = context.relatedParentType as? GInputObjectType ?: return

				context.reportError(
					message = "Field '${argument.name}' is not defined by type '${parentType.name}'.",
					nodes = listOf(argument.nameNode),
				)
			}

			else ->
				Unit
		}
	}
}
