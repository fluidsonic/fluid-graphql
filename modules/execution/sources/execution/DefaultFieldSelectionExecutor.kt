package io.fluidsonic.graphql

internal object DefaultFieldSelectionExecutor {

	// §3.6.3 Result Coercion is a pointer sentence — "see Value Completion" — and this is fluid's `CompleteValue()`.
	// §3.7.3 and §3.8.1 are the same pointer for an abstract type: once `resolveAbstractType` has named the concrete
	// object type, the shared `is GCompositeType` arm below completes it through the very same expression an object
	// type takes, which is literally what "the same as the result coercion of the object" says.
	// §3.11.1, §3.12.2 and §3.13 are the analogous pointers for the list, non-null and combined arms.
	// https://spec.graphql.org/draft/#sec-Value-Completion
	// https://spec.graphql.org/draft/#CompleteValue()
	// https://spec.graphql.org/draft/#sec-Objects.Result-Coercion
	// https://spec.graphql.org/draft/#sec-Interfaces.Result-Coercion
	// https://spec.graphql.org/draft/#sec-Unions.Result-Coercion
	// https://spec.graphql.org/draft/#sec-List.Result-Coercion
	// https://spec.graphql.org/draft/#sec-Non-Null.Result-Coercion
	private suspend fun complete(
		selections: List<GFieldSelection>,
		result: GResult<Any?>,
		type: GType,
		parentType: GObjectType,
		fieldDefinition: GFieldDefinition,
		path: GPath,
		resolverContext: DefaultFieldResolverContext,
		context: DefaultExecutorContext,
	): GResult<Any?> = result
		.flatMapValue { value ->
			when (value) {
				null -> when (type) {
					// An execution error, not a crash: the enclosing `flatMapErrors` propagates the null upwards
					// until it reaches a nullable position. https://spec.graphql.org/draft/#sec-Handling-Execution-Errors
					is GNonNullType -> GResult.failure(
						GError(
							message = "Field '${parentType.name}.${fieldDefinition.name}' of type '${fieldDefinition.type}' resolved to null.",
							path = path,
							nodes = listOfNotNull(selections.firstOrNull()),
						),
					)

					else -> GResult.success()
				}

				else -> when (type) {
					// The failure to resolve an abstract type is *returned* rather than thrown, so it stays inside
					// this field's frame: the `flatMapErrors` below then nullifies it by this position's own type,
					// and the list-element frame keeps the index it added to `path`. Throwing instead would unwind
					// past both, and the catch that received it could not know either.
					is GCompositeType -> when (type) {
						is GAbstractType -> resolveAbstractType(
							abstractType = type,
							objectValue = value,
							path = path,
							selections = selections,
							context = context,
						)

						is GObjectType -> GResult.success(type)
					}.flatMapValue { childType ->
						context.selectionSetExecutor.execute(
							selectionSet = mergeSelectionSets(selections),
							parent = value,
							parentType = childType,
							path = path,
							context = context,
						).flatMapValue { childValue ->
							convertOutput(
								value = childValue,
								type = childType,
								parentType = parentType,
								path = path,
								fieldDefinition = fieldDefinition,
								context = context,
							)
						}
					}

					// A broken schema, not something a client can provoke.
					is GInputObjectType ->
						error("Field '${parentType.name}.${fieldDefinition.name}' must have an output type but has input type '${type.name}'.")

					is GLeafType ->
						convertOutput(
							value = value,
							type = type,
							parentType = parentType,
							path = path,
							fieldDefinition = fieldDefinition,
							context = context,
						)

					is GListType ->
						when (val elements = listElementsOrNull(value)) {
							// An execution error, not a pass-through: the declared type and the response must agree.
							// The element type's nullability is irrelevant here — nothing was ever completed as an
							// element, so the error belongs to the list field itself.
							// https://spec.graphql.org/draft/#sec-Handling-Execution-Errors
							null -> GResult.failure(
								GError(
									message = "Expected Iterable, but did not find one for field \"${parentType.name}.${fieldDefinition.name}\".",
									path = path,
									nodes = listOfNotNull(selections.firstOrNull()),
								),
							)

							else ->
								GResult
									.catchErrors {
										// Iterating is caller-supplied code — a `Sequence` body, a hand-written `iterator()` — so it
										// can fail right here, long after the resolver returned. Draining the elements within the
										// exception handler's reach turns such a failure into this position's execution error, exactly
										// as a throw from the resolver itself, instead of letting it escape `execute` as a raw
										// throwable. https://spec.graphql.org/draft/#sec-Errors.Execution-Errors
										context.withExceptionHandler(origin = { resolverContext.exceptionOriginAt(path) }) {
											elements.toList()
										}
									}
									.flatMapValue { drainedElements ->
										drainedElements.mapIndexed { index, element ->
											complete(
												selections = selections,
												result = GResult.success(element),
												type = type.elementType,
												parentType = parentType,
												fieldDefinition = fieldDefinition,
												path = path.addIndex(index),
												resolverContext = resolverContext,
												context = context,
											)
										}.flatten()
									}
						}

					// This arm and the `is GListType ->` arm above are, together, §3.13's "apply in a recursive
					// fashion": each unwraps one wrapper and calls back into `complete` with the inner type.
					// https://spec.graphql.org/draft/#sec-Combining-List-and-Non-Null
					is GNonNullType -> {
						val completed = complete(
							selections = selections,
							result = GResult.success(value),
							type = type.nullableType,
							parentType = parentType,
							fieldDefinition = fieldDefinition,
							path = path,
							resolverContext = resolverContext,
							context = context,
						)

						// The unwrapped frame answers an execution error of its own — a failed output coercion, or a
						// non-null child that nullified itself — by becoming null, because the type it was given
						// is nullable. This position is not, so that null cannot stand here and the errors have
						// to keep propagating outwards instead of stopping one level too early. That refusal *is*
						// §3.12.2's "if that result was null, then an execution error must be raised": the error is
						// not merely relayed here, it is what a null in a non-null position becomes.
						// https://spec.graphql.org/draft/#sec-Non-Null.Result-Coercion
						// https://spec.graphql.org/draft/#sec-Handling-Execution-Errors
						when {
							completed.valueOrNull() === null && completed.errors.isNotEmpty() -> GResult.failure(completed.errors)
							else -> completed
						}
					}
				}
			}
		}
		.flatMapErrors { errors -> nullifyErrors(errors = errors, type = type) }

