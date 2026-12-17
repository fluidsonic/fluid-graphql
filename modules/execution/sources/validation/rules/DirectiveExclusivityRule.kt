package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location
// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location.Formal-Specification
// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location.Explanatory-Text
//
// This covers the *executable document* half of the section — every location an operation or fragment definition can
// carry a directive at. The type-system half is `validateDirectiveApplicationUniqueness`
// (modules/language/sources/model/SchemaValidationDirectiveCycles.kt), reached from `validateSchema`.
internal class DirectiveExclusivityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onAny(node: GNode, visit: GValidationVisit) {
		if (node !is GNode.WithDirectives) {
			return // No directives to check.
		}

		node.directives
			.asSequence()
			.mapNotNull { directive ->
				// Unknown.
				context.schema.directiveDefinition(directive.name)?.let { directive to it }
			}
			.filterNot { (_, definition) ->
				// Repeatable.
				definition.isRepeatable
			}
			.map { (directive, _) -> directive }
			.groupBy { directive -> directive.name }
			.filterNot { (_, directives) ->
				// Unique.
				directives.size == 1
			}
			.forEach { (name, directives) ->
				context.reportError(
					message = "Directive '@$name' must not occur multiple times.",
					nodes = directives.map { it.nameNode },
				)
			}
	}
}
