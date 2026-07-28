package io.fluidsonic.graphql

/**
 * A visitor's handle on the traversal of the one node it is currently being called for.
 *
 * This is library-internal ([InternalGraphqlApi]) and carries no compatibility promise.
 *
 * A [Visit] is valid only for the duration of the [Visitor.onNode] call it was passed to, and must therefore never be
 * stored beyond that call. Every function throws [IllegalStateException] when called outside it — in particular from
 * within an [afterChildren] block, by which time the visit of the node has finished. The properties do not throw:
 * outside the call they report the state of no node being visited, which makes [hasVisitedChildren] `false` even for a
 * node whose children were traversed.
 *
 * The node's children are traversed whether or not the visitor asks for it: not calling anything here is equivalent
 * to calling [visitChildren]. The methods exist to suppress that descent ([skipChildren]), to end this visitor's
 * traversal outright ([abort]), to hand the subtree data other than the node's own ([Visitor.visitChildren]), and to
 * defer work until the subtree has been traversed ([afterChildren]).
 *
 * In a traversal of several visitors — see `parallelize` — each visitor gets its own [Visit] per node, and skipping
 * or aborting affects only the visitor that asked for it.
 */
@InternalGraphqlApi
public interface Visit {

	/**
	 * Whether [visitChildren] has been called for the current node. False after [skipChildren] and after [abort], and
	 * false wherever no node is being visited — from within an [afterChildren] block in particular, whose node's
	 * children were traversed.
	 */
	public val hasVisitedChildren: Boolean

	/** Whether [abort] has been called; once true it stays true for the rest of the traversal. */
	public val isAborting: Boolean

	/** Whether the current node's children will be withheld from this visitor, be it by [skipChildren] or [abort]. */
	public val isSkippingChildren: Boolean

	/**
	 * Ends this visitor's traversal: it sees no further node, and no [afterChildren] block of its still-open nodes
	 * runs.
	 *
	 * Calling this more than once has no further effect. It supersedes an earlier [skipChildren] on the same node,
	 * and in a traversal of several visitors it does not hold the remaining ones back.
	 */
	public fun abort()

	/**
	 * Registers [block] to run once this visitor leaves the current node, after that node's children have been
	 * traversed for it.
	 *
	 * This replaces writing code after [visitChildren]: a coordinator may traverse the children iteratively rather
	 * than inside the [visitChildren] call, in which case that call returns before the subtree has been visited and
	 * only a block registered here still runs afterwards.
	 *
	 * [block] runs at most once, and only for the visitor that registered it. Registering multiple blocks for the
	 * same node is allowed; they run in registration order, and across the visitors of a parallel traversal in
	 * visiting order — so a visitor's blocks run before those of every visitor that saw the node later.
	 *
	 * Registering a block does not by itself cause the children to be traversed. This [Visit] must not be used from
	 * within [block]: the visit of the node has finished by then, so every function of it fails and its properties
	 * report as though no node were being visited.
	 *
	 * The block does **not** run when this visitor skipped *that* node's children, nor when this visitor has aborted
	 * by the time the node is left. Skipping ends this visitor's business with the node there and then, even though
	 * the traversal goes on to leave the node on behalf of the visitors still descending — and it is per node, so
	 * this visitor's blocks for that node's ancestors are unaffected. Both mirror `visitInParallel`, which emits no
	 * `leave` for a visitor that skipped a node's children, nor for one that broke out of the traversal. A block
	 * likewise does not run if the traversal is abandoned rather than completed — once every visitor has aborted, or
	 * an exception unwinds it.
	 *
	 * Registering a block and then calling [skipChildren] therefore drops it silently.
	 *
	 * This is therefore the wrong channel for cleanup that has to happen whatever the traversal does — restoring state
	 * the caller owns, releasing a resource — because the cases above are exactly the ones in which such cleanup
	 * matters most. A coordinator that lends out state per node restores it itself instead; see
	 * [VisitCoordinator.defaultContextualized].
	 */
	public fun afterChildren(block: () -> Unit)

	/**
	 * Withholds the current node's children — and its whole subtree — from this visitor, which also ends its business
	 * with the node itself: no [afterChildren] block registered for it runs.
	 *
	 * Calling this more than once, or after [abort], has no further effect. It throws [IllegalStateException] after
	 * [visitChildren] for the same node. In a traversal of several visitors the subtree is still traversed for those
	 * that did not skip it.
	 */
	public fun skipChildren()

	/**
	 * Traverses the current node's children, passing them the data this node was visited with.
	 *
	 * Calling this is never necessary — the children are traversed anyway — and it does not traverse them here and
	 * now: a coordinator may descend iteratively, so this returns before the subtree has been visited. Use
	 * [afterChildren] for anything that has to follow the subtree.
	 *
	 * Throws [IllegalStateException] when called twice for the same node. Has no effect after [skipChildren] or
	 * [abort].
	 *
	 * A contextualizing coordinator advances only the [VisitorContext] the traversal was started with. A subtree handed
	 * a *different* context through [Visitor.visitChildren] therefore gets one that is never advanced at all — every
	 * `related…` property of it keeps the value it was handed over with for that whole subtree — so replace the data of
	 * a contextualized traversal only with something that is not meant to track the traversal.
	 */
	public fun visitChildren()

	/**
	 * [visitChildren] with the subtree's data replaced, without a static guarantee that [data] has the type the
	 * visitor expects. Call [Visitor.visitChildren], which supplies that guarantee, instead.
	 */
	@Suppress("FunctionName")
	public fun __unsafeVisitChildren(data: Any?) // FIXME How to make this generic with type projection issues in the Visitor?
}
