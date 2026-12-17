package io.fluidsonic.graphql

/**
 * Reports every problem with the fields [type] declares and with those fields' arguments.
 *
 * Per field, in this order: its name, its type — which must be usable in an output position — and then, per
 * argument, the argument's name, its type — which must be usable in an input position — and whether it is a
 * required argument marked `@deprecated`.
 *
 * A field or an argument [type] declares twice is checked once, in its later declaration — see [lastOfEachName].
 * That the name is declared twice at all is reported by [validateMemberNameUniqueness] instead.
 *
 * That [type] declares no field at all is reported by [validateTypeHasMembers] instead, which runs first.
 */
// The `argumentDefinitions` loop below is what makes §3.6.1's two rules reach every field argument.
// https://spec.graphql.org/draft/#sec-Objects.Type-Validation
// https://spec.graphql.org/draft/#sec-Interfaces.Type-Validation
// https://spec.graphql.org/draft/#sec-Field-Arguments
internal fun <TypeT> validateFields(schema: GSchema, type: TypeT, errors: MutableList<GError>) where TypeT : GNamedType, TypeT : GNode.WithFieldDefinitions {
	for (field in type.fieldDefinitions.lastOfEachName()) {
		validateName(node = field, errors = errors)

		validateTypeUsage(
			schema = schema,
			label = "${type.name}.${field.name}",
			typeRef = field.type,
			isOutputPosition = true,
			errors = errors,
		)

		validateDirectiveApplicationUniqueness(
			schema = schema,
			directives = field.directives,
			subjectLabel = "field ${type.name}.${field.name}",
			subjectNode = field.nameNode,
			errors = errors,
		)

		for (argument in field.argumentDefinitions.lastOfEachName()) {
			validateArgumentDefinition(
				schema = schema,
				label = "${type.name}.${field.name}(${argument.name}:)",
				kindLabel = "Required argument",
				argument = argument,
				errors = errors,
			)

			validateDirectiveApplicationUniqueness(
				schema = schema,
				directives = argument.directives,
				subjectLabel = "argument ${type.name}.${field.name}(${argument.name}:)",
				subjectNode = argument.nameNode,
				errors = errors,
			)
		}
	}
}

/**
 * Reports every problem with the input fields [type] declares.
 *
 * Per field, in this order: its name, its type — which must be usable in an input position — whether it is a
 * required field marked `@deprecated`, and, for a `@oneOf` input object, whether it is non-null or carries a
 * default value.
 *
 * An input field [type] declares twice is checked once, in its later declaration — see [lastOfEachName]. That the
 * name is declared twice at all is reported by [validateMemberNameUniqueness] instead.
 *
 * That [type] declares no input field at all is reported by [validateTypeHasMembers] instead, which runs first.
 */
// https://spec.graphql.org/draft/#sec-Input-Objects.Type-Validation
internal fun validateInputFields(schema: GSchema, type: GInputObjectType, errors: MutableList<GError>) {
	// Deliberately read *after* the extensions have been merged, unlike graphql-js, whose `isOneOf: isOneOf(astNode)`
	// reads the definition node alone and so silently ignores `extend input Foo @oneOf`.
	//
	// §3.10.2 forbids an extension to provide `@oneOf` at all, and `validateOneOfOnInputObjectExtensions` reports
	// exactly that — so the merged reading here is not a competing interpretation of where the directive may be
	// written, it is what keeps the forbidden spelling from *working*: a schema writing `extend input Foo @oneOf`
	// gets both the prohibition error and the OneOf field errors, rather than being silently accepted with two
	// non-null fields. Reverting to upstream's definition-node reading would restore that silence.
	// https://spec.graphql.org/draft/#sec-OneOf-Input-Objects
	// https://spec.graphql.org/draft/#sec-Input-Object-Extensions
	// https://spec.graphql.org/draft/#sec-Input-Object-Extensions.Type-Validation
	val isOneOf = type.directive(GLanguage.defaultOneOfDirective.name) !== null

	for (field in type.argumentDefinitions.lastOfEachName()) {
		validateArgumentDefinition(
			schema = schema,
			label = "${type.name}.${field.name}",
			kindLabel = "Required input field",
			argument = field,
			errors = errors,
		)

		validateDirectiveApplicationUniqueness(
			schema = schema,
			directives = field.directives,
			subjectLabel = "input field ${type.name}.${field.name}",
			subjectNode = field.nameNode,
			errors = errors,
		)

		if (isOneOf) {
			validateOneOfInputField(type = type, field = field, errors = errors)
		}
	}
}

/**
 * Reports [field] of the `@oneOf` input object [type] if it is non-null, and again if it carries a default
 * value.
 *
 * A `@oneOf` field must be nullable and must not carry a default value: exactly one field is supplied per
 * value, so a non-null or defaulted field could never be left out. Note the deliberate asymmetry with the
 * *variable* supplying such a field, which must be declared non-null — see `VariablesInAllowedPositionRule`.
 */
