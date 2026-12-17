package io.fluidsonic.graphql

/**
 * A named GraphQL fragment definition (`fragment Foo on Bar { ... }`).
 *
 * Referenced from operations via [GFragmentSelection]. The [typeCondition] constrains the
 * object types on which this fragment can be applied.
 *
 * A fragment may carry a description — the draft's `FragmentDefinition` production opens with an optional
 * `Description`.
 */
// https://spec.graphql.org/draft/#FragmentDefinition
public class GFragmentDefinition(
	name: GName,
	public val typeCondition: GNamedTypeRef,
	public val selectionSet: GSelectionSet,
	override val variableDefinitions: List<GVariableDefinition> = emptyList(),
	override val directives: List<GDirective> = emptyList(),
	description: GStringValue? = null,
	origin: GDocumentPosition? = null,
	extensions: GNodeExtensionSet<GFragmentDefinition> = GNodeExtensionSet.empty(),
) : GExecutableDefinition(
	extensions = extensions,
	origin = origin,
),
	GNode.WithDirectives,
	GNode.WithName,
	GNode.WithOptionalDescription,
	GNode.WithVariableDefinitions {

	override val descriptionNode: GStringValue? = description
	override val nameNode: GName = name

	public constructor(
		name: String,
		typeCondition: GNamedTypeRef,
		selectionSet: GSelectionSet,
		variableDefinitions: List<GVariableDefinition> = emptyList(),
		directives: List<GDirective> = emptyList(),
		description: String? = null,
		extensions: GNodeExtensionSet<GFragmentDefinition> = GNodeExtensionSet.empty(),
	) : this(
		name = GName(name),
		typeCondition = typeCondition,
		selectionSet = selectionSet,
		variableDefinitions = variableDefinitions,
		directives = directives,
		description = description?.let(::GStringValue),
		extensions = extensions,
	)

	override fun equalsNode(other: GNode, includingOrigin: Boolean): Boolean = this === other ||
		(
			other is GFragmentDefinition &&
				descriptionNode.equalsNode(other.descriptionNode, includingOrigin = includingOrigin) &&
				directives.equalsNode(other.directives, includingOrigin = includingOrigin) &&
				nameNode.equalsNode(other.nameNode, includingOrigin = includingOrigin) &&
				selectionSet.equalsNode(other.selectionSet, includingOrigin = includingOrigin) &&
				typeCondition.equalsNode(other.typeCondition, includingOrigin = includingOrigin) &&
				variableDefinitions.equalsNode(other.variableDefinitions, includingOrigin = includingOrigin) &&
				(!includingOrigin || origin == other.origin)
			)

	public companion object
}
