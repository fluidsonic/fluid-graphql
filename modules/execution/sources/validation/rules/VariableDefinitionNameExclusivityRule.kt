package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Variable-Uniqueness
// https://spec.graphql.org/draft/#sec-Variable-Uniqueness.Formal-Specification
internal class VariableDefinitionNameExclusivityRule(context: GValidationContext) : ValidationRule(context) {

	// The specification's `FragmentDefinition` production carries no `VariablesDefinition`, and graphql@17.0.2 refuses
	// to parse one unless `experimentalFragmentArguments` is set — so this branch tracks no spec clause. It is a
	// deliberate superset covering fluid's parser extension (`modules/language/sources/parsing/Parser.kt`), which
	// always accepts fragment variable definitions.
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
