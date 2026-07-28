package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Input-Object-Required-Fields
internal class ObjectFieldRequirementRule(context: GValidationContext) : ValidationRule(context) {

	override fun onValue(value: GValue, visit: GValidationVisit) {
		if (value !is GObjectValue) {
			return // Irrelevant.
		}

		val type = context.relatedType as? GInputObjectType
			?: return // Cannot validate unknown or incorrect type.

		val missingArguments = type.argumentDefinitions
			.filter { it.isRequired() && value.argument(it.name) === null }
			.ifEmpty { return } // All required fields are provided.

		val missingArgumentsText =
			if (missingArguments.size == 1) {
				"field '${missingArguments.first().name}'"
			} else {
				"fields '${missingArguments.joinToString(separator = "', '", lastSeparator = "' and '", transform = { it.name })}'"
			}

		context.reportError(
			message = "Value for Input type '${type.name}' is missing required $missingArgumentsText.",
			nodes = listOf(value) + missingArguments.map { it.nameNode },
		)
	}
}
