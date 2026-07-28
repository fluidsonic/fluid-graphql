package io.fluidsonic.graphql

internal class DirectiveExistenceRule(context: GValidationContext) : ValidationRule(context) {

	override fun onDirective(directive: GDirective, visit: GValidationVisit) {
		val definition = context.relatedDirectiveDefinition
		if (definition !== null) {
			return // Exists.
		}

		context.reportError(
			message = "Unknown directive '@${directive.name}'.",
			nodes = listOf(directive.nameNode),
		)
	}
}
