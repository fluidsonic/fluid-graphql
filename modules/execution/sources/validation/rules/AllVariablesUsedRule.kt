package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-All-Variables-Used
internal class AllVariablesUsedRule(context: GValidationContext) : ValidationRule(context) {

	private var variableDefs = mutableListOf<GVariableDefinition>()

	override fun onOperationDefinition(definition: GOperationDefinition, visit: GValidationVisit) {
		variableDefs = mutableListOf()

		// The definitions are collected by `onVariableDefinition` while the operation's subtree is traversed, so
		// they are only complete once the traversal leaves the operation again.
		visit.afterChildren {
			val usedNames = collectVariableRefs(definition, context.document).map { it.first }.toSet()
			variableDefs.filter { it.name !in usedNames }
				.forEach { varDef ->
					context.reportError(
						message = "Variable '\$${varDef.name}' is defined but never used.",
						nodes = listOf(varDef.nameNode),
					)
				}
		}
	}

	override fun onVariableDefinition(definition: GVariableDefinition, visit: GValidationVisit) {
		variableDefs += definition
	}
}
