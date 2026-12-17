package io.fluidsonic.graphql

/** A GraphQL variable reference (`$name`) within a value position. */
// https://spec.graphql.org/draft/#Variable
public class GVariableRef(name: GName, origin: GDocumentPosition? = null, extensions: GNodeExtensionSet<GVariableRef> = GNodeExtensionSet.empty()) :
	GValue(
		extensions = extensions,
		origin = origin,
	) {

	public val name: String get() = nameNode.value
	public val nameNode: GName = name

	override val kind: Kind get() = Kind.VARIABLE

	public constructor(
		name: String,
		extensions: GNodeExtensionSet<GVariableRef> = GNodeExtensionSet.empty(),
	) : this(
		name = GName(name),
		extensions = extensions,
	)

	override fun equals(other: Any?): Boolean = this === other || (other is GVariableRef && name == other.name)

	override fun equalsNode(other: GNode, includingOrigin: Boolean): Boolean = this === other ||
		(
			other is GVariableRef &&
				nameNode.equalsNode(other.nameNode, includingOrigin = includingOrigin) &&
				(!includingOrigin || origin == other.origin)
			)

	override fun hashCode(): Int = name.hashCode()

	/** Always throws: a variable has no value at the AST level, so unwrapping one is a programming error. */
	override fun unwrap(): Nothing = error("Cannot unwrap a GraphQL variable: $name")

	public companion object
}