	// An execution error stops at the first nullable position and keeps propagating outwards through
	// non-null ones — and when the position it stops at is a list, the *entire* list becomes null rather
	// than just the element that failed, because a non-null element type cannot hold the null either.
	// https://spec.graphql.org/draft/#sec-Handling-Execution-Errors
	// https://spec.graphql.org/draft/#sec-Executing-Collected-Fields.Errors-and-Non-Null-Types
	// https://spec.graphql.org/draft/#sec-Combining-List-and-Non-Null
	private fun nullifyErrors(errors: List<GError>, type: GType): GResult<Any?> = when (type) {
		is GNonNullType -> GResult.failure(errors)
		else -> GResult.success(value = null, errors = errors)
	}

	private fun convertOutput(
		value: Any,
		type: GType,
		parentType: GObjectType,
		path: GPath,
		fieldDefinition: GFieldDefinition,
		context: DefaultExecutorContext,
	): GResult<Any> = context.outputConverter.convertOutput(
		value = value,
		type = type,
		fieldDefinition = fieldDefinition,
		parentType = parentType,
		path = path,
		context = context,
	)

	// https://spec.graphql.org/draft/#sec-Executing-Fields
	// https://spec.graphql.org/draft/#ExecuteField()
	suspend fun execute(selections: List<GFieldSelection>, parent: Any, parentType: GObjectType, path: GPath, context: DefaultExecutorContext): GResult<Any?> =
		try {
			executeField(selections = selections, parent = parent, parentType = parentType, path = path, context = context)
		} catch (exception: GErrorException) {
			// Errors raised for conditions that cannot occur in a validated document must still honour the
			// GResult contract rather than escaping as a raw exception.
			GResult.failure(exception.errors)
		}.mapErrors { errors -> errors.map { it.locatedAt(selections) } }

	private suspend fun executeField(
		selections: List<GFieldSelection>,
		parent: Any,
		parentType: GObjectType,
		path: GPath,
		context: DefaultExecutorContext,
	): GResult<Any?> {
		// An error can occur only if this function was called directly with an empty selection list.
		require(selections.isNotEmpty()) { "'selections' must contain at least one selection." }

		val firstSelection = selections.first()
		if (GLanguage.isValidIntrospectionName(firstSelection.name)) {
			return executeIntrospection(
				selections = selections,
				originalParentType = parentType,
				path = path,
				context = context,
			)
		}

		// A field that the type does not define is skipped entirely, leaving its response key absent
		// rather than present-and-null. This mirrors graphql-js, which returns from `executeField`
		// when `schema.getField` finds no definition.
		val fieldDefinition = parentType.fieldDefinition(firstSelection.name)

		return when (fieldDefinition) {
			null -> GResult.success(NoValue)
			else -> {
				// Unreachable, and kept deliberately. Every way to obtain a `GSchema` short of its module-private
				// constructor runs the factory's dangling-reference check, so a field type always resolves. Keeping
				// the guard means a future construction path that skips that check fails loudly here instead of
				// surfacing as a null far downstream.
				val fieldType = context.schema.resolveType(fieldDefinition.type)
					?: error("Cannot resolve type '${fieldDefinition.type}' of field '${fieldDefinition.name}' in '${parentType.name}'.")

				resolveAndComplete(
					selections = selections,
					parent = parent,
					parentType = parentType,
					fieldDefinition = fieldDefinition,
					fieldType = fieldType,
					path = path,
					context = context,
				)
			}
		}
	}

