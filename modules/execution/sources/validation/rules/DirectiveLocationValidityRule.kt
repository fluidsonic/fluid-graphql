package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Directives-Are-in-Valid-Locations
// https://spec.graphql.org/draft/#sec-Directives-Are-in-Valid-Locations.Formal-Specification
// https://spec.graphql.org/draft/#sec-Directives-Are-in-Valid-Locations.Explanatory-Text
internal class DirectiveLocationValidityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onDirective(directive: GDirective, visit: GValidationVisit) {
		val location = context.parentNode?.let { GDirectiveLocation.forNode(it) }
			?: return // Unknown location.

		val definition = context.relatedDirectiveDefinition
		if (definition === null) {
			return // Unknown directive.
		}

		if (definition.locations.isEmpty()) {
			return // Invalid directive definition.
		}

		if (definition.locations.contains(location)) {
			return // Valid location.
		}

		val allowedLocationsText = definition.locations
			.sortedBy { it.name }
			.joinToString(separator = ", ", lastSeparator = " or ")

		context.reportError(
			message = "Directive '@${directive.name}' is not valid on $location but only on $allowedLocationsText.",
			nodes = listOf(directive.nameNode, definition.locationNodes.first()),
		)
	}
}