// https://spec.graphql.org/draft/#sec-Input-Objects.Type-Validation
private fun validateOneOfInputField(type: GInputObjectType, field: GArgumentDefinition, errors: MutableList<GError>) {
	if (field.type is GNonNullTypeRef) {
		errors += GError(message = "OneOf input field ${type.name}.${field.name} must be nullable.", nodes = listOf(field.nameNode))
	}

	if (field.defaultValue !== null) {
		errors += GError(message = "OneOf input field ${type.name}.${field.name} cannot have a default value.", nodes = listOf(field.nameNode))
	}
}

/**
 * Reports [argument] if its name is reserved, if its type cannot be used in an input position, or if it is
 * required and marked `@deprecated`, in that order.
 *
 * @param label How the argument is named in a message — `Query.field(name:)` for a field argument,
 *   `@directive(name:)` for a directive argument, `Input.name` for an input field.
 * @param kindLabel How the deprecation message names the argument's kind: graphql-js says "Required argument"
 *   for a field and directive argument but "Required input field" for an input object field.
 */
// https://spec.graphql.org/draft/#sec-Objects.Type-Validation
// https://spec.graphql.org/draft/#sec-Interfaces.Type-Validation
// https://spec.graphql.org/draft/#sec-Input-Objects.Type-Validation
// https://spec.graphql.org/draft/#sec-Type-System.Directives.Type-Validation
// https://spec.graphql.org/draft/#sec-Field-Arguments
// The required-argument/required-input-field ban below is stated by §3.13.3 alone — none of the anchors above
// says it.
// https://spec.graphql.org/draft/#sec--deprecated
internal fun validateArgumentDefinition(schema: GSchema, label: String, kindLabel: String, argument: GArgumentDefinition, errors: MutableList<GError>) {
	validateName(node = argument, errors = errors)

	validateTypeUsage(
		schema = schema,
		label = label,
		typeRef = argument.type,
		isOutputPosition = false,
		errors = errors,
	)

	// Deliberately the *presence* of `@deprecated` rather than `deprecationReason`, which graphql-js gates on. For a
	// bare `@deprecated` the two agree: `deprecationReason` is `null` here, but upstream coerces the directive's
	// arguments against the built-in definition, whose `reason` defaults to "No longer supported", so it reports the
	// argument too. They part only when the document *redefines* `@deprecated` with a nullable `reason` and writes
	// `@deprecated(reason: null)`: upstream coerces that against the built-in `reason: String!` regardless of the
	// document's own definition and throws while building the schema, where fluid honours the document and reports
	// this rule. Recorded in README.md's divergence register.
	if (argument.isRequired() && argument.deprecation !== null) {
		errors += GError(message = "$kindLabel $label cannot be deprecated.", nodes = listOf(argument.nameNode))
	}

	// Last, because upstream reports the argument's type problem before its default-value problem — a default value
	// checked against a type that is not even usable here would report the same declaration twice.
	argument.defaultValue?.let { defaultValue ->
		validateDefaultValue(schema = schema, label = label, defaultValue = defaultValue, typeRef = argument.type, errors = errors)
	}
}

/**
 * Reports [typeRef] if the type it names cannot be used where it is written.
 *
 * An output position accepts a scalar, object, interface, union or enum; an input position accepts a scalar,
 * enum or input object. The reported type includes the list and non-null wrappers exactly as written.
 *
 * A reference that does not resolve is skipped: that is a different problem, and reporting it here would double
 * up on it.
 *
 * @param label How the position is named in a message.
 * @param isOutputPosition Whether [typeRef] is written where an output type belongs rather than an input type.
 */
// The `isOutputPosition = true` call from `validateFields` is what makes an input object illegal as an object or
// interface field's return type (§3.10.3), and the `false` call is where §3.10's "input fields are scalars, enums,
// other input objects, or any wrapping type" is enforced.
// https://spec.graphql.org/draft/#sec-Input-and-Output-Types
// https://spec.graphql.org/draft/#sec-Input-Objects
// https://spec.graphql.org/draft/#sec-Input-Objects.Result-Coercion
internal fun validateTypeUsage(schema: GSchema, label: String, typeRef: GTypeRef, isOutputPosition: Boolean, errors: MutableList<GError>) {
	val type = schema.resolveType(typeRef) ?: return
	if (if (isOutputPosition) type.isOutputType() else type.isInputType()) {
		return
	}

	val expectation = if (isOutputPosition) "Output Type" else "Input Type"

	errors += GError(message = "The type of $label must be $expectation but got: ${type.name}.", nodes = listOf(typeRef))
}
