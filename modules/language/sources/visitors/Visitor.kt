package io.fluidsonic.graphql

/**
 * Visits the nodes of a [GNode] tree, receiving a value of type [Data] for each of them.
 *
 * This is library-internal ([InternalGraphqlApi]) and carries no compatibility promise. It is the shared traversal
 * machinery behind schema validation, query validation, printing and the DSL, and is `public` only because those
 * live in separately compiled modules that Kotlin's `internal` cannot span.
 *
 * A visitor does not drive the traversal — a [VisitCoordinator] does, and it decides the order in which nodes are
 * handed over. The [Visit] passed to each [onNode] call is how a visitor influences that traversal: children are
 * traversed automatically unless [Visit.skipChildren] is called, and work that must happen after a node's subtree
 * belongs in [Visit.afterChildren] rather than after a [Visit.visitChildren] call. [Data] flows down the tree
 * unchanged unless a node's visit replaces it for that subtree by passing a new value to [visitChildren].
 *
 * Three variants exist because the cost of exhaustiveness differs per use case, and a subclass should pick by how
 * many node types it cares about:
 *
 * - Subclass [Visitor] itself for a visitor that treats nodes uniformly and switches on the type itself, if at all.
 * - Subclass [Typed] when every node type needs distinct handling. Every callback is abstract, so a new [GNode]
 *   type is a compile error in each subclass rather than a silently unhandled node.
 * - Subclass [Hierarchical] when only a few node types or categories matter. Its callbacks default to progressively
 *   broader ones, so a subclass implements just the levels it cares about.
 */
// Every nested class below repeats `@InternalGraphqlApi` even though Kotlin already requires an opt-in to reach
// them through the outer class. The marker has BINARY retention and lands on one class file only, and
// binary-compatibility-validator matches `nonPublicMarkers` per class file — so without the repetition the nested
// types leak into the published API dump and freeze a surface that carries no compatibility promise.
// `checkApiDumpExcludesInternalApi` in the root build script guards this.
@InternalGraphqlApi
public abstract class Visitor<in Data> {

	/**
	 * Called once for each node of the tree being traversed, with the [data] in effect for [node] and a [visit] that
	 * is valid only for the duration of this call.
	 */
	public abstract fun onNode(node: GNode, data: Data, visit: Visit)

	@InternalGraphqlApi
	public companion object

	/**
	 * A [Typed] visitor whose per-type callbacks default to broader ones, bottoming out in the single abstract
	 * [onAny].
	 *
	 * A subclass overrides only the levels it cares about: a node type it does not override is routed to its
	 * category — value, selection, type, type reference, definition — and from there upwards. Overriding a category
	 * therefore catches every node type that routes through it, including node types added later.
	 *
	 * The routing is not the GraphQL type hierarchy in every case, and two divergences bite in practice:
	 * [GScalarType] routes to [onNamedType] rather than [onLeafType], so overriding [onLeafType] catches enums but
	 * not scalars; and the `…Definition` node types that are not type-system definitions — argument, enum-value,
	 * field, operation-type and variable definitions — route straight to [onAny] rather than through [onDefinition].
	 */
	@InternalGraphqlApi
	public abstract class Hierarchical<in Data> : Typed<Data>() {

		/** Called for every node whose type-specific callback was not overridden and whose route ends here. */
		protected abstract fun onAny(node: GNode, data: Data, visit: Visit)

