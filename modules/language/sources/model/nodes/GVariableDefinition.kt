package io.fluidsonic.graphql

/**
 * Declares a variable in a GraphQL operation (`$name: Type = defaultValue`).
 *
 * Use [GNode.WithDefaultValue.isRequired] to check whether a value must be supplied at runtime.
 *
 * A variable definition may carry a description — the draft's `VariableDefinition` production opens with an
 * optional `Description`.
 */
// https://spec.graphql.org/draft/#VariableDefinition
public class GVariableDefinition(
	name: GName,
	override val type: GTypeRef,
	override val defaultValue: GValue? = null,
	override val directives: List<GDirective> = emptyList(),
	description: GStringValue? = null,
	origin: GDocumentPosition? = null,
	extensions: GNodeExtensionSet<GVariableDefinition> = GNodeExtensionSet.empty(),
) : GNode(
	extensions = extensions,
	origin = origin,
),
	GNode.WithDefaultValue,
	GNode.WithDirectives,
	GNode.WithName,
	GNode.WithOptionalDescription {

	override val descriptionNode: GStringValue? = description
	override val nameNode: GName = name

	public constructor(
		name: String,
		type: GTypeRef,
		defaultValue: GValue? = null,
		directives: List<GDirective> = emptyList(),
		description: String? = null,
		extensions: GNodeExtensionSet<GVariableDefinition> = GNodeExtensionSet.empty(),
	) : this(
		name = GName(name),
		type = type,
		defaultValue = defaultValue,
		directives = directives,
		description = description?.let(::GStringValue),
		extensions = extensions,
	)

	override fun equalsNode(other: GNode, includingOrigin: Boolean): Boolean = this === other ||
		(
			other is GVariableDefinition &&
				defaultValue.equalsNode(other.defaultValue, includingOrigin = includingOrigin) &&
				descriptionNode.equalsNode(other.descriptionNode, includingOrigin = includingOrigin) &&
				directives.equalsNode(other.directives, includingOrigin = includingOrigin) &&
				nameNode.equalsNode(other.nameNode, includingOrigin = includingOrigin) &&
				type.equalsNode(other.type, includingOrigin = includingOrigin) &&
				(!includingOrigin || origin == other.origin)
			)

	public companion object
}
