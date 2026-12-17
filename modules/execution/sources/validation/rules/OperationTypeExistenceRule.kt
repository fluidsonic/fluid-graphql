package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Validation.Operations
// https://spec.graphql.org/draft/#sec-All-Operation-Definitions
// https://spec.graphql.org/draft/#sec-Operation-Type-Existence
// https://spec.graphql.org/draft/#sec-Operation-Type-Existence.Formal-Specification
internal class OperationTypeExistenceRule(context: GValidationContext) : ValidationRule(context) {

	// Every operation kind is checked, query included: a schema reaching document validation is not asserted to be
	// valid, so a missing query root type has to be reported here rather than assumed away.
	override fun onOperationDefinition(definition: GOperationDefinition, visit: GValidationVisit) {
		if (context.schema.rootTypeForOperationType(definition.type) !== null) {
			return
		}

		// The whole operation is the node, so the location is its first token — the operation type keyword, or the
		// opening brace of a query shorthand.
		context.reportError(
			message = "The schema does not support ${definition.type} operations.",
			nodes = listOf(definition),
		)
	}
}