		protected open fun onAbstractType(type: GAbstractType, data: Data, visit: Visit): Unit = onCompositeType(type, data, visit)
		protected open fun onCompositeType(type: GCompositeType, data: Data, visit: Visit): Unit = onNamedType(type, data, visit)
		protected open fun onDefinition(definition: GDefinition, data: Data, visit: Visit): Unit = onAny(definition, data, visit)
		protected open fun onExecutableDefinition(definition: GExecutableDefinition, data: Data, visit: Visit): Unit = onDefinition(definition, data, visit)
		protected open fun onLeafType(type: GLeafType, data: Data, visit: Visit): Unit = onNamedType(type, data, visit)
		protected open fun onNamedType(type: GNamedType, data: Data, visit: Visit): Unit = onType(type, data, visit)
		protected open fun onSelection(selection: GSelection, data: Data, visit: Visit): Unit = onAny(selection, data, visit)
		protected open fun onType(type: GType, data: Data, visit: Visit): Unit = onTypeSystemDefinition(type, data, visit)
		protected open fun onTypeExtension(extension: GTypeExtension, data: Data, visit: Visit): Unit = onTypeSystemExtension(extension, data, visit)
		protected open fun onTypeRef(ref: GTypeRef, data: Data, visit: Visit): Unit = onAny(ref, data, visit)
		protected open fun onTypeSystemDefinition(definition: GTypeSystemDefinition, data: Data, visit: Visit): Unit = onDefinition(definition, data, visit)
		protected open fun onTypeSystemExtension(extension: GTypeSystemExtension, data: Data, visit: Visit): Unit = onDefinition(extension, data, visit)
		protected open fun onValue(value: GValue, data: Data, visit: Visit): Unit = onAny(value, data, visit)

		override fun onArgument(argument: GArgument, data: Data, visit: Visit): Unit = onAny(argument, data, visit)
		override fun onArgumentDefinition(definition: GArgumentDefinition, data: Data, visit: Visit): Unit = onAny(definition, data, visit)
		override fun onBooleanValue(value: GBooleanValue, data: Data, visit: Visit): Unit = onValue(value, data, visit)
		override fun onDirective(directive: GDirective, data: Data, visit: Visit): Unit = onAny(directive, data, visit)
		override fun onDirectiveDefinition(definition: GDirectiveDefinition, data: Data, visit: Visit): Unit = onTypeSystemDefinition(definition, data, visit)
		override fun onDirectiveExtension(extension: GDirectiveExtension, data: Data, visit: Visit): Unit = onTypeSystemExtension(extension, data, visit)
		override fun onDocument(document: GDocument, data: Data, visit: Visit): Unit = onAny(document, data, visit)
		override fun onEnumType(type: GEnumType, data: Data, visit: Visit): Unit = onLeafType(type, data, visit)
		override fun onEnumTypeExtension(extension: GEnumTypeExtension, data: Data, visit: Visit): Unit = onTypeExtension(extension, data, visit)
		override fun onEnumValue(value: GEnumValue, data: Data, visit: Visit): Unit = onValue(value, data, visit)
		override fun onEnumValueDefinition(definition: GEnumValueDefinition, data: Data, visit: Visit): Unit = onAny(definition, data, visit)
		override fun onFieldDefinition(definition: GFieldDefinition, data: Data, visit: Visit): Unit = onAny(definition, data, visit)
		override fun onFieldSelection(selection: GFieldSelection, data: Data, visit: Visit): Unit = onSelection(selection, data, visit)
		override fun onFloatValue(value: GFloatValue, data: Data, visit: Visit): Unit = onValue(value, data, visit)
		override fun onFragmentDefinition(definition: GFragmentDefinition, data: Data, visit: Visit): Unit = onExecutableDefinition(definition, data, visit)
		override fun onFragmentSelection(selection: GFragmentSelection, data: Data, visit: Visit): Unit = onSelection(selection, data, visit)
		override fun onInlineFragmentSelection(selection: GInlineFragmentSelection, data: Data, visit: Visit): Unit = onSelection(selection, data, visit)
		override fun onInputObjectType(type: GInputObjectType, data: Data, visit: Visit): Unit = onNamedType(type, data, visit)
		override fun onInputObjectTypeExtension(extension: GInputObjectTypeExtension, data: Data, visit: Visit): Unit = onTypeExtension(extension, data, visit)
		override fun onIntValue(value: GIntValue, data: Data, visit: Visit): Unit = onValue(value, data, visit)
		override fun onInterfaceType(type: GInterfaceType, data: Data, visit: Visit): Unit = onAbstractType(type, data, visit)
		override fun onInterfaceTypeExtension(extension: GInterfaceTypeExtension, data: Data, visit: Visit): Unit = onTypeExtension(extension, data, visit)
		override fun onListTypeRef(ref: GListTypeRef, data: Data, visit: Visit): Unit = onTypeRef(ref, data, visit)
		override fun onListValue(value: GListValue, data: Data, visit: Visit): Unit = onValue(value, data, visit)
		override fun onName(name: GName, data: Data, visit: Visit): Unit = onAny(name, data, visit)
		override fun onNamedTypeRef(ref: GNamedTypeRef, data: Data, visit: Visit): Unit = onTypeRef(ref, data, visit)
		override fun onNonNullTypeRef(ref: GNonNullTypeRef, data: Data, visit: Visit): Unit = onTypeRef(ref, data, visit)
		override fun onNullValue(value: GNullValue, data: Data, visit: Visit): Unit = onValue(value, data, visit)
		override fun onObjectType(type: GObjectType, data: Data, visit: Visit): Unit = onCompositeType(type, data, visit)
		override fun onObjectTypeExtension(extension: GObjectTypeExtension, data: Data, visit: Visit): Unit = onTypeExtension(extension, data, visit)
		override fun onObjectValue(value: GObjectValue, data: Data, visit: Visit): Unit = onValue(value, data, visit)
		override fun onOperationDefinition(definition: GOperationDefinition, data: Data, visit: Visit): Unit = onExecutableDefinition(definition, data, visit)
		override fun onOperationTypeDefinition(definition: GOperationTypeDefinition, data: Data, visit: Visit): Unit = onAny(definition, data, visit)
		override fun onScalarType(type: GScalarType, data: Data, visit: Visit): Unit = onNamedType(type, data, visit)
		override fun onScalarTypeExtension(extension: GScalarTypeExtension, data: Data, visit: Visit): Unit = onTypeExtension(extension, data, visit)
		override fun onSchemaDefinition(definition: GSchemaDefinition, data: Data, visit: Visit): Unit = onTypeSystemDefinition(definition, data, visit)
		override fun onSchemaExtensionDefinition(definition: GSchemaExtension, data: Data, visit: Visit): Unit = onTypeSystemExtension(definition, data, visit)
		override fun onSelectionSet(set: GSelectionSet, data: Data, visit: Visit): Unit = onAny(set, data, visit)
		override fun onStringValue(value: GStringValue, data: Data, visit: Visit): Unit = onValue(value, data, visit)
		override fun onSyntheticNode(node: GNode, data: Data, visit: Visit): Unit = onAny(node, data, visit)
		override fun onUnionType(type: GUnionType, data: Data, visit: Visit): Unit = onAbstractType(type, data, visit)
		override fun onUnionTypeExtension(extension: GUnionTypeExtension, data: Data, visit: Visit): Unit = onTypeExtension(extension, data, visit)
		override fun onVariableDefinition(definition: GVariableDefinition, data: Data, visit: Visit): Unit = onAny(definition, data, visit)
		override fun onVariableRef(ref: GVariableRef, data: Data, visit: Visit): Unit = onValue(ref, data, visit)
	}

