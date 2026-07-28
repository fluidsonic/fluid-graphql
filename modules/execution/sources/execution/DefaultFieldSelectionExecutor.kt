package io.fluidsonic.graphql

internal object DefaultFieldSelectionExecutor {

	// https://spec.graphql.org/draft/#CompleteValue()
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
							nodes = listOfNotNull(selections.firstOrNull()?.nameNode),
						),
					)

					else -> GResult.success()
				}

				else -> when (type) {
					is GCompositeType -> {
						val childType = when (type) {
							is GAbstractType -> resolveAbstractType(
								abstractType = type,
								objectValue = value,
								context = context,
							)

							is GObjectType -> type
						}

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
									nodes = listOfNotNull(selections.firstOrNull()?.nameNode),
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
						// to keep propagating outwards instead of stopping one level too early.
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
	// non-null ones. https://spec.graphql.org/draft/#sec-Handling-Execution-Errors
	private fun nullifyErrors(errors: List<GError>, type: GType): GResult<Any?> = when (type) {
		is GNonNullType -> GResult.failure(errors)
		else -> GResult.success(value = null, errors = errors)
	}

	// The Kotlin counterpart of graphql-js's `isIterableObject`, which `completeListValue` uses to decide
	// what may stand for a list: any *object* carrying a callable `Symbol.iterator`, so arrays, typed
	// arrays, `Set`s, generators and hand-written iterables all qualify, while a primitive string does not
	// even though JavaScript strings are iterable (verified against graphql@17.0.2).
	// `Collection` alone would be too narrow for that: a `Sequence` (the generator analogue) and the array
	// types implement no collection interface, yet a resolver handing one back plainly meant a list.
	// `String` is a `CharSequence` rather than an `Iterable`, so it is rejected here exactly as upstream.
	// The unsigned array types need no arm of their own: `UIntArray` and its three siblings implement
	// `Collection`, so `is Iterable<*>` already matches them and they complete like any other collection.
	private fun listElementsOrNull(value: Any): Iterable<*>? = when (value) {
		is Iterable<*> -> value
		is Sequence<*> -> value.asIterable()
		is Array<*> -> value.asList()
		is BooleanArray -> value.asList()
		is ByteArray -> value.asList()
		is CharArray -> value.asList()
		is DoubleArray -> value.asList()
		is FloatArray -> value.asList()
		is IntArray -> value.asList()
		is LongArray -> value.asList()
		is ShortArray -> value.asList()
		else -> null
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

	// https://spec.graphql.org/draft/#ExecuteField()
	suspend fun execute(selections: List<GFieldSelection>, parent: Any, parentType: GObjectType, path: GPath, context: DefaultExecutorContext): GResult<Any?> =
		try {
			executeField(selections = selections, parent = parent, parentType = parentType, path = path, context = context)
		} catch (exception: GErrorException) {
			// Errors raised for conditions that cannot occur in a validated document must still honour the
			// GResult contract rather than escaping as a raw exception.
			GResult.failure(exception.errors)
		}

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

	// https://spec.graphql.org/draft/#ResolveAbstractType()
	private fun resolveAbstractType(abstractType: GAbstractType, objectValue: Any, context: DefaultExecutorContext) = // FIXME support default resolver
		context.schema.getPossibleTypes(abstractType)
			.firstOrNull { it.kotlinType?.isInstance(objectValue) ?: false } // FIXME
			?: GError(
				message = "Cannot resolve abstract type '${abstractType.name}' for Kotlin type " +
					"'${objectValue::class.qualifiedName}': $objectValue",
			).throwException()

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
