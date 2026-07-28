package io.fluidsonic.graphql

// https://spec.graphql.org/draft/#sec-Input-Object-Field-Uniqueness
internal class ObjectFieldNameExclusivityRule(context: GValidationContext) : ValidationRule(context) {

	override fun onValue(value: GValue, visit: GValidationVisit) {
		if (value !is GObjectValue) {
			return // Irrelevant.
		}

		value.arguments
			.groupBy { it.name }
			.filter { (_, fields) -> fields.size > 1 }
			.forEach { (name, field) ->
				context.reportError(
					message = "An input object can only have a single field named '$name'.",
					nodes = field.map { it.nameNode },
				)
			}
	}
}
