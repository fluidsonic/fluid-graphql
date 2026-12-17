package io.fluidsonic.graphql

/**
 * Reports [defaultValue] if the type [typeRef] names does not accept it.
 *
 * Each violation is wrapped in graphql-js's own prefix — `"<label> has invalid default value: "`, or
 * `"… has invalid default value at [0]: "` for a list element — so that a message which by itself says only what is
 * wrong with the value also says which declaration wrote it.
 *
 * A reference that does not resolve is skipped: that is a different problem, and the [GSchema] factory refuses it
 * anyway, so this is reachable only through the internal factory.
 *
 * The wrapped message is fluid's own value-validation vocabulary, which matches upstream for a scalar — the scalar's
 * coercion produces it — but not for a bad enum value or a null in a non-null position, where fluid says
 * `Type 'E' does not allow value 'C'.` and upstream says `Value "C" does not exist in "E" enum.`. That divergence is
 * pinned by the §5.6.1 fixtures and is not this rule's to change: the same messages reach a caller through
 * `ValueValidityRule`, so the two pipelines have to agree with each other before either agrees with upstream.
 *
 * @param label How the declaration is named in a message — `Query.f(a:)`, `I.a`, `@d(a:)`.
 */
// https://spec.graphql.org/draft/#sec-Objects.Type-Validation
// https://spec.graphql.org/draft/#sec-Input-Objects.Type-Validation
// https://spec.graphql.org/draft/#sec-Type-System.Directives.Type-Validation
internal fun validateDefaultValue(schema: GSchema, label: String, defaultValue: GValue, typeRef: GTypeRef, errors: MutableList<GError>) {
	if (schema.resolveType(typeRef) === null) {
		return
	}

	collectDefaultValueErrors(schema = schema, label = label, value = defaultValue, typeRef = typeRef, position = "", errors = errors)
}

/**
 * Reports every violation of [value] against [typeRef], descending into a list literal so that each element's
 * violation carries its index.
 *
 * Only a list is descended into here; every other value is handed to [GSchema.validateValue] whole. A violation
 * nested inside an *input object* value therefore arrives without a positional suffix, where upstream would spell one
 * — [GSchema.collectValueErrors] tracks no path, and threading one through it would rewrite the messages
 * `ValueValidityRule` already pins.
 *
 * @param position The bracketed index path descended so far, empty at the top level.
 */
private fun collectDefaultValueErrors(schema: GSchema, label: String, value: GValue, typeRef: GTypeRef, position: String, errors: MutableList<GError>) {
	val elementTypeRef = (typeRef.nullableRef as? GListTypeRef)?.elementType
	if (value is GListValue && elementTypeRef !== null) {
		value.elements.forEachIndexed { index, element ->
			collectDefaultValueErrors(
				schema = schema,
				label = label,
				value = element,
				typeRef = elementTypeRef,
				position = "$position[$index]",
				errors = errors,
			)
		}

		return
	}

	val at = if (position.isEmpty()) "" else " at $position"

	for (error in schema.validateValue(value = value, typeRef = typeRef)) {
		errors += GError(message = "$label has invalid default value$at: ${error.message}", nodes = error.nodes)
	}
}
