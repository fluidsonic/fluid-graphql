package io.fluidsonic.graphql

/**
 * Where the node being visited sits in its document and in its schema: the enclosing node, and the definitions,
 * types and selection sets in scope for it.
 *
 * This is library-internal ([InternalGraphqlApi]) and carries no compatibility promise. It is used as a visitor's
 * `Data`, and is `open` so a caller can carry its own state alongside — the validation rules do exactly that.
 *
 * **The `related…` properties only advance under a contextualizing traversal** — one set up with `contextualize`, with
 * `parallelizeContextualized` or with a contextualizing [VisitCoordinator]. A visitor handed a raw `VisitorContext` as
 * its data reads a context that never moves off its initial state, and nothing reports that: the properties are simply
 * wrong for every node but the first.
 *
 * Every `related…` property is `null` both where it does not apply to the current node and where the document does
 * not resolve against the schema — an unknown field, an undefined fragment, an unresolvable type reference. A
 * visitor must treat them as absent rather than impossible, which matters most for validation rules, whose whole
 * purpose is to run on documents that do not resolve.
 */
@InternalGraphqlApi
public open class VisitorContext(
	public val document: GDocument,
	public val schema: GSchema,
	private val fieldDefinition: (name: String, parentType: GNamedType) -> GFieldDefinition? =
		{ name, parentType -> (parentType as? GNode.WithFieldDefinitions)?.fieldDefinition(name) },
) {

	// All traversal state lives in one holder so that [leave] can restore it by reassigning a single reference.
	// It used to save and restore each field individually, and `relatedSelectionSet` was left out of both lists —
	// it leaked out of the first selection set visited and every later sibling saw it as its parent.
	//
	private var state: State = State()

	// The state of every node the traversal has entered but not yet left, outermost first. It lives on the heap so
	// that a traversal can be arbitrarily deep without holding one stack frame per level.
	private val stateStack = mutableListOf<State>()

	/** The node containing the one being visited, or `null` while that is the node the traversal started at. */
	public val parentNode: GNode? get() = state.parentNode

	public val relatedArgumentDefinition: GArgumentDefinition? get() = state.relatedArgumentDefinition
	public val relatedDirective: GDirective? get() = state.relatedDirective
	public val relatedDirectiveDefinition: GDirectiveDefinition? get() = state.relatedDirectiveDefinition
	public val relatedFieldDefinition: GFieldDefinition? get() = state.relatedFieldDefinition
	public val relatedFieldSelection: GFieldSelection? get() = state.relatedFieldSelection
	public val relatedFragmentDefinition: GFragmentDefinition? get() = state.relatedFragmentDefinition
	public val relatedOperationDefinition: GOperationDefinition? get() = state.relatedOperationDefinition

	/** The selection set enclosing [relatedSelectionSet], or `null` at an operation's or fragment's top level. */
	public val relatedParentSelectionSet: GSelectionSet? get() = state.relatedParentSelectionSet

	/**
	 * The type that declares whatever the node being visited names: the composite type a selection set selects on,
	 * or the input object type an object-value field belongs to. This is the type a field or argument is looked up in,
	 * as opposed to [relatedType], which is the type of the node itself.
	 */
	public val relatedParentType: GType? get() = state.relatedParentType

	public val relatedSelection: GSelection? get() = state.relatedSelection

	/** The innermost selection set containing the node being visited, which is that node itself while it is a set. */
	public val relatedSelectionSet: GSelectionSet? get() = state.relatedSelectionSet

	/**
	 * The type of the node being visited: a field selection's field type, an argument's or variable's declared type,
	 * a fragment's type condition, a named type itself. `null` for a node that has no type of its own, such as a
	 * selection set or a directive.
	 */
	public val relatedType: GType? get() = state.relatedType

	/**
	 * Advances the context to [node], which must be a child of the node last entered, or the root if none was.
	 *
	 * Every [enter] must be paired with a [leave], which restores the state of the enclosing node.
	 */
	internal fun enter(node: GNode) {
		val previousState = state
		stateStack += previousState

		// Everything the three `apply…` calls below read is still the enclosing node's state until that field is
		// assigned, which is what lets them derive the new state from the old one.
		val state = previousState.copy(parentNode = previousState.visitingNode, visitingNode = node)
		this.state = state

		applyTypeState(state, node)
		applyDirectiveState(state, node)
		applySelectionState(state, node)
	}

	/** Restores the state of the node enclosing the one last entered. Must be paired with an [enter]. */
	internal fun leave() {
		check(stateStack.isNotEmpty()) { "Cannot leave a node that was never entered." }

		state = stateStack.removeAt(stateStack.size - 1)
	}

	// The three `apply…` functions below are one dispatch over every node type that contributes state, split over
	// three disjoint sets of node types so that no single `when` grows unreadable. Since the sets are disjoint, at
	// most one of the three matches a given node and their order does not matter.
	private fun applyTypeState(state: State, node: GNode) {
		when (node) {
			is GArgument -> {
				val underlyingRelatedType = state.relatedType?.underlyingNamedType

				state.relatedArgumentDefinition = when {
					state.parentNode is GDirective -> state.relatedDirectiveDefinition?.argumentDefinition(node.name)
					underlyingRelatedType is GInputObjectType -> underlyingRelatedType.argumentDefinition(node.name)
					state.parentNode is GFieldSelection -> state.relatedFieldDefinition?.argumentDefinition(node.name)
					else -> null
				}
				state.relatedParentType = when {
					state.parentNode is GDirective -> null
					underlyingRelatedType is GInputObjectType -> underlyingRelatedType
					state.parentNode is GFieldSelection -> state.relatedParentType
					else -> state.relatedType
				}
				state.relatedType = state.relatedArgumentDefinition?.let { schema.resolveType(it.type) }
			}

			is GArgumentDefinition -> {
				state.relatedArgumentDefinition = node
				state.relatedParentType = state.relatedType
				state.relatedType = schema.resolveType(node.type)
			}

			// Mirrors graphql-js `TypeInfo.enterList`: a list literal's entries sit at the list's *item* type, and a
			// list literal at a position that is not a list keeps that position's own type — execution coerces a
			// single value into a one-element list, so `booleanArg: [$b]` at a `Boolean` argument is legal.
			//
			// The argument definition and the parent type are dropped because neither survives the step down, exactly
			// as upstream pushes `undefined` onto its default-value stack for every list it enters: §5.8.5 defines
			// `hasLocationDefaultValue` for an Argument or ObjectField location only, so an argument's default must
			// not relax a list entry, and a OneOf input object's non-null requirement likewise applies to its
			// ObjectField rather than to an entry of a list that field holds.
			// https://spec.graphql.org/draft/#IsVariableUsageAllowed()
			// https://spec.graphql.org/draft/#IsNonNullPosition()
			is GListValue -> {
				state.relatedArgumentDefinition = null
				state.relatedParentType = null
				state.relatedType = (state.relatedType?.nullableType as? GListType)?.elementType ?: state.relatedType
			}

			is GFieldDefinition -> {
				state.relatedFieldDefinition = node
				state.relatedType = node.type.let { schema.resolveType(it) }
			}

			is GNamedType -> {
				state.relatedParentType = null
				state.relatedType = node
			}

			is GVariableDefinition ->
				state.relatedType = schema.resolveType(node.type)

			else ->
				Unit
		}
	}

	private fun applyDirectiveState(state: State, node: GNode) {
		when (node) {
			is GDirective -> {
				state.relatedDirective = node
				state.relatedDirectiveDefinition = schema.directiveDefinition(node.name)
				state.relatedType = null
			}

			is GDirectiveDefinition ->
				state.relatedDirectiveDefinition = node

			else ->
				Unit
		}
	}

	private fun applySelectionState(state: State, node: GNode) {
		when (node) {
			is GFieldSelection -> {
				state.relatedFieldDefinition = (state.relatedParentType as? GNamedType)?.let { fieldDefinition(node.name, it) }
				state.relatedFieldSelection = node
				state.relatedSelection = node
				state.relatedType = state.relatedFieldDefinition
					?.type
					?.let { schema.resolveType(it) }
			}

			is GFragmentDefinition -> {
				state.relatedFragmentDefinition = node
				state.relatedType = schema.resolveType(node.typeCondition)
				state.relatedParentType = state.relatedType
			}

			is GFragmentSelection -> {
				state.relatedFragmentDefinition = document.fragment(node.name)
				state.relatedSelection = node
				state.relatedType = state.relatedFragmentDefinition?.let { schema.resolveType(it.typeCondition) }
			}

			is GInlineFragmentSelection -> {
				state.relatedFragmentDefinition = null
				state.relatedSelection = node
				state.relatedType = when (val typeCondition = node.typeCondition) {
					null -> state.relatedParentType
					else -> schema.resolveType(typeCondition)
				}
			}

			is GOperationDefinition -> {
				state.relatedOperationDefinition = node
				state.relatedType = schema.rootTypeForOperationType(node.type)
			}

			is GSelectionSet -> {
				state.relatedParentType = state.relatedType?.underlyingNamedType
				state.relatedParentSelectionSet = state.relatedSelectionSet
				state.relatedSelectionSet = node
				state.relatedType = null
			}

			else ->
				Unit
		}
	}

	/**
	 * The traversal state for one node.
	 *
	 * Every mutable field of the context lives here so that entering a node is a [copy] and leaving it is a single
	 * reassignment. Adding a field here therefore cannot go on to be forgotten by a restore.
	 */
	private data class State(
		var parentNode: GNode? = null,
		var relatedArgumentDefinition: GArgumentDefinition? = null,
		var relatedDirective: GDirective? = null,
		var relatedDirectiveDefinition: GDirectiveDefinition? = null,
		var relatedFieldDefinition: GFieldDefinition? = null,
		var relatedFieldSelection: GFieldSelection? = null,
		var relatedFragmentDefinition: GFragmentDefinition? = null,
		var relatedOperationDefinition: GOperationDefinition? = null,
		var relatedParentSelectionSet: GSelectionSet? = null,
		var relatedParentType: GType? = null,
		var relatedSelection: GSelection? = null,
		var relatedSelectionSet: GSelectionSet? = null,
		var relatedType: GType? = null,
		var visitingNode: GNode? = null,
	)
}