	/**
	 * A [Visitor] with one abstract callback per [GNode] type instead of a single [onNode].
	 *
	 * Every callback is abstract on purpose: adding a node type to the AST then fails to compile in each subclass,
	 * rather than routing the new type to a catch-all that silently does the wrong thing. Subclass [Hierarchical]
	 * instead when that exhaustiveness is not wanted.
	 *
	 * [onNode] is sealed off here and must not be called or overridden. The two synthetic wrapper types [GListType]
	 * and [GNonNullType], which have no counterpart in GraphQL source, are routed to [onSyntheticNode].
	 */
	@InternalGraphqlApi
	public abstract class Typed<in Data> : Visitor<Data>() {

		@Deprecated(message = "Don't call this.", level = DeprecationLevel.HIDDEN)
		final override fun onNode(node: GNode, data: Data, visit: Visit): Unit = when (node) {
			is GArgument -> onArgument(node, data, visit)
			is GArgumentDefinition -> onArgumentDefinition(node, data, visit)
			is GBooleanValue -> onBooleanValue(node, data, visit)
			is GDirective -> onDirective(node, data, visit)
			is GDirectiveDefinition -> onDirectiveDefinition(node, data, visit)
			is GDirectiveExtension -> onDirectiveExtension(node, data, visit)
			is GDocument -> onDocument(node, data, visit)
			is GEnumType -> onEnumType(node, data, visit)
			is GEnumTypeExtension -> onEnumTypeExtension(node, data, visit)
			is GEnumValue -> onEnumValue(node, data, visit)
			is GEnumValueDefinition -> onEnumValueDefinition(node, data, visit)
			is GFieldDefinition -> onFieldDefinition(node, data, visit)
			is GFieldSelection -> onFieldSelection(node, data, visit)
			is GFloatValue -> onFloatValue(node, data, visit)
			is GFragmentDefinition -> onFragmentDefinition(node, data, visit)
			is GFragmentSelection -> onFragmentSelection(node, data, visit)
			is GInlineFragmentSelection -> onInlineFragmentSelection(node, data, visit)
			is GInputObjectType -> onInputObjectType(node, data, visit)
			is GInputObjectTypeExtension -> onInputObjectTypeExtension(node, data, visit)
			is GIntValue -> onIntValue(node, data, visit)
			is GInterfaceType -> onInterfaceType(node, data, visit)
			is GInterfaceTypeExtension -> onInterfaceTypeExtension(node, data, visit)
			is GListType -> onSyntheticNode(node, data, visit)
			is GListTypeRef -> onListTypeRef(node, data, visit)
			is GListValue -> onListValue(node, data, visit)
			is GName -> onName(node, data, visit)
			is GNamedTypeRef -> onNamedTypeRef(node, data, visit)
			is GNonNullType -> onSyntheticNode(node, data, visit)
			is GNonNullTypeRef -> onNonNullTypeRef(node, data, visit)
			is GNullValue -> onNullValue(node, data, visit)
			is GObjectType -> onObjectType(node, data, visit)
			is GObjectTypeExtension -> onObjectTypeExtension(node, data, visit)
			is GObjectValue -> onObjectValue(node, data, visit)
			is GOperationDefinition -> onOperationDefinition(node, data, visit)
			is GOperationTypeDefinition -> onOperationTypeDefinition(node, data, visit)
			is GScalarType -> onScalarType(node, data, visit)
			is GScalarTypeExtension -> onScalarTypeExtension(node, data, visit)
			is GSchemaDefinition -> onSchemaDefinition(node, data, visit)
			is GSchemaExtension -> onSchemaExtensionDefinition(node, data, visit)
			is GSelectionSet -> onSelectionSet(node, data, visit)
			is GStringValue -> onStringValue(node, data, visit)
			is GUnionType -> onUnionType(node, data, visit)
			is GUnionTypeExtension -> onUnionTypeExtension(node, data, visit)
			is GVariableDefinition -> onVariableDefinition(node, data, visit)
			is GVariableRef -> onVariableRef(node, data, visit)
		}

