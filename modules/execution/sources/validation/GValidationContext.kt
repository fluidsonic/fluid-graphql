package io.fluidsonic.graphql

/**
 * Everything a [GValidationRule] may learn about the document being validated, and the only way for it to report a
 * violation.
 *
 * A rule receives one instance for the whole validation. The `related…` properties and [parentNode] describe the node
 * currently being visited and therefore change with every hook call — reading them from a block registered with
 * [GValidationVisit.afterChildren], or storing them for later, yields whatever node the traversal has reached by then.
 * Capture what is needed while the hook runs.
 *
 * Every `related…` property is `null` when it does not apply to the current node or cannot be resolved against the
 * schema — a field selected on a type that has no such field has no `relatedFieldDefinition`, and so on. A rule that
 * cannot resolve what it needs must report nothing: the rule that owns that error reports it instead, which is what
 * keeps one mistake from producing a cascade of errors.
 */
public class GValidationContext internal constructor(private val context: ValidationContext) {

	/** The document being validated. */
	public val document: GDocument get() = context.document

	/** The node enclosing the node currently being visited, or `null` while the document itself is visited. */
	public val parentNode: GNode? get() = context.parentNode

	/** The definition of the argument the current node belongs to, or `null`. */
	public val relatedArgumentDefinition: GArgumentDefinition? get() = context.relatedArgumentDefinition

	/** The definition of the directive the current node belongs to, or `null`. */
	public val relatedDirectiveDefinition: GDirectiveDefinition? get() = context.relatedDirectiveDefinition

	/** The definition of the field the current node belongs to, or `null`. */
	public val relatedFieldDefinition: GFieldDefinition? get() = context.relatedFieldDefinition

	/** The field selection the current node belongs to, or `null`. */
	public val relatedFieldSelection: GFieldSelection? get() = context.relatedFieldSelection

	/**
	 * The fragment definition the current node belongs to, or `null`.
	 *
	 * For a fragment spread this is the definition the spread refers to, which is `null` if the document does not
	 * define it.
	 */
	public val relatedFragmentDefinition: GFragmentDefinition? get() = context.relatedFragmentDefinition

	/** The type the current node's [relatedType] is a member of, or `null`. */
	public val relatedParentType: GType? get() = context.relatedParentType

	/** The type of the current node as resolved against the schema, or `null`. */
	public val relatedType: GType? get() = context.relatedType

	/** The schema the document is validated against. */
	public val schema: GSchema get() = context.schema

	/**
	 * Reports [error] as a violation.
	 *
	 * The reported error is always a request error, because a document that fails validation is never executed.
	 *
	 * Once the error limit has been reached this abandons validation instead of returning, so a rule must not rely on
	 * code that follows a call to this function running at all.
	 */
	public fun reportError(error: GError): Unit = context.reportError(error)

	/**
	 * Reports a violation described by [message] and located at [nodes].
	 *
	 * The first of [nodes] provides the error's primary location; the rest are reported as related locations. Pass an
	 * empty list for a violation that cannot be pinned to a place in the document.
	 *
	 * The reported error is always a request error, because a document that fails validation is never executed.
	 *
	 * Once the error limit has been reached this abandons validation instead of returning, so a rule must not rely on
	 * code that follows a call to this function running at all.
	 */
	public fun reportError(message: String, nodes: List<GNode> = emptyList()): Unit = context.reportError(message = message, nodes = nodes)
}
