package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Executable-Definitions
internal class DocumentExecutabilityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onDocument(document: GDocument, visit: GValidationVisit) {
		if (document.definitions.none { it is GOperationDefinition }) {
			context.reportError("In order to be executable, the document must contain at least one operation definition.")
		}

		val nonExecutableDefinitions = document.definitions.filterNot { it is GExecutableDefinition }
		if (nonExecutableDefinitions.isNotEmpty()) {
			context.reportError(
				message = "In order to be executable, the document must contain only executable definitions.",
				nodes = nonExecutableDefinitions,
			)
		}
	}
}