	private suspend fun executeIntrospection(
		selections: List<GFieldSelection>,
		originalParentType: GObjectType,
		path: GPath,
		context: DefaultExecutorContext,
	): GResult<Any?> {
		require(selections.isNotEmpty()) { "'selections' must contain at least one selection." }

		val firstSelection = selections.first()

		val parent: Any
		val parentType: GObjectType

		val fieldDefinition = when (firstSelection.name) {
			Introspection.schemaField.name -> {
				parent = context.schema
				parentType = Introspection.schemaType(context.schema)

				Introspection.schemaField.takeIf { originalParentType == context.schema.queryType }
			}

			Introspection.typeField.name -> {
				parent = context.schema
				parentType = Introspection.schemaType(context.schema)

				Introspection.typeField.takeIf { originalParentType == context.schema.queryType }
			}

			Introspection.typenameField.name -> {
				parent = originalParentType
				parentType = Introspection.typeType(context.schema)

				Introspection.typenameField
			}

			else -> {
				parent = context.schema
				parentType = originalParentType

				null
			}
		} ?: return GResult.success(NoValue) // An unknown introspection field is skipped, same as any other unknown field.

		// No schema is swapped in here: the introspection types are members of `context.schema` itself.
		// Unreachable for the same reason as the guard above, and kept for the same reason.
		val fieldType = context.schema.resolveType(fieldDefinition.type)
			?: error("Cannot resolve type '${fieldDefinition.type}' of field '${fieldDefinition.name}' in '${originalParentType.name}'.")

		return resolveAndComplete(
			selections = selections,
			parent = parent,
			parentType = parentType,
			fieldDefinition = fieldDefinition,
			fieldType = fieldType,
			path = path,
			context = context,
		)
	}

	// Coerces the field's arguments, resolves its value and completes it. The three are one step because
	// `complete` needs the very resolver context the resolver was invoked with: a list value that is iterated
	// lazily fails while it is being completed, and that failure belongs to the resolver that handed it over.
	private suspend fun resolveAndComplete(
		selections: List<GFieldSelection>,
		parent: Any,
		parentType: GObjectType,
		fieldDefinition: GFieldDefinition,
		fieldType: GType,
		path: GPath,
		context: DefaultExecutorContext,
	): GResult<Any?> {
		val arguments = context.nodeInputConverter.convertArguments(
			node = selections.first(),
			definitions = fieldDefinition.argumentDefinitions,
			fieldSelectionPath = path,
			context = context,
		)

		// A resolver context needs the coerced arguments, so it exists exactly when there is a value to resolve.
		val resolverContext = arguments.valueOrNull()?.let { argumentValues ->
			DefaultFieldResolverContext(
				arguments = argumentValues,
				execution = context,
				fieldDefinition = fieldDefinition,
				parent = parent,
				parentType = parentType,
				path = path,
			)
		}

		return when (resolverContext) {
			// `valueOrNull` answers null only for a failure, so the arguments did not coerce: nothing was
			// resolved and there is nothing to complete, only errors to nullify by the field's type.
			null -> nullifyErrors(errors = arguments.errors, type = fieldType)

			else -> complete(
				selections = selections,
				// Kept inside `flatMapValue` so that errors a *successful* coercion collected still accumulate.
				result = arguments.flatMapValue { resolveFieldValue(parent = parent, resolverContext = resolverContext, context = context) },
				type = fieldType,
				parentType = parentType,
				fieldDefinition = fieldDefinition,
				path = path,
				resolverContext = resolverContext,
				context = context,
			)
		}
	}

