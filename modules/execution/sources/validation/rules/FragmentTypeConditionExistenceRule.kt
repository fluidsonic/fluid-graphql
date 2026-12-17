package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Fragment-Spread-Type-Existence
// https://spec.graphql.org/draft/#sec-Fragment-Spread-Type-Existence.Formal-Specification
internal class FragmentTypeConditionExistenceRule(context: GValidationContext) : ValidationRule(context) {

	override fun onFragmentDefinition(definition: GFragmentDefinition, visit: GValidationVisit) {
		if (context.schema.resolveType(definition.typeCondition) !== null) {
			return // Type exists.
		}

		context.reportError(
			message = "A fragment must be specified on a type that exist in the schema.",
			nodes = listOf(definition.typeCondition),
		)
	}

	override fun onInlineFragmentSelection(selection: GInlineFragmentSelection, visit: GValidationVisit) {
		val typeCondition = selection.typeCondition
			?: return // Type condition is optional.

		if (context.schema.resolveType(typeCondition) !== null) {
			return // Type exists.
		}

		context.reportError(
			message = "A fragment spread must be specified on a type that exist in the schema.",
			nodes = listOf(typeCondition),
		)
	}
}
