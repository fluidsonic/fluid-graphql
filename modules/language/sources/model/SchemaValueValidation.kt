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

	// We don't support variables here yet.
	if (value is GVariableRef) {
		return null
	}

	if (type is GNonNullType && value is GNullValue) {
		reportError()

		return errors
	}

	val isValidValue = when (val namedType = type.nullableType) {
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
					// validation time and is therefore checked again during coercion.
					// https://spec.graphql.org/draft/#sec-OneOf-Input-Objects.Input-Coercion
					if (namedType.directive(GLanguage.defaultOneOfDirective.name) !== null) {
						val field = value.arguments.distinctBy { it.name }.singleOrNull()
						if (field === null || field.value is GNullValue) {
							reportError(message = oneOfViolationMessage(typeName = namedType.name))
						}
					}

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
						} else {
							reportError()
						}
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
