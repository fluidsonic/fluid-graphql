package io.fluidsonic.graphql

// FIXME exception handling
internal class DefaultExecutor(
	private val exceptionHandler: GExceptionHandler?,
	private val fieldResolver: GFieldResolver<Any>?,
	private val schema: GSchema,
	private val rootResolver: GRootResolver,
) : GExecutor {

	override suspend fun execute(
		documentSource: String,
		operationName: String?,
		variableValues: Map<String, Any?>,
		extensions: GExecutorContextExtensionSet,
	): GResult<Map<String, Any?>> = execute(
		documentSource = GDocumentSource.of(documentSource),
		extensions = extensions,
		operationName = operationName,
		variableValues = variableValues,
	)

	// Parse, validate, execute — the full request pipeline, mirroring `graphql()` in graphql-js. An invalid
	// document fails the request right here, without any of it executing.
	// https://spec.graphql.org/draft/#sec-Validation
	// https://spec.graphql.org/draft/#sec-Validating-Requests
	override suspend fun execute(
		documentSource: GDocumentSource.Parsable,
		operationName: String?,
		variableValues: Map<String, Any?>,
		extensions: GExecutorContextExtensionSet,
	): GResult<Map<String, Any?>> = GDocument.parse(documentSource).flatMapValue { document ->
		// The schema is validated on every request, as `graphql()` does. `GSchema.validate()` memoizes, so
		// only the first request pays for it.
		val schemaErrors = schema.validate()
		if (schemaErrors.isNotEmpty()) {
			return@flatMapValue GResult.failure(schemaErrors.map { it.copy(isRequestError = true) })
		}

		val validationErrors = document.validate(schema)
		if (validationErrors.isNotEmpty()) {
			return@flatMapValue GResult.failure(validationErrors)
		}

		execute(
			document = document,
			extensions = extensions,
			operationName = operationName,
			variableValues = variableValues,
		)
	}

	// https://spec.graphql.org/draft/#ExecuteRequest()
	override suspend fun execute(
		document: GDocument,
		operationName: String?,
		variableValues: Map<String, Any?>,
		extensions: GExecutorContextExtensionSet,
	): GResult<Map<String, Any?>> {
		// Outside the catch on purpose: a broken schema is not something a client can cause, so it must fail
		// loudly instead of becoming a response error. Mirrors `execute()` in graphql-js.
		schema.assertValid()

		return try {
			executeRequest(document = document, operationName = operationName, variableValues = variableValues, extensions = extensions)
		} catch (exception: GErrorException) {
			// Last resort: no error raised during execution may escape the GResult contract.
			GResult.failure(exception.errors)
		}
	}

	private suspend fun executeRequest(
		document: GDocument,
		operationName: String?,
		variableValues: Map<String, Any?>,
		extensions: GExecutorContextExtensionSet,
	): GResult<Map<String, Any?>> = getOperation(document = document, name = operationName)
		.flatMapValue { operation ->
			makeContext(
				document = document,
				operation = operation,
				variableValues = variableValues,
				extensions = extensions,
			)
		}
		.flatMapValue { context ->
			when (context.operation.type) {
				// A query's root selection set is executed "normally", so its fields may run concurrently: reading
				// data is expected to be side-effect free, and the response cannot reveal the order.
				// https://spec.graphql.org/draft/#sec-Query
				// https://spec.graphql.org/draft/#ExecuteQuery()
				GOperationType.query -> executeOperation(strategy = Strategy.parallel, context = context)

				// A mutation's root selection set is executed *serially*, because each top-level field is expected
				// to cause a side effect and running them concurrently would race those side effects against
				// each other. https://spec.graphql.org/draft/#sec-Mutation
				// https://spec.graphql.org/draft/#ExecuteMutation()
				GOperationType.mutation -> executeOperation(strategy = Strategy.serial, context = context)

				GOperationType.subscription -> GResult.failure(
					GError(
						message = "Subscription operations are not yet supported.",
						nodes = listOf(context.operation),
						isRequestError = true,
					),
				)
			}
		}

	// https://spec.graphql.org/draft/#sec-Executing-the-Root-Selection-Set
	// https://spec.graphql.org/draft/#ExecuteRootSelectionSet()
	private suspend fun executeOperation(strategy: Strategy, context: DefaultExecutorContext): GResult<Map<String, Any?>> = when (strategy) {
		Strategy.parallel -> context.selectionSetExecutor.execute(
			selectionSet = context.operation.selectionSet,
			parent = context.root,
			parentType = context.rootType,
			path = GPath.root,
			context = context,
		)
		Strategy.serial -> context.selectionSetExecutor.executeSerially(
			selectionSet = context.operation.selectionSet,
			parent = context.root,
			parentType = context.rootType,
			path = GPath.root,
			context = context,
		)
	}

	// The `null` name has two distinct failures behind it and each must say which it is: a document with no
	// operation at all cannot be answered by supplying a name, and a document with several *can* — so reporting
	// either as the absence of an anonymous operation would be wrong, and for a document that does contain an
	// anonymous operation it would be plainly false.
	// https://spec.graphql.org/draft/#sec-Executing-Requests
	// https://spec.graphql.org/draft/#GetOperation()
	private fun getOperation(document: GDocument, name: String?): GResult<GOperationDefinition> {
		val operations = document.definitions.filterIsInstance<GOperationDefinition>()

		val operation = when (name) {
			null -> operations.singleOrNull()
			else -> document.operation(name)
		}

		if (operation !== null) {
			return GResult.success(operation)
		}

		return GResult.failure(
			GError(
				message = when {
					name != null -> "There is no operation named '$name' in the document."
					operations.isEmpty() -> "There is no operation in the document."
					else -> "An operation name must be provided because the document contains multiple operations."
				},
				isRequestError = true,
			),
		)
	}

	private suspend fun makeContext(
		document: GDocument,
		extensions: GExecutorContextExtensionSet,
		operation: GOperationDefinition,
		variableValues: Map<String, Any?>,
	): GResult<DefaultExecutorContext> {
		// Coercing variables needs a context, but a context no longer needs a root type up front: `rootType` on
		// `DefaultExecutorContext` is computed lazily from `operation` and `schema`, so a context for an operation
		// whose root type the schema does not declare can be built here without any stand-in value — there is
		// nothing to construct that the null check below and the discarded-on-failure result don't already cover.
		val context = DefaultExecutorContext(
			document = document,
			exceptionHandler = exceptionHandler,
			extensions = extensions,
			fieldResolver = fieldResolver,
			fieldSelectionExecutor = DefaultFieldSelectionExecutor,
			nodeInputConverter = NodeInputConverter,
			operation = operation,
			outputConverter = OutputConverter,
			root = Unit,
			schema = schema,
			selectionSetExecutor = DefaultSelectionSetExecutor,
			variableInputConverter = VariableInputConverter,
			variableValues = emptyMap(),
		)

		// `CoerceVariableValues()` is step 2 of `ExecuteRequest()`, while the assertion that the schema declares a
		// root type for this operation lives inside `ExecuteQuery()`/`ExecuteMutation()` — i.e. after it. So the
		// variables are coerced even when the root type is missing, and it is their errors the client is told
		// about; graphql-js answers the variable error for that combination too.
		// https://spec.graphql.org/draft/#ExecuteRequest()
		return context.variableInputConverter.convertValues(
			values = variableValues,
			operation = operation,
			context = context,
		).flatMapValue { coercedVariableValues ->
			if (schema.rootTypeForOperationType(operation.type) === null) {
				return GResult.failure(
					GError(
						message = "Schema is not configured for ${operation.type} operations.",
						nodes = listOf(operation),
						isRequestError = true,
					),
				)
			}

			resolveRoot(context = context).mapValue { root ->
				context.copy(
					root = root,
					variableValues = coercedVariableValues,
				)
			}
		}
	}

	// Root resolution happens before execution begins, so a failure here is a request error.
	// https://spec.graphql.org/draft/#sec-Errors.Request-Errors
	private suspend fun resolveRoot(context: DefaultExecutorContext): GResult<Any> = GResult.catchErrors {
		context.withExceptionHandler(origin = { GExceptionOrigin.RootResolver(resolver = rootResolver, context = context) }) {
			with(rootResolver) { context.resolveRoot() }
		}
	}.mapErrors { errors -> errors.map { error -> error.copy(isRequestError = true) } }

	// Only four entries may ever appear on an error: "message", "locations", "path" and "extensions".
	// https://spec.graphql.org/draft/#sec-Errors.Error-Result-Format
	private fun serializeError(error: GError): Map<String, Any?> = buildMap {
		put("message", error.message)

		(error.nodes.mapNotNull { it.origin } + error.origins)
			.filter { it.line > 0 && it.column > 0 }
			.map { mapOf("line" to it.line, "column" to it.column) }
			.ifEmpty { null }
			?.let { locations ->
				put("locations", locations)
			}

		// A name segment is serialized as a String and an index segment as a 0-indexed Int, which is what the
		// section's "must be strings / must be 0-indexed integers" sentence requires.
		// https://spec.graphql.org/draft/#sec-Response-Position
		error.path?.let { path ->
			put(
				"path",
				path.elements.map { element ->
					when (element) {
						is GPath.Element.Index -> element.value
						is GPath.Element.Name -> element.value
					}
				},
			)
		}

		error.extensions
			.ifEmpty { null }
			?.let { extensions ->
				put("extensions", extensions)
			}
	}

	// "data" and "errors" are the only entries produced. No top-level "extensions" entry is ever set: the
	// specification reserves it for implementers, so a caller who wants one adds it to this map.
	// https://spec.graphql.org/draft/#sec-Response
	// https://spec.graphql.org/draft/#sec-Execution-Result
	// https://spec.graphql.org/draft/#sec-Extensions
	// https://spec.graphql.org/draft/#sec-Additional-Entries
	override fun serializeResult(result: GResult<Map<String, Any?>>): Map<String, Any?> = buildMap {
		// "errors" comes first, as the section's Note asks and as graphql-js does.
		if (result.errors.isNotEmpty()) {
			put("errors", result.errors.map(::serializeError))
		}

		// A request error prevents execution from beginning, so the "data" key must be omitted entirely.
		// An execution error keeps the key — set to null if the error propagated all the way to the root.
		// https://spec.graphql.org/draft/#sec-Response-Format
		// https://spec.graphql.org/draft/#sec-Request-Error-Result
		if (result.errors.none { it.isRequestError }) {
			// https://spec.graphql.org/draft/#sec-Data
			put("data", result.valueOrNull())
		}
	}

	private enum class Strategy {

		parallel,
		serial,
	}
}
