package io.fluidsonic.graphql

/**
 * Receives the nodes of a document being validated, one hook per kind of node.
 *
 * A rule creates one instance per validation and may keep state in it — see [GValidationRule]. Every hook returns
 * without doing anything unless it is overridden, so a rule declares only the hooks it cares about.
 *
 * **Hooks fall back to less specific hooks.** A node is offered to the hook for its own kind first. That hook, unless
 * overridden, forwards to the hook for the next wider kind, and so on until [onAny] — which does nothing. Overriding a
 * wider hook therefore catches every kind that routes through it: [onValue] sees every literal value, [onSelection]
 * every selection — field selections, fragment spreads *and* inline fragments — [onNamedType] every named type,
 * [onDefinition] every top-level definition, and [onAny] every node whatsoever. Overriding a hook replaces the
 * fallback: call the `super` implementation to keep it.
 *
 * Two routings surprise readers. A scalar type reaches [onNamedType] rather than [onLeafType], so overriding
 * [onLeafType] catches enums only. `GListType` and `GNonNullType` — the resolved wrapper types, as opposed to the
 * `GTypeRef` nodes a document is written with — reach [onSyntheticNode].
 *
 * A hook is called when the traversal enters the node and returns long before the node's children have been
 * traversed. Work that needs the whole subtree belongs in [GValidationVisit.afterChildren].
 *
 * This class deliberately does not extend the library's internal visitor framework. Keeping the two apart is what
 * allows that framework to change after 1.0 without breaking rules written against this class.
 */
public abstract class GValidationVisitor {

	/**
	 * Receives every node that no more specific overridden hook received.
	 *
	 * Every other hook of this class eventually falls back to this one, which does nothing.
	 */
	protected open fun onAny(node: GNode, visit: GValidationVisit): Unit = Unit

	protected open fun onAbstractType(type: GAbstractType, visit: GValidationVisit): Unit = onCompositeType(type, visit)
	protected open fun onCompositeType(type: GCompositeType, visit: GValidationVisit): Unit = onNamedType(type, visit)
	protected open fun onDefinition(definition: GDefinition, visit: GValidationVisit): Unit = onAny(definition, visit)
	protected open fun onExecutableDefinition(definition: GExecutableDefinition, visit: GValidationVisit): Unit = onDefinition(definition, visit)
	protected open fun onLeafType(type: GLeafType, visit: GValidationVisit): Unit = onNamedType(type, visit)
	protected open fun onNamedType(type: GNamedType, visit: GValidationVisit): Unit = onType(type, visit)
	protected open fun onSelection(selection: GSelection, visit: GValidationVisit): Unit = onAny(selection, visit)
	protected open fun onType(type: GType, visit: GValidationVisit): Unit = onTypeSystemDefinition(type, visit)
	protected open fun onTypeExtension(extension: GTypeExtension, visit: GValidationVisit): Unit = onTypeSystemExtension(extension, visit)
	protected open fun onTypeRef(ref: GTypeRef, visit: GValidationVisit): Unit = onAny(ref, visit)
	protected open fun onTypeSystemDefinition(definition: GTypeSystemDefinition, visit: GValidationVisit): Unit = onDefinition(definition, visit)
	protected open fun onTypeSystemExtension(extension: GTypeSystemExtension, visit: GValidationVisit): Unit = onDefinition(extension, visit)
	protected open fun onValue(value: GValue, visit: GValidationVisit): Unit = onAny(value, visit)

