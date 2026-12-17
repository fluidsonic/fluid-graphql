package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Argument-Names
// Arguments are provided to both fields and directives, and this check applies in both cases.
// https://spec.graphql.org/draft/#sec-Validation.Arguments
internal class ArgumentExistenceRule(context: GValidationContext) : ValidationRule(context) {

	override fun onArgument(argument: GArgument, visit: GValidationVisit) {
		// `argumentDefinition must exist`.
		// https://spec.graphql.org/draft/#sec-Argument-Names.Formal-Specification
		val argumentDefinition = context.relatedArgumentDefinition
		if (argumentDefinition !== null) {
			return // Exists.
		}

		when (context.parentNode) {
			is GDirective -> {
				val directiveDefinition = context.relatedDirectiveDefinition ?: return

				context.reportError(
					message = "Unknown argument '${argument.name}' for directive '${directiveDefinition.name}'.",
					nodes = listOf(argument.nameNode),
				)

				return
			}

			is GFieldSelection -> {
				val fieldDefinition = context.relatedFieldDefinition ?: return
				val parentType = context.relatedParentType ?: return

				context.reportError(
					message = "Unknown argument '${argument.name}' for field '${parentType.name}.${fieldDefinition.name}'.",
					nodes = listOf(argument.nameNode),
				)
			}

			// An input object's fields reach `onArgument` too, but they are §5.6.2's requirement rather than §5.4.1's —
			// `ObjectFieldExistenceRule` reports them, and upstream's `KnownArgumentNamesRule` stays silent likewise.
			else ->
				Unit
		}
	}
}
