package io.fluidsonic.graphql

private class DefaultVisitCoordinator<in Data>(
	private val visitor: Visitor<Data>,
	private val enter: (node: GNode, data: Data) -> Unit,
	private val leave: (data: Data) -> Unit,
) : VisitCoordinator<Data> {

	override fun visit(node: GNode, data: Data) = DefaultVisit(root = node, data = data, visitor = visitor, enter = enter, leave = leave).run()
}

/**
 * Runs [visitor] over the subtree rooted at `root`, one node at a time in document order.
 *
 * The traversal is iterative: [run] loops over an explicit stack of [Frame]s rather than descending by recursing
 * through the visitor. A level of nesting therefore costs one heap frame instead of several call stack frames, which
 * is what keeps the recursive-descent parser — rather than the traversal — the binding limit on how deeply a document
 * may nest. It is also why work that must happen after a node's subtree has to be registered with
 * [Visit.afterChildren]: [Visit.visitChildren] returns long before the subtree has been traversed.
 */
private class DefaultVisit<Data>(
	root: GNode,
	private val data: Data,
	private val visitor: Visitor<Data>,
	private val enter: (node: GNode, data: Data) -> Unit,
	private val leave: (data: Data) -> Unit,
) : Visit {

	private val frames = mutableListOf<Frame<Data>>()
	private var isAborted = false

	// How the visitor used this [Visit] for the node currently being dispatched. Everything that outlives one dispatch
	// — whether the visitor has aborted, whose children it skipped — lives in [isAborted] and in [Frame].
	//
	// The state is [State.idle] whenever no dispatch is in progress, which is what lets every method below reject a
	// [Visit] used outside the `onNode` it was handed to. It also means the node being dispatched is always the top
	// frame, so that is where these methods read and write per-node state.
	private var state = State.idle
	private val walker = root.walk()

	fun run() {
		try {
			// The root never arrives through the child loop below — `DefaultNodeWalker` starts with `child = root`.
			push(node = checkNotNull(walker.child) { "Walker inconsistency." }, data = data)

			while (!isAborted && frames.isNotEmpty()) {
				step()
			}
		} finally {
			// Every node entered must be left even when the traversal is abandoned — the visitor aborted, or an exception
			// unwound it — or `enter` and `leave` stop pairing up and a context the caller reuses stays advanced to
			// wherever the traversal stopped. This is a deliberate divergence from graphql-js, whose `TypeInfo` is left
			// advanced at the abort point and never unwound; see the divergence register in the README.
			//
			// Blocks registered with `afterChildren` are dropped here on purpose, exactly as they are for a node whose
			// children the visitor skipped: the traversal did not complete. Keeping the two on separate channels is what
			// lets both promises hold at once — a contract `ParallelVisit` keeps the very same way.
			while (frames.isNotEmpty()) {
				frames.removeAt(frames.size - 1)

				leave(data)
			}
		}
	}

	/** Advances the traversal by one node. */
	private fun step() {
		val frame = frames.last()

		if (!frame.hasDescended) {
			if (!frame.isSkippingChildren && walker.descend()) {
				frame.hasDescended = true
			} else {
				pop()
			}

			return
		}

		val child = walker.nextChild()
		if (child !== null) {
			push(node = child, data = frame.data)
		} else {
			walker.ascend()
			pop()
		}
	}

	private fun push(node: GNode, data: Data) {
		enter(node, this.data)

		frames += Frame(data = data)

		state = State.beforeVisitingChildren

		try {
			visitor.onNode(node = node, data = data, visit = this)
		} finally {
			state = State.idle
		}
	}

	private fun pop() {
		val frame = frames.removeAt(frames.size - 1)

		// In a `finally`, because the frame is off the stack by now: a block that throws would otherwise leave this one
		// node entered and never left, and `run`'s own unwind can only reach the ancestors still on the stack.
		try {
			// A node whose children the visitor skipped is not left by it at all: skipping ends the visitor's business
			// with the node there and then. Mirrors `ParallelVisit`, which runs no block for such a node either.
			if (!frame.isSkippingChildren) {
				frame.afterChildren.forEach { block -> block() }
			}
		} finally {
			// After the blocks, so that each of them still sees the state `enter` established for this very node.
			leave(data)
		}
	}

	override fun abort() {
		check(state !== State.idle) { ".abort() cannot be called here." }

		if (isAborting) {
			return
		}

		state = State.aborted
		isAborted = true
	}

	override fun afterChildren(block: () -> Unit) {
		check(state !== State.idle) { ".afterChildren() cannot be called here." }

		frames.last().afterChildren += block
	}

	override val hasVisitedChildren
		get() = state === State.afterVisitingChildren

	override val isAborting
		get() = isAborted

	override val isSkippingChildren
		get() = isAborting || state === State.skippingChildren

	override fun skipChildren() {
		check(state !== State.idle) { ".skipChildren() cannot be called here." }
		check(state !== State.afterVisitingChildren) { ".skipChildren() cannot be called after .visitChildren() for the same node." }

		if (state === State.aborted || state === State.skippingChildren) {
			return
		}

		state = State.skippingChildren

		frames.last().isSkippingChildren = true
	}

	override fun visitChildren() = visitChildren(data = frames.last().data)

	private fun visitChildren(data: Data) {
		check(state !== State.idle) { ".visitChildren() cannot be called here." }
		check(state !== State.afterVisitingChildren) { "Cannot call .visitChildren() multiple times for the same node." }

		if (state === State.aborted || state === State.skippingChildren) {
			return
		}

		state = State.afterVisitingChildren

		// Descending is what the loop does anyway. All this contributes is the data the subtree is visited with, and
		// the record that the visitor asked for the descent, which `hasVisitedChildren` reports.
		frames.last().data = data
	}

	@Suppress("UNCHECKED_CAST")
	override fun __unsafeVisitChildren(data: Any?) = visitChildren(data = data as Data)

	/** The traversal state of one node that must outlive the visitor's call for it. */
	private class Frame<Data>(
		/** The data the visitor is given for this node, and passes on to its children unless it replaces it. */
		var data: Data,
	) {

		val afterChildren = mutableListOf<() -> Unit>()
		var hasDescended = false
		var isSkippingChildren = false
	}

	private enum class State {

		aborted,
		afterVisitingChildren,
		beforeVisitingChildren,
		idle,
		skippingChildren,
	}
}