		protected abstract fun onArgument(argument: GArgument, data: Data, visit: Visit)
		protected abstract fun onArgumentDefinition(definition: GArgumentDefinition, data: Data, visit: Visit)
		protected abstract fun onBooleanValue(value: GBooleanValue, data: Data, visit: Visit)
		protected abstract fun onDirective(directive: GDirective, data: Data, visit: Visit)
		protected abstract fun onDirectiveDefinition(definition: GDirectiveDefinition, data: Data, visit: Visit)
		protected abstract fun onDirectiveExtension(extension: GDirectiveExtension, data: Data, visit: Visit)
		protected abstract fun onDocument(document: GDocument, data: Data, visit: Visit)
		protected abstract fun onEnumType(type: GEnumType, data: Data, visit: Visit)
		protected abstract fun onEnumTypeExtension(extension: GEnumTypeExtension, data: Data, visit: Visit)
		protected abstract fun onEnumValue(value: GEnumValue, data: Data, visit: Visit)
		protected abstract fun onEnumValueDefinition(definition: GEnumValueDefinition, data: Data, visit: Visit)
		protected abstract fun onFieldDefinition(definition: GFieldDefinition, data: Data, visit: Visit)
		protected abstract fun onFieldSelection(selection: GFieldSelection, data: Data, visit: Visit)
		protected abstract fun onFloatValue(value: GFloatValue, data: Data, visit: Visit)
		protected abstract fun onFragmentDefinition(definition: GFragmentDefinition, data: Data, visit: Visit)
		protected abstract fun onFragmentSelection(selection: GFragmentSelection, data: Data, visit: Visit)
		protected abstract fun onInlineFragmentSelection(selection: GInlineFragmentSelection, data: Data, visit: Visit)
		protected abstract fun onInputObjectType(type: GInputObjectType, data: Data, visit: Visit)
		protected abstract fun onInputObjectTypeExtension(extension: GInputObjectTypeExtension, data: Data, visit: Visit)
		protected abstract fun onIntValue(value: GIntValue, data: Data, visit: Visit)
		protected abstract fun onInterfaceType(type: GInterfaceType, data: Data, visit: Visit)
		protected abstract fun onInterfaceTypeExtension(extension: GInterfaceTypeExtension, data: Data, visit: Visit)
		protected abstract fun onListTypeRef(ref: GListTypeRef, data: Data, visit: Visit)
		protected abstract fun onListValue(value: GListValue, data: Data, visit: Visit)
		protected abstract fun onName(name: GName, data: Data, visit: Visit)
		protected abstract fun onNamedTypeRef(ref: GNamedTypeRef, data: Data, visit: Visit)
		protected abstract fun onNonNullTypeRef(ref: GNonNullTypeRef, data: Data, visit: Visit)
		protected abstract fun onNullValue(value: GNullValue, data: Data, visit: Visit)
		protected abstract fun onObjectType(type: GObjectType, data: Data, visit: Visit)
		protected abstract fun onObjectTypeExtension(extension: GObjectTypeExtension, data: Data, visit: Visit)
		protected abstract fun onObjectValue(value: GObjectValue, data: Data, visit: Visit)
		protected abstract fun onOperationDefinition(definition: GOperationDefinition, data: Data, visit: Visit)
		protected abstract fun onOperationTypeDefinition(definition: GOperationTypeDefinition, data: Data, visit: Visit)
		protected abstract fun onScalarType(type: GScalarType, data: Data, visit: Visit)
		protected abstract fun onScalarTypeExtension(extension: GScalarTypeExtension, data: Data, visit: Visit)
		protected abstract fun onSchemaDefinition(definition: GSchemaDefinition, data: Data, visit: Visit)
		protected abstract fun onSchemaExtensionDefinition(definition: GSchemaExtension, data: Data, visit: Visit)
		protected abstract fun onSelectionSet(set: GSelectionSet, data: Data, visit: Visit)
		protected abstract fun onStringValue(value: GStringValue, data: Data, visit: Visit)
		protected abstract fun onSyntheticNode(node: GNode, data: Data, visit: Visit)
		protected abstract fun onUnionType(type: GUnionType, data: Data, visit: Visit)
		protected abstract fun onUnionTypeExtension(extension: GUnionTypeExtension, data: Data, visit: Visit)
		protected abstract fun onVariableDefinition(definition: GVariableDefinition, data: Data, visit: Visit)
		protected abstract fun onVariableRef(ref: GVariableRef, data: Data, visit: Visit)
	}

