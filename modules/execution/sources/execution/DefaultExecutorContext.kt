package io.fluidsonic.graphql

import kotlin.coroutines.cancellation.CancellationException

internal data class DefaultExecutorContext(
	override val document: GDocument,
	val exceptionHandler: GExceptionHandler?,
	override val extensions: GExecutorContextExtensionSet,
	val fieldResolver: GFieldResolver<Any>?,
	val fieldSelectionExecutor: DefaultFieldSelectionExecutor,
	val nodeInputConverter: NodeInputConverter,
	override val operation: GOperationDefinition,
	val outputConverter: OutputConverter,
	override val root: Any,
	override val schema: GSchema,
	val selectionSetExecutor: DefaultSelectionSetExecutor,
	val variableInputConverter: VariableInputConverter,
	override val variableValues: Map<String, Any?>,
) : GExecutorContext,
	GRootResolverContext {

	// Computed lazily, not passed into the constructor: `DefaultExecutor.makeContext` briefly builds a context for
	// an operation whose root type the schema does not declare, ahead of the check that reports that as a request
	// error — coercing variables must happen first, see the comment there — and that context is discarded unread.
	// A stored property would force a throwaway stand-in value into existence for that case; a lazy one means there
	// is nothing to stand in for, since nothing reads `rootType` before the check has already ruled the null case out.
	override val rootType: GObjectType by lazy(LazyThreadSafetyMode.NONE) {
		checkNotNull(schema.rootTypeForOperationType(operation.type)) {
			"Schema is not configured for ${operation.type} operations."
		}
	}

	override val execution: GExecutorContext
		get() = this

	inline fun <Result> withExceptionHandler(origin: () -> GExceptionOrigin, action: () -> Result): Result {
		try {
			return action()
		} catch (exception: GErrorException) {
			val resolvedOrigin = origin()
			val path = resolvedOrigin.responseFieldPath
			if (path != null) {
				throw GErrorException(
					exception.errors.map { error ->
						if (error.path == null) error.copy(path = path) else error
					},
				)
			}
			throw exception
		} catch (exception: CancellationException) {
			// Cancellation is not a failure of the resolver or coercer. Field resolvers suspend, so a cancelled
			// request unwinds through them as this exception; handing it to the exception handler would turn it
			// into a GraphQL error and leave the caller's coroutine believing it is still running.
			throw exception
		} catch (exception: Throwable) {
			with(exceptionHandler ?: throw exception) {
				@Suppress("NAME_SHADOWING")
				val origin = origin()

				DefaultExceptionHandlerContext(origin = origin)
					.handleException(exception)
					.let { error ->
						when (error.path) {
							null -> origin.responseFieldPath?.let { error.copy(path = it) } ?: error
							else -> error
						}
					}
					.throwException()
			}
		}
	}
}
