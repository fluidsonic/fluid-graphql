package io.fluidsonic.graphql

// Hands the root node to a nested traversal that carries [context] as its data, and abandons the outer traversal
// right after so that it never descends itself. Only the outer traversal's data type is free, which is what lets
// `contextualize(context)` produce a visitor a caller can pass to `accept(visitor)` without a data argument.
private class ContextInjectingVisitor<Context : VisitorContext>(private val context: Context, private val next: Visitor<Context>) : Visitor<Any?>() {

	override fun onNode(node: GNode, data: Any?, visit: Visit) {
		node.accept(visitCoordinator = VisitCoordinator.defaultContextualized(next), data = context)

		visit.abort()
	}
}

/**
 * Wraps this visitor so it can be handed to `accept(visitor)` without a data argument, traversing with [context] as its
 * data and advancing that context once per node.
 *
 * [context] belongs to the caller and outlives the traversal, so it is restored to the state it was handed over in even
 * when the traversal is abandoned — see [VisitCoordinator.defaultContextualized].
 */
@InternalGraphqlApi
public fun <Context : VisitorContext> Visitor<Context>.contextualize(context: Context): Visitor<Any?> = ContextInjectingVisitor(context = context, next = this)
