package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Fragments-on-Object-Interface-or-Union-Types
// https://spec.graphql.org/draft/#sec-Fragments-on-Object-Interface-or-Union-Types.Formal-Specification
internal class FragmentTypeConditionValidityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onFragmentDefinition(definition: GFragmentDefinition, visit: GValidationVisit) {
		val type = context.schema.resolveType(definition.typeCondition)
			?: return // Cannot validate type that doesn't exist.

		if (type is GCompositeType) {
			return // Type is valid.
		}

		context.reportError(
			message = "Fragment \"${definition.name}\" cannot condition on non composite type \"${type.name}\".",
			nodes = listOf(definition.typeCondition, type.nameNode),
		)
	}

	override fun onInlineFragmentSelection(selection: GInlineFragmentSelection, visit: GValidationVisit) {
		val typeCondition = selection.typeCondition
			?: return // Type condition is optional.

		val type = context.schema.resolveType(typeCondition)
			?: return // Cannot validate type that doesn't exist.

		if (type is GCompositeType) {
			return // Type is valid.
		}

		context.reportError(
			message = "Fragment cannot condition on non composite type \"${type.name}\".",
			nodes = listOf(typeCondition, type.nameNode),
		)
	}
}
