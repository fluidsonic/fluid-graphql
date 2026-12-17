package io.fluidsonic.graphql

import kotlin.coroutines.cancellation.CancellationException

/**
 * Returns the violations that make [value] an illegal GraphQL value for [type], or for the type [typeRef]
 * identifies when no [type] is given, or `null` when nothing was checked.
 *
 * `null` and an empty list mean different things: `null` says no check applied — neither [type] nor [typeRef]
 * resolved to a type, or [value] is a [GVariableRef], whose runtime value is unknown here — while an empty list
 * would say the value was checked and found legal. The list is allocated only once something is reported.
 *
 * @param scalarLiteralCoercionOverride Returns the coercion that takes precedence over the one a given scalar
 *   defines itself, or `null` to use the scalar's own.
 * @param fullyWrappedTypeRef The reference to name in a message, kept while recursion unwraps [typeRef].
 * @param errors The list to report into; a new one is created when `null` and something is found.
 */
// Deliberately recursive, unlike the AST traversals: this descends a value tree one frame per level of list or
// input-object nesting. It is not a visitor, graphql-js's `coerceInputLiteral` recurses the same way — measured to
// exhaust the stack around 5000 levels of nested list literal — and both are dominated by the recursive-descent
// parser, which cannot produce a value nested that deeply in the first place. Making it iterative would move no
// limit.
@Suppress("NAME_SHADOWING")
internal fun GSchema.collectValueErrors(
	value: GValue,
	typeRef: GTypeRef?,
	type: GType?,
	scalarLiteralCoercionOverride: (type: GScalarType) -> ((value: GValue) -> Any?)?,
	fullyWrappedTypeRef: GTypeRef? = typeRef,
	errors: MutableList<GError>? = null,
): List<GError>? {
	val type = type
		?: typeRef?.let { resolveType(it) } // FIXME resolve in execution context
		?: return null // We don't check types - only values.

	var errors = errors

	// no inline: https://youtrack.jetbrains.com/issue/KT-31371
	/* inline */
	fun addError(error: GError) {
		(errors ?: mutableListOf<GError>().also { errors = it }).add(error)
	}

	fun reportError(message: String? = null, nodeInsteadOfTypeRef: GNode? = null) {
		val message = message ?: run {
			val valueText = when (value) {
				is GListValue -> "a list value"
				is GObjectValue -> "an input object value"
				else -> "value '$value'"
			}

			"Type '${fullyWrappedTypeRef?.underlyingName ?: type.name}' does not allow $valueText."
		}

		addError(
			GError(
				message = message,
				nodes = listOfNotNull(value, nodeInsteadOfTypeRef ?: fullyWrappedTypeRef),
			),
		)
	}

	// The generic catch is deliberate: a scalar coercion is arbitrary code, and letting a non-GraphQL
	// throwable escape would break the contract of *returning* the problems found. The executor does the
	// opposite and hands such a throwable to `GExceptionHandler`, which has no counterpart here.
	// no inline: https://youtrack.jetbrains.com/issue/KT-31371
	/* inline */
	@Suppress("TooGenericExceptionCaught")
	fun reportRejectedScalarLiteral(scalarType: GScalarType) {
		val coerce = scalarLiteralCoercionOverride(scalarType)
			?: scalarType.coerceInputLiteral
			// `GNullValue` is answered before a literal reaches here, so `unwrap` cannot yield null.
			?: { literal -> scalarType.coerceInputValue(checkNotNull(literal.unwrap()) { "A null literal must not reach scalar coercion." }) }

		try {
			coerce(value)
		} catch (exception: GErrorException) {
			// The error is kept whole — its extensions carry the machine-readable half of what a coercion
			// reports, and rebuilding it from the message alone would discard exactly that while keeping
			// the prose. Only the location is added, because that is the one thing a coercion cannot know:
			// it sees a value, never where in the document the value was written. A coercion that did set
			// its own nodes is left alone.
			for (error in exception.errors) {
				addError(
					when {
						error.nodes.isEmpty() -> error.copy(nodes = listOfNotNull(value, fullyWrappedTypeRef))
						else -> error
					},
				)
			}
		} catch (exception: CancellationException) {
			// Cancellation is not a coercion failure: swallowing it would keep a cancelled caller working.
			throw exception
		} catch (exception: Throwable) {
			// `message` is null for exceptions carrying none, e.g. a bare `NullPointerException`, where the
			// class name is the only thing left worth reporting.
			val described = exception.message ?: exception::class.simpleName ?: "unknown error"

			reportError(message = "Expected value of type \"${scalarType.name}\", but encountered error \"$described\"; found: $value.")
		}
	}

	// §5.6.1's Formal Specification checks a literal "with the assumption that any variableUsage nested within value
	// will represent a runtime value valid for usage in its position": §5.8.5 All Variable Usages Are Allowed checks
	// the variable's type and CoerceVariableValues checks its runtime value, so nothing is left to check here.
	// https://spec.graphql.org/draft/#sec-Values-of-Correct-Type.Formal-Specification
	if (value is GVariableRef) {
		return null
	}

	// This generic non-null/null branch is also what enforces §5.6.4's second clause — "the value of that input field
	// must not be the null literal" — because an input object field's value is checked here after the recursion below
	// has unwrapped to it, exactly as graphql-js reaches it from `ValuesOfCorrectTypeRule`.
	// https://spec.graphql.org/draft/#sec-Input-Object-Required-Fields.Formal-Specification
	if (type is GNonNullType && value is GNullValue) {
		reportError()

		return errors
	}

	val isValidValue = when (val namedType = type.nullableType) {
		// "GraphQL has a constant literal to represent enum input values. … a string literal must not be accepted
		// in its place." Refusing every `GValue` but `GEnumValue` here is where that ban becomes a request error.
		// https://spec.graphql.org/draft/#sec-Enums.Input-Coercion
		is GEnumType ->
			when (value) {
				is GEnumValue ->
					namedType.values.lastNamed(value.name) !== null

				is GNullValue ->
					true

				is GBooleanValue,
				is GFloatValue,
				is GIntValue,
				is GListValue,
				is GObjectValue,
				is GStringValue,
				is GVariableRef,
				-> false
			}

		is GInputObjectType ->
			when (value) {
				is GObjectValue -> {
					// Only syntactic fields can be counted here. The runtime value of a variable is unknown at
					// validation time and is therefore checked again during coercion. §5.6.1's Counter Example
					// № 168 case 5 also calls `{ dog: $dog }` invalid when `$dog` is a nullable variable,
					// because the OneOf field's value must be non-null. Neither this check nor graphql@17.0.2
					// reports it — the field count is satisfied and only a literal `null` is refused; a nullable
					// variable that resolves to null is caught by input coercion instead. Verified against
					// graphql@17.0.2.
					// https://spec.graphql.org/draft/#sec-OneOf-Input-Objects.Input-Coercion
					// https://spec.graphql.org/draft/#sec-Values-of-Correct-Type
					if (namedType.directive(GLanguage.defaultOneOfDirective.name) !== null) {
						val field = value.arguments.distinctBy { it.name }.singleOrNull()
						if (field === null || field.value is GNullValue) {
							reportError(message = oneOfViolationMessage(typeName = namedType.name))
						}
					}

					// §5.6.4's first clause — "for each field in fields, if field's type is non-null and has no default
					// value, an input field of that name must be provided". This is the section's only producer, at
					// every position a literal can occupy: the wrapped type was unwrapped above, so a non-null, list
					// or nested position reaches it just as a directly nullable one does.
					// https://spec.graphql.org/draft/#sec-Input-Object-Required-Fields
					// https://spec.graphql.org/draft/#sec-Input-Object-Required-Fields.Formal-Specification
					for (argumentDefinition in namedType.argumentDefinitions.lastOfEachName()) {
						if (argumentDefinition.isRequired()) {
							if (value.argument(argumentDefinition.name) === null) {
								reportError(
									message = "Required field '${argumentDefinition.name}' of type '${namedType.name}' is missing.",
									nodeInsteadOfTypeRef = argumentDefinition.nameNode,
								)
							}
						}
					}

					for (field in value.arguments) {
						val argumentDefinition = namedType.argumentDefinitions.lastNamed(field.name)
						if (argumentDefinition !== null) {
							collectValueErrors(
								value = field.value,
								typeRef = argumentDefinition.type,
								type = null,
								scalarLiteralCoercionOverride = scalarLiteralCoercionOverride,
								errors = errors ?: mutableListOf<GError>().also { errors = it },
							)
						}
						// An unknown field is §5.6.2 Input Object Field Names' business, reported by
						// `ObjectFieldExistenceRule`. Rejecting the *container* here too would report the input
						// object value itself as invalid merely because one of its fields was unknown, which
						// graphql-js does not do.
						// https://spec.graphql.org/draft/#sec-Input-Object-Field-Names
					}

					true
				}

				is GNullValue ->
					true

				is GBooleanValue,
				is GEnumValue,
				is GFloatValue,
				is GIntValue,
				is GListValue,
				is GStringValue,
				is GVariableRef,
				-> false
			}

		// A non-list value in a list position is valid: it coerces to a list of size one, so this rule must not
		// refuse it either. That acceptance is the validation-side twin of the two input converters' list arms.
		// https://spec.graphql.org/draft/#sec-List.Input-Coercion
		is GListType ->
			when (value) {
				is GListValue -> {
					for (element in value.elements) {
						collectValueErrors(
							value = element,
							typeRef = (typeRef?.nullableRef as GListTypeRef?)?.elementType,
							type = namedType.elementType,
							scalarLiteralCoercionOverride = scalarLiteralCoercionOverride,
							fullyWrappedTypeRef = fullyWrappedTypeRef,
							errors = errors ?: mutableListOf<GError>().also { errors = it },
						)
					}

					true
				}

				is GBooleanValue,
				is GEnumValue,
				is GFloatValue,
				is GIntValue,
				is GObjectValue,
				is GStringValue,
				-> {
					collectValueErrors(
						value = value,
						typeRef = (typeRef?.nullableRef as GListTypeRef?)?.elementType,
						type = namedType.elementType,
						scalarLiteralCoercionOverride = scalarLiteralCoercionOverride,
						fullyWrappedTypeRef = fullyWrappedTypeRef,
						errors = errors ?: mutableListOf<GError>().also { errors = it },
					)

					true
				}

				is GNullValue ->
					true

				is GVariableRef ->
					false
			}

		is GNonNullType ->
			error("Impossible.")

		// Every literal kind is listed rather than defaulted: a new one must be decided on here instead
		// of silently reaching the coercion, and no scalar can end up in an accept-everything arm that
		// was written for custom scalars.
		is GScalarType ->
			when (value) {
				is GNullValue ->
					true

				is GVariableRef ->
					false

				is GBooleanValue,
				is GEnumValue,
				is GFloatValue,
				is GIntValue,
				is GListValue,
				is GObjectValue,
				is GStringValue,
				-> {
					// A rejection is reported with the scalar's own wording, leaving nothing for the
					// generic message below to add.
					reportRejectedScalarLiteral(namedType)

					true
				}
			}

		is GInterfaceType,
		is GObjectType,
		is GUnionType,
		->
			true // We don't check types - only values.
	}

	if (!isValidValue) {
		reportError()
	}

	return errors
}
