package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Directives-Are-Defined
// https://spec.graphql.org/draft/#sec-Directives-Are-Defined.Formal-Specification
// https://spec.graphql.org/draft/#sec-Directives-Are-Defined.Explanatory-Text
// `context.relatedDirectiveDefinition` IS the Formal Specification's "let directiveDefinition be the directive named
// directiveName", so reading it as null is that section's single `directiveDefinition must exist` failure. The
// Explanatory Text's "GraphQL servers define what directives they support and where they may be used" is the same
// clause read from the server's side: what the schema declares is the whole of what a document may name.
internal class DirectiveExistenceRule(context: GValidationContext) : ValidationRule(context) {

	override fun onDirective(directive: GDirective, visit: GValidationVisit) {
		val definition = context.relatedDirectiveDefinition
		if (definition !== null) {
			return // Exists.
		}

		context.reportError(
			message = "Unknown directive '@${directive.name}'.",
			nodes = listOf(directive.nameNode),
		)
	}
}
