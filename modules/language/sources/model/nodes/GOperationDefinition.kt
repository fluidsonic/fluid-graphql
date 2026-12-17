package io.fluidsonic.graphql

/**
 * A top-level GraphQL operation definition (`query`, `mutation`, or `subscription`).
 *
 * The [name] is optional for anonymous operations. Variable definitions declare the variables
 * the operation accepts; directives may apply `@skip` / `@include` or custom directives.
 *
 * An operation may carry a description — the draft's `OperationDefinition` production opens with an optional
 * `Description`. Query shorthand cannot: it has no keyword for a description to precede, so writing one is a
 * syntax error rather than a description of the shorthand.
 */
// https://spec.graphql.org/draft/#OperationDefinition
// https://spec.graphql.org/draft/#sec-Language.Operations
public class GOperationDefinition(
	public val type: GOperationType,
	name: GName? = null,
	public val selectionSet: GSelectionSet,
	override val variableDefinitions: List<GVariableDefinition> = emptyList(),
	override val directives: List<GDirective> = emptyList(),
	description: GStringValue? = null,
	origin: GDocumentPosition? = null,
	extensions: GNodeExtensionSet<GOperationDefinition> = GNodeExtensionSet.empty(),
) : GExecutableDefinition(
	extensions = extensions,
	origin = origin,
),
	GNode.WithDirectives,
	GNode.WithOptionalDescription,
	GNode.WithOptionalName,
	GNode.WithVariableDefinitions {

	override val descriptionNode: GStringValue? = description
	override val nameNode: GName? = name

	public constructor(
		type: GOperationType,
		name: String? = null,
		selectionSet: GSelectionSet,
		variableDefinitions: List<GVariableDefinition> = emptyList(),
		directives: List<GDirective> = emptyList(),
		description: String? = null,
		extensions: GNodeExtensionSet<GOperationDefinition> = GNodeExtensionSet.empty(),
	) : this(
		type = type,
		name = name?.let(::GName),
		selectionSet = selectionSet,
		variableDefinitions = variableDefinitions,
		directives = directives,
		description = description?.let(::GStringValue),
		extensions = extensions,
	)

	override fun equalsNode(other: GNode, includingOrigin: Boolean): Boolean = this === other ||
		(
			other is GOperationDefinition &&
				descriptionNode.equalsNode(other.descriptionNode, includingOrigin = includingOrigin) &&
				directives.equalsNode(other.directives, includingOrigin = includingOrigin) &&
				nameNode.equalsNode(other.nameNode, includingOrigin = includingOrigin) &&
				selectionSet.equalsNode(other.selectionSet, includingOrigin = includingOrigin) &&
				type == other.type &&
				variableDefinitions.equalsNode(other.variableDefinitions, includingOrigin = includingOrigin) &&
				(!includingOrigin || origin == other.origin)
			)

	public companion object
}
