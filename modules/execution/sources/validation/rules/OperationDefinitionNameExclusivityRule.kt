package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Operation-Name-Uniqueness
internal class OperationDefinitionNameExclusivityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onDocument(document: GDocument, visit: GValidationVisit) {
		document.definitions
			.filterIsInstance<GOperationDefinition>()
			.filter { it.name !== null }
			.groupBy { it.name!! }
			.filter { (_, operations) -> operations.size > 1 }
			.forEach { (name, operations) ->
				context.reportError(
					message = "The document must not contain multiple operations with the same name '$name'.",
					nodes = operations.map { it.nameNode!! },
				)
			}
	}
}
