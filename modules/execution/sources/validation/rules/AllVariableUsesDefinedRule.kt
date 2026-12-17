package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-All-Variable-Uses-Defined
internal class AllVariableUsesDefinedRule(context: GValidationContext) : ValidationRule(context) {

	private var definedVarNames = mutableSetOf<String>()

	override fun onOperationDefinition(definition: GOperationDefinition, visit: GValidationVisit) {
		definedVarNames = mutableSetOf()

		// The names are collected by `onVariableDefinition` while the operation's subtree is traversed, so they are
		// only complete once the traversal leaves the operation again.
		// Two registered divergences from graphql@17.0.2 live here, both in README.md's register. The message names
		// neither the operation nor attaches it — upstream reports `Variable "$x" is not defined by operation "Q".`
		// carrying [Variable, OperationDefinition] — and a *fragment's* own variable definitions are not consulted, so
		// `query Q { ...f } fragment f($x: String) on Query { field(arg: $x) }` is invalid here and valid upstream
		// under `experimentalFragmentArguments`.
		// https://spec.graphql.org/draft/#sec-All-Variable-Uses-Defined.Formal-Specification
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
