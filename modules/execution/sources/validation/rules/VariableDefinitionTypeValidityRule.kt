package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Fragment-Name-Uniqueness
internal class VariableDefinitionTypeValidityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onVariableDefinition(definition: GVariableDefinition, visit: GValidationVisit) {
		val type = context.relatedType
			?: return // Unknown type.

		if (!type.isInputType()) {
			context.reportError(
				message = "Variable '$${definition.name}' cannot have output type '${type.name}'.",
				nodes = listOf(definition.type, type.underlyingNamedType.nameNode),
			)
		}
	}
}
