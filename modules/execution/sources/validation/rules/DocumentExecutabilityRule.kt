package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Executable-Definitions
// https://spec.graphql.org/draft/#sec-Executable-Definitions.Formal-Specification
// https://spec.graphql.org/draft/#sec-Executable-Definitions.Explanatory-Text
// https://spec.graphql.org/draft/#ExecutableDocument
// https://spec.graphql.org/draft/#ExecutableDefinition
internal class DocumentExecutabilityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onDocument(document: GDocument, visit: GValidationVisit) {
		if (document.definitions.none { it is GOperationDefinition }) {
			context.reportError("In order to be executable, the document must contain at least one operation definition.")
		}

		// One error per offending definition, as the Formal Specification's "for each definition" demands and as
		// graphql-js does — these are independent violations, not one violation with several locations.
		for (definition in document.definitions) {
			if (definition is GExecutableDefinition) {
				continue
			}

			context.reportError(
				message = "In order to be executable, the document must contain only executable definitions.",
				nodes = listOf(definition),
			)
		}
	}
}
