package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-All-Variable-Uses-Defined
internal class AllVariableUsesDefinedRule(context: GValidationContext) : ValidationRule(context) {

	private var definedVarNames = mutableSetOf<String>()

	override fun onOperationDefinition(definition: GOperationDefinition, visit: GValidationVisit) {
		definedVarNames = mutableSetOf()

		// The names are collected by `onVariableDefinition` while the operation's subtree is traversed, so they are
		// only complete once the traversal leaves the operation again.
		visit.afterChildren {
			val usages = collectVariableRefs(definition, context.document)
			for ((name, node) in usages) {
				if (name !in definedVarNames) {
					context.reportError(
						message = "Variable '\$$name' is not defined.",
						nodes = listOf(node),
					)
				}
			}
		}
	}

	override fun onVariableDefinition(definition: GVariableDefinition, visit: GValidationVisit) {
		definedVarNames += definition.name
	}
}