	/**
	 * Traverses the current node's children with [data] in place of the data this node was visited with.
	 *
	 * Only available to a [Visitor], because replacing the data is unsound for any other caller: [Data] is
	 * contravariant, so nothing but the visitor itself knows the type its own subtree expects.
	 *
	 * @see Visit.visitChildren
	 */
	public fun <Data> Visit.visitChildren(data: Data): Unit = __unsafeVisitChildren(data)
}

/** Traverses this node's subtree with [visitor], which needs no data of its own. */
@InternalGraphqlApi
public fun GNode.accept(visitor: Visitor<Nothing?>): Unit = accept(visitor = visitor, data = null)

/** Traverses this node's subtree with [visitor] in document order, starting from [data] for this node. */
@InternalGraphqlApi
public fun <Data> GNode.accept(visitor: Visitor<Data>, data: Data): Unit = accept(visitCoordinator = VisitCoordinator.default(visitor), data = data)

/** Traverses this node's subtree with [visitCoordinator], starting from [data] for this node. */
// The coordinator-taking overload is the seam that lets a caller replace the traversal strategy without touching
// the visitors. Only the `data`-taking form is kept: a `Nothing?`-data variant of it never had a caller.
@InternalGraphqlApi
public fun <Data> GNode.accept(visitCoordinator: VisitCoordinator<Data>, data: Data): Unit = visitCoordinator.visit(node = this, data = data)
