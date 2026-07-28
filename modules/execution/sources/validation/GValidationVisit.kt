package io.fluidsonic.graphql

/**
 * The visit of a single node, handed to every hook of a [GValidationVisitor] so that a rule can influence how the
 * traversal continues.
 *
 * **Never store an instance.** It is meaningful only while the hook it was passed to is running, and using it later is
 * not detected. What holds and what does not:
 *
 * - Calling either function from a block registered with [afterChildren] fails with an [IllegalStateException]. The
 *   node has been left by then, so there is nothing left to influence.
 * - Calling either function from a *later* hook — through a visit the rule kept in a field, say — silently acts on
 *   whichever node is being dispatched at that moment, not on the node the visit came from. A stashed
 *   [skipChildren] therefore prunes an unrelated subtree, and no exception says so. Enforcing this needs a per-dispatch
 *   identity the traversal does not carry today.
 *
 * Only the two controls a validation rule needs are exposed. Everything else about how the document is traversed is
 * not part of the public API, which is what allows the traversal to keep changing after 1.0.
 */
public interface GValidationVisit {

	/**
	 * Registers [block] to run once the current node's children have been traversed for this visitor.
	 *
	 * This is the only way for a rule to do work that depends on the node's entire subtree having been seen: a hook
	 * returns long before the subtree has been traversed.
	 *
	 * [block] runs at most once, and only for the visitor that registered it. Registering multiple blocks for the same
	 * node is allowed; they run in registration order. It does **not** run when [skipChildren] was called for the same
	 * node, nor when validation was abandoned before the node was left — for instance because the error limit was
	 * reached. Registering a block and then calling [skipChildren] therefore drops it silently.
	 *
	 * Registering a block does not by itself cause the children to be traversed; they are traversed unless
	 * [skipChildren] says otherwise.
	 */
	public fun afterChildren(block: () -> Unit)

	/**
	 * Excludes the current node's children from this visitor's traversal, so that none of its hooks is called for any
	 * node of that subtree.
	 *
	 * Other rules validating the same document are unaffected and still see the subtree. Calling this repeatedly for
	 * the same node has no further effect.
	 */
	public fun skipChildren()
}

// One instance per hook call, but the [Visit] it wraps is one instance per visitor, reused for every node — which is
// why a retained `GValidationVisit` acts on the node currently being dispatched rather than failing.
/** Surfaces the internal [Visit] as the narrow public [GValidationVisit] a rule is allowed to use. */
internal class ValidationVisit(private val visit: Visit) : GValidationVisit {

	override fun afterChildren(block: () -> Unit) = visit.afterChildren(block)

	override fun skipChildren() = visit.skipChildren()
}