	protected open fun onArgument(argument: GArgument, visit: GValidationVisit): Unit = onAny(argument, visit)
	protected open fun onArgumentDefinition(definition: GArgumentDefinition, visit: GValidationVisit): Unit = onAny(definition, visit)
	protected open fun onBooleanValue(value: GBooleanValue, visit: GValidationVisit): Unit = onValue(value, visit)
	protected open fun onDirective(directive: GDirective, visit: GValidationVisit): Unit = onAny(directive, visit)
	protected open fun onDirectiveDefinition(definition: GDirectiveDefinition, visit: GValidationVisit): Unit = onTypeSystemDefinition(definition, visit)
	protected open fun onDirectiveExtension(extension: GDirectiveExtension, visit: GValidationVisit): Unit = onTypeSystemExtension(extension, visit)
	protected open fun onDocument(document: GDocument, visit: GValidationVisit): Unit = onAny(document, visit)
	protected open fun onEnumType(type: GEnumType, visit: GValidationVisit): Unit = onLeafType(type, visit)
	protected open fun onEnumTypeExtension(extension: GEnumTypeExtension, visit: GValidationVisit): Unit = onTypeExtension(extension, visit)
	protected open fun onEnumValue(value: GEnumValue, visit: GValidationVisit): Unit = onValue(value, visit)
	protected open fun onEnumValueDefinition(definition: GEnumValueDefinition, visit: GValidationVisit): Unit = onAny(definition, visit)
	protected open fun onFieldDefinition(definition: GFieldDefinition, visit: GValidationVisit): Unit = onAny(definition, visit)
	protected open fun onFieldSelection(selection: GFieldSelection, visit: GValidationVisit): Unit = onSelection(selection, visit)
	protected open fun onFloatValue(value: GFloatValue, visit: GValidationVisit): Unit = onValue(value, visit)
	protected open fun onFragmentDefinition(definition: GFragmentDefinition, visit: GValidationVisit): Unit = onExecutableDefinition(definition, visit)
	protected open fun onFragmentSelection(selection: GFragmentSelection, visit: GValidationVisit): Unit = onSelection(selection, visit)
	protected open fun onInlineFragmentSelection(selection: GInlineFragmentSelection, visit: GValidationVisit): Unit = onSelection(selection, visit)
	protected open fun onInputObjectType(type: GInputObjectType, visit: GValidationVisit): Unit = onNamedType(type, visit)
	protected open fun onInputObjectTypeExtension(extension: GInputObjectTypeExtension, visit: GValidationVisit): Unit = onTypeExtension(extension, visit)
	protected open fun onIntValue(value: GIntValue, visit: GValidationVisit): Unit = onValue(value, visit)
	protected open fun onInterfaceType(type: GInterfaceType, visit: GValidationVisit): Unit = onAbstractType(type, visit)
	protected open fun onInterfaceTypeExtension(extension: GInterfaceTypeExtension, visit: GValidationVisit): Unit = onTypeExtension(extension, visit)
	protected open fun onListTypeRef(ref: GListTypeRef, visit: GValidationVisit): Unit = onTypeRef(ref, visit)
	protected open fun onListValue(value: GListValue, visit: GValidationVisit): Unit = onValue(value, visit)
	protected open fun onName(name: GName, visit: GValidationVisit): Unit = onAny(name, visit)
	protected open fun onNamedTypeRef(ref: GNamedTypeRef, visit: GValidationVisit): Unit = onTypeRef(ref, visit)
	protected open fun onNonNullTypeRef(ref: GNonNullTypeRef, visit: GValidationVisit): Unit = onTypeRef(ref, visit)
	protected open fun onNullValue(value: GNullValue, visit: GValidationVisit): Unit = onValue(value, visit)
	protected open fun onObjectType(type: GObjectType, visit: GValidationVisit): Unit = onCompositeType(type, visit)
	protected open fun onObjectTypeExtension(extension: GObjectTypeExtension, visit: GValidationVisit): Unit = onTypeExtension(extension, visit)
	protected open fun onObjectValue(value: GObjectValue, visit: GValidationVisit): Unit = onValue(value, visit)
	protected open fun onOperationDefinition(definition: GOperationDefinition, visit: GValidationVisit): Unit = onExecutableDefinition(definition, visit)
	protected open fun onOperationTypeDefinition(definition: GOperationTypeDefinition, visit: GValidationVisit): Unit = onAny(definition, visit)
	protected open fun onScalarType(type: GScalarType, visit: GValidationVisit): Unit = onNamedType(type, visit)
	protected open fun onScalarTypeExtension(extension: GScalarTypeExtension, visit: GValidationVisit): Unit = onTypeExtension(extension, visit)
	protected open fun onSchemaDefinition(definition: GSchemaDefinition, visit: GValidationVisit): Unit = onTypeSystemDefinition(definition, visit)
	protected open fun onSchemaExtensionDefinition(definition: GSchemaExtension, visit: GValidationVisit): Unit = onTypeSystemExtension(definition, visit)
	protected open fun onSelectionSet(set: GSelectionSet, visit: GValidationVisit): Unit = onAny(set, visit)
	protected open fun onStringValue(value: GStringValue, visit: GValidationVisit): Unit = onValue(value, visit)
	protected open fun onSyntheticNode(node: GNode, visit: GValidationVisit): Unit = onAny(node, visit)
	protected open fun onUnionType(type: GUnionType, visit: GValidationVisit): Unit = onAbstractType(type, visit)
	protected open fun onUnionTypeExtension(extension: GUnionTypeExtension, visit: GValidationVisit): Unit = onTypeExtension(extension, visit)
	protected open fun onVariableDefinition(definition: GVariableDefinition, visit: GValidationVisit): Unit = onAny(definition, visit)
	protected open fun onVariableRef(ref: GVariableRef, visit: GValidationVisit): Unit = onValue(ref, visit)

	/**
	 * Adapts this visitor to the internal visitor framework so that [Validator] can run it.
	 *
	 * The returned visitor ignores the traversal data it is given: a rule reads the [GValidationContext] it was created
	 * with, which reflects the node currently being visited.
	 */
	internal fun toVisitor(): Visitor<Any?> = Adapter()

