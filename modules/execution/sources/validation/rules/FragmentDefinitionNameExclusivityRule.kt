package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Fragment-Name-Uniqueness
internal class FragmentDefinitionNameExclusivityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onDocument(document: GDocument, visit: GValidationVisit) {
		document.definitions
			.filterIsInstance<GFragmentDefinition>()
			.groupBy { it.name }
			.filter { (_, definitions) -> definitions.size > 1 }
			.forEach { (name, definitions) ->
				context.reportError(
					message = "The document must not contain multiple fragments with the same name '$name'.",
					nodes = definitions.map { it.nameNode },
				)
			}
	}
}
