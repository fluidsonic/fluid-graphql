package io.fluidsonic.graphql

/**
 * Drives a [Visitor] over a node tree: it decides in which order the nodes are handed over and honours what each
 * [Visit] asks for.
 *
 * This is library-internal ([InternalGraphqlApi]) and carries no compatibility promise. It is the seam that lets a
 * caller swap the traversal strategy without touching any visitor — see `GNode.accept(visitCoordinator, data)`.
 * `VisitCoordinator.default` is the document-order strategy that every other `accept` overload uses.
 *
 * An implementation is not required to traverse a subtree from within the [Visit.visitChildren] call that asked for
 * it, which is why a visitor must use [Visit.afterChildren] for work that has to follow a subtree.
 */
@InternalGraphqlApi
public interface VisitCoordinator<in Data> {

	/** Traverses the subtree rooted at [node], visiting [node] itself with [data]. */
	public fun visit(node: GNode, data: Data)

	@InternalGraphqlApi
	public companion object
}
