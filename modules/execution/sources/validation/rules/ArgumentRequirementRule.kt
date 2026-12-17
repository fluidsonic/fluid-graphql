package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Required-Arguments
// Arguments are provided to both fields and directives, and this check applies in both cases.
// https://spec.graphql.org/draft/#sec-Validation.Arguments
internal class ArgumentRequirementRule(context: GValidationContext) : ValidationRule(context) {

	override fun onDirective(directive: GDirective, visit: GValidationVisit) {
		val definition = context.relatedDirectiveDefinition
			?: return // Cannot validate undefined directive.

		val missingArguments = definition.argumentDefinitions
			.filter { it.isRequired() && directive.argument(it.name) === null }
			.ifEmpty { return }

		val missingArgumentsText =
			if (missingArguments.size == 1) {
				"argument '${missingArguments.first().name}'"
			} else {
				"arguments '${missingArguments.joinToString(separator = "', '", lastSeparator = "' and '", transform = { it.name })}'"
			}

		context.reportError(
			message = "Directive '@${directive.name}' is missing required $missingArgumentsText.",
			nodes = listOf(directive.nameNode) + missingArguments.map { it.nameNode },
		)
	}

	override fun onFieldSelection(selection: GFieldSelection, visit: GValidationVisit) {
		val fieldDefinition = context.relatedFieldDefinition
			?: return // Cannot validate undefined fields.

		val missingArguments = fieldDefinition.argumentDefinitions
			.filter { it.isRequired() && selection.argument(it.name) === null }
			.ifEmpty { return }

		val missingArgumentsText =
			if (missingArguments.size == 1) {
				"argument '${missingArguments.first().name}'"
			} else {
				"arguments '${missingArguments.joinToString(separator = "', '", lastSeparator = "' and '", transform = { it.name })}'"
			}

		context.reportError(
			message = "Selection of field '${fieldDefinition.name}' is missing required $missingArgumentsText.",
			nodes = listOf(selection.nameNode) + missingArguments.map { it.nameNode },
		)
	}
}
