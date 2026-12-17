package testing

import io.fluidsonic.graphql.GArgument
import io.fluidsonic.graphql.GBooleanType
import io.fluidsonic.graphql.GBooleanValue
import io.fluidsonic.graphql.GCustomScalarType
import io.fluidsonic.graphql.GDirective
import io.fluidsonic.graphql.GDirectiveArgumentDefinition
import io.fluidsonic.graphql.GDirectiveDefinition
import io.fluidsonic.graphql.GDirectiveExtension
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GEnumType
import io.fluidsonic.graphql.GEnumTypeExtension
import io.fluidsonic.graphql.GEnumValue
import io.fluidsonic.graphql.GEnumValueDefinition
import io.fluidsonic.graphql.GFieldArgumentDefinition
import io.fluidsonic.graphql.GFieldDefinition
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GFloatType
import io.fluidsonic.graphql.GFloatValue
import io.fluidsonic.graphql.GFragmentDefinition
import io.fluidsonic.graphql.GFragmentSelection
import io.fluidsonic.graphql.GIdType
import io.fluidsonic.graphql.GInlineFragmentSelection
import io.fluidsonic.graphql.GInputObjectArgumentDefinition
import io.fluidsonic.graphql.GInputObjectType
import io.fluidsonic.graphql.GInputObjectTypeExtension
import io.fluidsonic.graphql.GIntType
import io.fluidsonic.graphql.GIntValue
import io.fluidsonic.graphql.GInterfaceType
import io.fluidsonic.graphql.GInterfaceTypeExtension
import io.fluidsonic.graphql.GListType
import io.fluidsonic.graphql.GListTypeRef
import io.fluidsonic.graphql.GListValue
import io.fluidsonic.graphql.GName
import io.fluidsonic.graphql.GNamedTypeRef
import io.fluidsonic.graphql.GNode
import io.fluidsonic.graphql.GNonNullType
import io.fluidsonic.graphql.GNonNullTypeRef
import io.fluidsonic.graphql.GNullValue
import io.fluidsonic.graphql.GObjectType
import io.fluidsonic.graphql.GObjectTypeExtension
import io.fluidsonic.graphql.GObjectValue
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GOperationType
import io.fluidsonic.graphql.GOperationTypeDefinition
import io.fluidsonic.graphql.GScalarTypeExtension
import io.fluidsonic.graphql.GSchemaDefinition
import io.fluidsonic.graphql.GSchemaExtension
import io.fluidsonic.graphql.GSelectionSet
import io.fluidsonic.graphql.GStringType
import io.fluidsonic.graphql.GStringValue
import io.fluidsonic.graphql.GTypeRef
import io.fluidsonic.graphql.GUnionType
import io.fluidsonic.graphql.GUnionTypeExtension
import io.fluidsonic.graphql.GVariableDefinition
import io.fluidsonic.graphql.GVariableRef

/**
 * One [GNode] paired with the name of the visitor hook that must receive it.
 *
 * [expectedHookName] is the name of the most specific hook for [node]'s kind — the one a visitor overrides to see
 * exactly that kind of node.
 */
internal class NodeKindCase(val node: GNode, val expectedHookName: String) {

	override fun toString() = "${node::class.simpleName} -> $expectedHookName"
}

private val selectionSet = GSelectionSet(selections = listOf(GFieldSelection(name = "field")))

/**
 * One node of every kind the visitor framework dispatches, paired with the hook each must reach.
 *
 * Covers every concrete [GNode] class, including all subclasses of the sealed kinds `GArgumentDefinition` and
 * `GScalarType`, which share one hook each. `GListType` and `GNonNullType` share `onSyntheticNode`, so the number of
 * distinct hook names is smaller than the number of cases.
 */
