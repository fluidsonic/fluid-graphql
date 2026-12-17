package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Lone-Anonymous-Operation
// https://spec.graphql.org/draft/#sec-Anonymous-Operation-Definitions
internal class AnonymousOperationExclusivityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onDocument(document: GDocument, visit: GValidationVisit) {
		val operations = document.definitions.filterIsInstance<GOperationDefinition>()
		if (operations.size <= 1) {
			return
		}

		val anonymousOperations = operations.filter { it.name === null }
		if (anonymousOperations.isEmpty()) {
			return
		}

		context.reportError(
			message = "The document must not contain more than one operation if it contains an anonymous operation.",
			nodes = anonymousOperations,
		)
	}
}
