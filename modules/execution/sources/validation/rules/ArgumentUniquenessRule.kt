package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Argument-Uniqueness
// Arguments are provided to both fields and directives, and this check applies in both cases.
// https://spec.graphql.org/draft/#sec-Validation.Arguments
internal class ArgumentUniquenessRule(context: GValidationContext) : ValidationRule(context) {

	override fun onFieldSelection(selection: GFieldSelection, visit: GValidationVisit) = checkArgUniqueness(selection.arguments)

	override fun onDirective(directive: GDirective, visit: GValidationVisit) = checkArgUniqueness(directive.arguments)

	private fun checkArgUniqueness(arguments: List<GArgument>) {
		// The grouping IS `arguments must be the set containing only argument`: a name held by more than one argument
		// of the same Argument Set cannot be a set.
		// https://spec.graphql.org/draft/#sec-Argument-Uniqueness.Formal-Specification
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
