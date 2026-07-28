package io.fluidsonic.graphql

internal class DefaultFieldResolverContext(
	override val arguments: Map<String, Any?>,
	override val execution: DefaultExecutorContext,
	override val fieldDefinition: GFieldDefinition,
	private val parent: Any,
	override val parentType: GObjectType,
	override val path: GPath,
) : GFieldResolverContext {

	/**
	 * The origin to report for an exception thrown by this field's resolver while the response is at [path].
	 *
	 * [path] is usually this context's own, but a value the resolver produced lazily — a `Sequence` body, a
	 * hand-written `iterator()` — can fail while a list element further down is being completed.
	 */
	fun exceptionOriginAt(path: GPath): GExceptionOrigin = GExceptionOrigin.FieldResolver(
		// The executor-level resolver runs first, so whenever it is set it is the one that produced the value.
		// Unreachable with both absent: `next()` fails loudly for a field without a resolver, so no value that
		// could fail later on is ever produced.
		resolver = execution.fieldResolver
			?: resolverForField()
			?: error("No resolver is set for field '${parentType.name}.${fieldDefinition.name}'."),
		context = when (path) {
			this.path -> this
			else -> AtPath(path)
		},
	)

	@Suppress("UNCHECKED_CAST")
	override suspend fun next(): Any? = when (val resolver = resolverForField() as GFieldResolver<Any>?) {
		// A field without a resolver is a wiring bug in the application, not something a client can
		// provoke, so it must fail loudly instead of becoming a GraphQL error in the response.
		null -> error("No resolver is set for field '${parentType.name}.${fieldDefinition.name}'.")
		else -> execution.withExceptionHandler(origin = { GExceptionOrigin.FieldResolver(resolver = resolver, context = this) }) {
			resolver.resolveField(parent, context = Next())
		}
	}

	/**
	 * The resolver that produces this field's value: the one attached to the field definition, or the
	 * library's own for a field of an introspection type.
	 *
	 * The introspection types are pure data — the language module that owns them cannot express a resolver —
	 * so their resolution is supplied here rather than found on the node.
	 */
	private fun resolverForField(): GFieldResolver<*>? = fieldDefinition.resolver
		?: IntrospectionResolvers.resolverFor(typeName = parentType.name, fieldName = fieldDefinition.name)

	/** This context as seen from a deeper response position — a list element of the field's own value. */
	private inner class AtPath(override val path: GPath) : GFieldResolverContext by this

	private inner class Next : GFieldResolverContext by this {

		override suspend fun next(): Nothing = error("Resolver of field '${parentType.name}.${fieldDefinition.name}' cannot delegate resolution any further.")
	}
}
