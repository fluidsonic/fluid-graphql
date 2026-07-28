package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Fragment-Spread-Target-Defined
internal class FragmentSelectionExistenceRule(context: GValidationContext) : ValidationRule(context) {

	override fun onFragmentSelection(selection: GFragmentSelection, visit: GValidationVisit) {
		val definition = context.relatedFragmentDefinition
		if (definition !== null) {
			return // Fragment exists.
		}

		context.reportError(
			message = "Fragment '${selection.name}' does not exist.",
			nodes = listOf(selection.nameNode),
		)
	}
}
