package io.fluidsonic.graphql

/**
 * A cursor over a [GNode] tree, for code that has to pull nodes at its own pace rather than be called back by a
 * [Visitor].
 *
 * This is library-internal ([InternalGraphqlApi]) and carries no compatibility promise. Obtain one with `GNode.walk()`.
 *
 * A walker is positioned on a node — [child] — within that node's parent — [parent]. It starts on the root, whose
 * [parent] is `null`, and moves by [descend] into the current node's children, [nextChild] along them, and [ascend]
 * back out. Nesting is bounded only by the heap, so a walker can descend arbitrarily deep.
 */
// Children must be traversed in the order they would occur in a proper GraphQL document.
@InternalGraphqlApi
public interface NodeWalker {

	/**
	 * The node the walker is currently positioned on, or `null` right after a [descend] and once [nextChild] has run
	 * out of children.
	 */
	public val child: GNode?

	/** The node whose children the walker is currently positioned among, or `null` while it is on the root. */
	public val parent: GNode?

	/**
	 * Leaves the current node's parent, restoring the position held before the matching [descend].
	 *
	 * @return `false` if the walker is on the root and there is nothing to ascend to, leaving the position unchanged.
	 */
	public fun ascend(): Boolean

	/**
	 * Descends into [child]'s children, leaving [child] `null` until the first [nextChild].
	 *
	 * @return `false` if [child] has no children, leaving the position unchanged.
	 */
	public fun descend(): Boolean

	/**
	 * Advances to the next child of [parent] and returns it, or `null` once they are exhausted — and always `null`
	 * while the walker is on the root, since [descend] has to come first.
	 */
	public fun nextChild(): GNode?
}