	// Forwards through `Visitor.Typed` rather than repeating its dispatch over every node kind, so that the two cannot
	// drift apart. Inner so that it can reach the protected hooks above.
	private inner class Adapter : Visitor.Typed<Any?>() {

		override fun onArgument(argument: GArgument, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onArgument(argument, ValidationVisit(visit))
		override fun onArgumentDefinition(definition: GArgumentDefinition, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onArgumentDefinition(definition, ValidationVisit(visit))
		override fun onBooleanValue(value: GBooleanValue, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onBooleanValue(value, ValidationVisit(visit))
		override fun onDirective(directive: GDirective, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onDirective(directive, ValidationVisit(visit))
		override fun onDirectiveDefinition(definition: GDirectiveDefinition, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onDirectiveDefinition(definition, ValidationVisit(visit))

		override fun onDirectiveExtension(extension: GDirectiveExtension, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onDirectiveExtension(extension, ValidationVisit(visit))
		override fun onDocument(document: GDocument, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onDocument(document, ValidationVisit(visit))
		override fun onEnumType(type: GEnumType, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onEnumType(type, ValidationVisit(visit))
		override fun onEnumTypeExtension(extension: GEnumTypeExtension, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onEnumTypeExtension(extension, ValidationVisit(visit))
		override fun onEnumValue(value: GEnumValue, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onEnumValue(value, ValidationVisit(visit))
		override fun onEnumValueDefinition(definition: GEnumValueDefinition, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onEnumValueDefinition(definition, ValidationVisit(visit))
		override fun onFieldDefinition(definition: GFieldDefinition, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onFieldDefinition(definition, ValidationVisit(visit))
		override fun onFieldSelection(selection: GFieldSelection, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onFieldSelection(selection, ValidationVisit(visit))
		override fun onFloatValue(value: GFloatValue, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onFloatValue(value, ValidationVisit(visit))
		override fun onFragmentDefinition(definition: GFragmentDefinition, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onFragmentDefinition(definition, ValidationVisit(visit))
		override fun onFragmentSelection(selection: GFragmentSelection, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onFragmentSelection(selection, ValidationVisit(visit))
		override fun onInlineFragmentSelection(selection: GInlineFragmentSelection, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onInlineFragmentSelection(selection, ValidationVisit(visit))
		override fun onInputObjectType(type: GInputObjectType, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onInputObjectType(type, ValidationVisit(visit))
		override fun onInputObjectTypeExtension(extension: GInputObjectTypeExtension, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onInputObjectTypeExtension(extension, ValidationVisit(visit))
		override fun onIntValue(value: GIntValue, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onIntValue(value, ValidationVisit(visit))
		override fun onInterfaceType(type: GInterfaceType, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onInterfaceType(type, ValidationVisit(visit))
		override fun onInterfaceTypeExtension(extension: GInterfaceTypeExtension, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onInterfaceTypeExtension(extension, ValidationVisit(visit))
		override fun onListTypeRef(ref: GListTypeRef, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onListTypeRef(ref, ValidationVisit(visit))
		override fun onListValue(value: GListValue, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onListValue(value, ValidationVisit(visit))
		override fun onName(name: GName, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onName(name, ValidationVisit(visit))
		override fun onNamedTypeRef(ref: GNamedTypeRef, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onNamedTypeRef(ref, ValidationVisit(visit))
		override fun onNonNullTypeRef(ref: GNonNullTypeRef, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onNonNullTypeRef(ref, ValidationVisit(visit))
		override fun onNullValue(value: GNullValue, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onNullValue(value, ValidationVisit(visit))
		override fun onObjectType(type: GObjectType, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onObjectType(type, ValidationVisit(visit))
		override fun onObjectTypeExtension(extension: GObjectTypeExtension, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onObjectTypeExtension(extension, ValidationVisit(visit))
		override fun onObjectValue(value: GObjectValue, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onObjectValue(value, ValidationVisit(visit))
		override fun onOperationDefinition(definition: GOperationDefinition, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onOperationDefinition(definition, ValidationVisit(visit))
		override fun onOperationTypeDefinition(definition: GOperationTypeDefinition, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onOperationTypeDefinition(definition, ValidationVisit(visit))
		override fun onScalarType(type: GScalarType, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onScalarType(type, ValidationVisit(visit))
		override fun onScalarTypeExtension(extension: GScalarTypeExtension, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onScalarTypeExtension(extension, ValidationVisit(visit))
		override fun onSchemaDefinition(definition: GSchemaDefinition, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onSchemaDefinition(definition, ValidationVisit(visit))
		override fun onSchemaExtensionDefinition(definition: GSchemaExtension, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onSchemaExtensionDefinition(definition, ValidationVisit(visit))
		override fun onSelectionSet(set: GSelectionSet, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onSelectionSet(set, ValidationVisit(visit))
		override fun onStringValue(value: GStringValue, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onStringValue(value, ValidationVisit(visit))
		override fun onSyntheticNode(node: GNode, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onSyntheticNode(node, ValidationVisit(visit))
		override fun onUnionType(type: GUnionType, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onUnionType(type, ValidationVisit(visit))
		override fun onUnionTypeExtension(extension: GUnionTypeExtension, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onUnionTypeExtension(extension, ValidationVisit(visit))
		override fun onVariableDefinition(definition: GVariableDefinition, data: Any?, visit: Visit): Unit =
			this@GValidationVisitor.onVariableDefinition(definition, ValidationVisit(visit))
		override fun onVariableRef(ref: GVariableRef, data: Any?, visit: Visit): Unit = this@GValidationVisitor.onVariableRef(ref, ValidationVisit(visit))
	}
}