/**
 * Returns a coordinator that hands [visitor] every node of the traversed subtree in document order, parents before
 * children. This is the strategy `GNode.accept(visitor, data)` uses.
 */
@InternalGraphqlApi
public fun <Data> VisitCoordinator.Companion.default(visitor: Visitor<Data>): VisitCoordinator<Data> =
	DefaultVisitCoordinator(visitor = visitor, enter = { _, _ -> }, leave = {})

/**
 * Like [default], but advances the [VisitorContext] exactly once per node — before [visitor] sees that node, and
 * restores it only after that node's entire subtree has been traversed.
 *
 * The context advanced is the one the traversal was started with, never whatever [visitor] substitutes for a subtree
 * through [Visitor.visitChildren]: a substituted context is passed down as it is and never advanced. See
 * [Visit.visitChildren].
 *
 * Advancing the context is the coordinator's job rather than a contextualizing [Visitor] wrapped around [default], for
 * the same reason [parallelizeContextualized] is not a composition either: the coordinator drives the traversal itself,
 * so a wrapper cannot restore the context at the right moment. Its [Visit.visitChildren] returns long before the subtree
 * has been traversed, and the [Visit.afterChildren] block it would have to restore from is dropped whenever the
 * traversal is abandoned — which is precisely when a reused context most needs restoring.
 */
internal fun <Context : VisitorContext> VisitCoordinator.Companion.defaultContextualized(visitor: Visitor<Context>): VisitCoordinator<Context> =
	DefaultVisitCoordinator(visitor = visitor, enter = { node, context -> context.enter(node) }, leave = { context -> context.leave() })