internal val nodeKindCorpus: List<NodeKindCase> = listOf(
	NodeKindCase(GArgument(name = "argument", value = GBooleanValue(true)), "onArgument"),
	NodeKindCase(GBooleanType(), "onScalarType"),
	NodeKindCase(GBooleanValue(true), "onBooleanValue"),
	NodeKindCase(GCustomScalarType(name = "Scalar"), "onScalarType"),
	NodeKindCase(GDirective(name = "directive"), "onDirective"),
	NodeKindCase(GDirectiveArgumentDefinition(name = "argument", type = GTypeRef("Int")), "onArgumentDefinition"),
	NodeKindCase(GDirectiveDefinition(name = GName("directive"), locations = listOf(GName("FIELD"))), "onDirectiveDefinition"),
	NodeKindCase(GDirectiveExtension(name = "directive", directives = listOf(GDirective(name = "applied"))), "onDirectiveExtension"),
	NodeKindCase(GDocument(definitions = emptyList()), "onDocument"),
	NodeKindCase(GEnumType(name = "Enum", values = emptyList()), "onEnumType"),
	NodeKindCase(GEnumTypeExtension(name = "Enum", values = emptyList()), "onEnumTypeExtension"),
	NodeKindCase(GEnumValue("VALUE"), "onEnumValue"),
	NodeKindCase(GEnumValueDefinition(name = "VALUE"), "onEnumValueDefinition"),
	NodeKindCase(GFieldArgumentDefinition(name = "argument", type = GTypeRef("Int")), "onArgumentDefinition"),
	NodeKindCase(GFieldDefinition(name = "field", type = GTypeRef("Int")), "onFieldDefinition"),
	NodeKindCase(GFieldSelection(name = "field"), "onFieldSelection"),
	NodeKindCase(GFloatType(), "onScalarType"),
	NodeKindCase(GFloatValue(1.0), "onFloatValue"),
	NodeKindCase(GFragmentDefinition(name = "fragment", typeCondition = GNamedTypeRef("Type"), selectionSet = selectionSet), "onFragmentDefinition"),
	NodeKindCase(GFragmentSelection(name = "fragment"), "onFragmentSelection"),
	NodeKindCase(GIdType(), "onScalarType"),
	NodeKindCase(GInlineFragmentSelection(selectionSet = selectionSet, typeCondition = null), "onInlineFragmentSelection"),
	NodeKindCase(GInputObjectArgumentDefinition(name = "field", type = GTypeRef("Int")), "onArgumentDefinition"),
	NodeKindCase(GInputObjectType(name = "Input", argumentDefinitions = emptyList()), "onInputObjectType"),
	NodeKindCase(GInputObjectTypeExtension(name = "Input"), "onInputObjectTypeExtension"),
	NodeKindCase(GIntType(), "onScalarType"),
	NodeKindCase(GIntValue(1), "onIntValue"),
	NodeKindCase(GInterfaceType(name = "Interface", fieldDefinitions = emptyList()), "onInterfaceType"),
	NodeKindCase(GInterfaceTypeExtension(name = "Interface"), "onInterfaceTypeExtension"),
	NodeKindCase(GListType(GBooleanType()), "onSyntheticNode"),
	NodeKindCase(GListTypeRef("Int"), "onListTypeRef"),
	NodeKindCase(GListValue(elements = emptyList()), "onListValue"),
	NodeKindCase(GName("name"), "onName"),
	NodeKindCase(GNamedTypeRef("Int"), "onNamedTypeRef"),
	NodeKindCase(GNonNullType(GBooleanType()), "onSyntheticNode"),
	NodeKindCase(GNonNullTypeRef("Int"), "onNonNullTypeRef"),
	NodeKindCase(GNullValue(), "onNullValue"),
	NodeKindCase(GObjectType(name = "Type", fieldDefinitions = emptyList()), "onObjectType"),
	NodeKindCase(GObjectTypeExtension(name = "Type"), "onObjectTypeExtension"),
	NodeKindCase(GObjectValue(arguments = emptyList()), "onObjectValue"),
	NodeKindCase(GOperationDefinition(type = GOperationType.query, selectionSet = selectionSet), "onOperationDefinition"),
	NodeKindCase(GOperationTypeDefinition(operationType = GOperationType.query, type = GNamedTypeRef("Query")), "onOperationTypeDefinition"),
	NodeKindCase(GScalarTypeExtension(name = "Scalar"), "onScalarTypeExtension"),
	NodeKindCase(GSchemaDefinition(operationTypeDefinitions = emptyList()), "onSchemaDefinition"),
	NodeKindCase(GSchemaExtension(), "onSchemaExtensionDefinition"),
	NodeKindCase(GStringType(), "onScalarType"),
	NodeKindCase(GStringValue("string"), "onStringValue"),
	NodeKindCase(selectionSet, "onSelectionSet"),
	NodeKindCase(GUnionType(name = "Union", possibleTypes = emptyList()), "onUnionType"),
	NodeKindCase(GUnionTypeExtension(name = "Union"), "onUnionTypeExtension"),
	NodeKindCase(GVariableDefinition(name = "variable", type = GTypeRef("Int")), "onVariableDefinition"),
	NodeKindCase(GVariableRef("variable"), "onVariableRef"),
)
