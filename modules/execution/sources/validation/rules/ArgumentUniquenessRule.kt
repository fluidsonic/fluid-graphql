package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Argument-Uniqueness
internal class ArgumentUniquenessRule(context: GValidationContext) : ValidationRule(context) {

	override fun onFieldSelection(selection: GFieldSelection, visit: GValidationVisit) = checkArgUniqueness(selection.arguments)

	override fun onDirective(directive: GDirective, visit: GValidationVisit) = checkArgUniqueness(directive.arguments)

	private fun checkArgUniqueness(arguments: List<GArgument>) {
		arguments.groupBy { it.name }
			.filterValues { it.size > 1 }
			.forEach { (name, nodes) ->
				context.reportError(
					message = "Argument '$name' must not occur multiple times.",
					nodes = nodes.map { it.nameNode },
				)
			}
	}
}
