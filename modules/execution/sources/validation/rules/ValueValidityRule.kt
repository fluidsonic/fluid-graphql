package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Values-of-Correct-Type
// The Explanatory Text names three literal positions — an argument, an input object field, a variable definition's
// default value. The first and third are the hooks below; the second is reached by `collectValueErrors` recursing
// into an object value.
// https://spec.graphql.org/draft/#sec-Values-of-Correct-Type.Explanatory-Text
internal class ValueValidityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onArgument(argument: GArgument, visit: GValidationVisit) {
		val argumentDefinition = context.relatedArgumentDefinition
			?: return // Cannot validate unknown argument.

		context.schema
			.validateValueForExecution(
				argument.value,
				type = null,
				typeRef = argumentDefinition.type,
				scalarLiteralCoercionOverride = ::attachedScalarLiteralCoercion,
			)
			.forEach { error ->
				context.reportError(error)
			}

		visit.skipChildren()
	}

	override fun onArgumentDefinition(definition: GArgumentDefinition, visit: GValidationVisit) {
		val defaultValue = definition.defaultValue
			?: return // Nothing to validate.

		val type = context.relatedType
			?: return // Cannot validate argument of unknown type.

		context.schema
			.validateValueForExecution(defaultValue, type = type, typeRef = null, scalarLiteralCoercionOverride = ::attachedScalarLiteralCoercion)
			.forEach { error ->
				context.reportError(error)
			}

		visit.skipChildren()
	}

	override fun onVariableDefinition(definition: GVariableDefinition, visit: GValidationVisit) {
		val defaultValue = definition.defaultValue
			?: return // Nothing to validate.

		val type = context.relatedType
			?: return // Cannot validate argument of unknown type.

		context.schema
			.validateValueForExecution(defaultValue, type = type, typeRef = null, scalarLiteralCoercionOverride = ::attachedScalarLiteralCoercion)
			.forEach { error ->
				context.reportError(error)
			}

		visit.skipChildren()
	}
}

// The validator must resolve the coercer the very same way `NodeInputConverter.coerceValueForScalar` does:
// a coercer attached to the type wins over the coercion the type performs itself, so validating without it
// would accept a literal that execution then rejects — or reject one it would have accepted.
private fun attachedScalarLiteralCoercion(type: GScalarType): ((value: GValue) -> Any?)? =
	type.inputLiteralCoercer?.let { coercer -> coercer::coerceInputLiteral }