	// Together with `DefaultSelectionSetExecutor.collectFieldSelections` this implements
	// https://spec.graphql.org/draft/#CollectSubfields(): the sub-selections of every merged field are concatenated
	// here, and collected there in a single pass, rather than collected per field and merged afterwards.
	// https://spec.graphql.org/draft/#sec-Field-Collection.Merging-Selection-Sets
	//
	// That single pass shares one `visitedFragments` set across all merged fields, so a fragment spread under two of
	// them expands only once. graphql-js `collectSubfields` does the same — it builds one context, and therefore one
	// `visitedFragmentNames`, and reuses it for every field. The draft instead calls `CollectFields` per field without
	// passing `visitedFragments`, so each call starts from an empty set and expands the fragment again. Both reach the
	// same response, because the visited set only decides how many duplicate entries land in a response key's field
	// set, and nothing downstream reads past the first entry except to concatenate sub-selections — which collapse
	// back onto the same response keys one level down. Verified against graphql@17.0.2 across twelve shared-fragment
	// shapes (duplicate spreads, fragments nested in fragments, differing type conditions, `@skip`, colliding
	// aliases): identical response maps and identical response key order in every one.
	private fun mergeSelectionSets(fieldSelections: List<GFieldSelection>) =
		GSelectionSet(selections = fieldSelections.flatMap { it.selectionSet?.selections.orEmpty() })

	// Answers a failure rather than throwing one, because only the caller's frame knows the field's nullability
	// and its index inside a list — see the call site.
	//
	// Task #58's default resolver, ported from graphql-js's `defaultTypeResolver`: a resolved value that is itself
	// a `Map` carrying a `"__typename"` string entry names its own concrete object type outright, with no
	// `kotlinType` involved at all — the Kotlin-shaped analogue of upstream reading a `__typename` property off a
	// duck-typed JS object. That name-based route is checked, and wins, before the `kotlinType`-based instance
	// check below, matching upstream's own precedence of `__typename` over its `isTypeOf` fallback. A resolver
	// returning a plain `Map<String, Any?>` for a dynamic, untyped value is already how this codebase's own tests
	// model such values (see `AbstractTypeResolutionTests`), so this reads an existing shape rather than inventing
	// new public API surface. A `Map` without a `"__typename"` entry, or a non-`Map` value, falls through to the
	// existing `kotlinType` check unchanged.
	// https://spec.graphql.org/draft/#sec-Value-Completion.Resolving-Abstract-Types
	// https://spec.graphql.org/draft/#ResolveAbstractType()
	// https://spec.graphql.org/draft/#sec-Interfaces.Result-Coercion
	// https://spec.graphql.org/draft/#sec-Unions.Result-Coercion
	private fun resolveAbstractType(
		abstractType: GAbstractType,
		objectValue: Any,
		path: GPath,
		selections: List<GFieldSelection>,
		context: DefaultExecutorContext,
	): GResult<GObjectType> {
		val possibleTypes = context.schema.getPossibleTypes(abstractType)
		val typeNameFromValue = (objectValue as? Map<*, *>)?.get("__typename") as? String

		return (possibleTypes.firstOrNull { it.name == typeNameFromValue } ?: possibleTypes.firstOrNull { it.kotlinType?.isInstance(objectValue) ?: false })
			?.let { GResult.success(it) }
			?: GResult.failure(
				GError(
					message = "Cannot resolve abstract type '${abstractType.name}' for Kotlin type " +
						"'${objectValue::class.qualifiedName}': $objectValue",
					path = path,
					nodes = listOfNotNull(selections.firstOrNull()),
				),
			)
	}

	// https://spec.graphql.org/draft/#sec-Value-Resolution
	// https://spec.graphql.org/draft/#ResolveFieldValue()
	private suspend fun resolveFieldValue(parent: Any, resolverContext: DefaultFieldResolverContext, context: DefaultExecutorContext): GResult<Any?> =
		GResult.catchErrors {
			when (val resolver = context.fieldResolver) {
				null -> resolverContext.next()
				else ->
					context.withExceptionHandler(origin = { GExceptionOrigin.FieldResolver(resolver = resolver, context = resolverContext) }) {
						with(resolver) {
							resolverContext.resolveField(parent = parent)
						}
					}
			}
		}
}

// An error raised inside a resolver, an output coercer or a lazily iterated list value knows nothing of the
// document, so it arrives without a location — and the specification says an error "should contain an entry with
// the key `locations`". `DefaultFieldSelectionExecutor.execute` is the innermost frame that still holds the field
// selection the failure happened at, so the selection is attached there, the same way `withExceptionHandler`
// fills in a missing `path`. The field selection rather than its name node, because a field begins at its alias.
//
// A nested field's error has already passed through this on its own way out and carries its own node by then,
// which is what `nodes.isEmpty()` keeps from being overwritten with the enclosing field's position.
// https://spec.graphql.org/draft/#sec-Errors.Error-Result-Format
private fun GError.locatedAt(selections: List<GFieldSelection>): GError = when {
	nodes.isEmpty() && origins.isEmpty() -> copy(nodes = listOfNotNull(selections.firstOrNull()))
	else -> this
}
