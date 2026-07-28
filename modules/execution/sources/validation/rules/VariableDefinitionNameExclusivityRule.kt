package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Fragment-Name-Uniqueness
internal class VariableDefinitionNameExclusivityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onFragmentDefinition(definition: GFragmentDefinition, visit: GValidationVisit) {
		definition.variableDefinitions
			.groupBy { it.name }
			.filterNot { (_, variableDefinitions) ->
				// Unique.
				variableDefinitions.size == 1
			}
			.forEach { (name, variableDefinitions) ->
				context.reportError(
					message = "Fragment '${definition.name}' must not contain multiple variables with the same name '$$name'.",
					nodes = variableDefinitions.map { it.nameNode },
				)
			}
	}

	override fun onOperationDefinition(definition: GOperationDefinition, visit: GValidationVisit) {
		definition.variableDefinitions
			.groupBy { it.name }
			.filterNot { (_, variableDefinitions) ->
				// Unique.
				variableDefinitions.size == 1
			}
			.forEach { (name, variableDefinitions) ->
				val operationName = definition.name?.let { " '$it'" } ?: ""

				context.reportError(
					message = "Operation$operationName must not contain multiple variables with the same name '$$name'.",
					nodes = variableDefinitions.map { it.nameNode },
				)
			}
	}
}
