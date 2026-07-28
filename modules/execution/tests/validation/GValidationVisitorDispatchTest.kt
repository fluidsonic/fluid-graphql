package testing

import io.fluidsonic.graphql.GAbstractType
import io.fluidsonic.graphql.GArgument
import io.fluidsonic.graphql.GArgumentDefinition
import io.fluidsonic.graphql.GBooleanType
import io.fluidsonic.graphql.GBooleanValue
import io.fluidsonic.graphql.GCompositeType
import io.fluidsonic.graphql.GCustomScalarType
import io.fluidsonic.graphql.GDefinition
import io.fluidsonic.graphql.GDirective
import io.fluidsonic.graphql.GDirectiveArgumentDefinition
import io.fluidsonic.graphql.GDirectiveDefinition
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GEnumType
import io.fluidsonic.graphql.GEnumTypeExtension
import io.fluidsonic.graphql.GEnumValue
import io.fluidsonic.graphql.GEnumValueDefinition
import io.fluidsonic.graphql.GExecutableDefinition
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
import io.fluidsonic.graphql.GLeafType
import io.fluidsonic.graphql.GListType
import io.fluidsonic.graphql.GListTypeRef
import io.fluidsonic.graphql.GListValue
import io.fluidsonic.graphql.GName
import io.fluidsonic.graphql.GNamedType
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
import io.fluidsonic.graphql.GScalarType
import io.fluidsonic.graphql.GScalarTypeExtension
import io.fluidsonic.graphql.GSchemaDefinition
import io.fluidsonic.graphql.GSchemaExtension
import io.fluidsonic.graphql.GSelection
import io.fluidsonic.graphql.GSelectionSet
import io.fluidsonic.graphql.GStringType
import io.fluidsonic.graphql.GStringValue
import io.fluidsonic.graphql.GType
import io.fluidsonic.graphql.GTypeExtension
import io.fluidsonic.graphql.GTypeRef
import io.fluidsonic.graphql.GTypeSystemDefinition
import io.fluidsonic.graphql.GTypeSystemExtension
import io.fluidsonic.graphql.GUnionType
import io.fluidsonic.graphql.GUnionTypeExtension
import io.fluidsonic.graphql.GValidationVisit
import io.fluidsonic.graphql.GValidationVisitor
import io.fluidsonic.graphql.GValue
import io.fluidsonic.graphql.GVariableDefinition
import io.fluidsonic.graphql.GVariableRef
import io.fluidsonic.graphql.accept
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins which hook of [GValidationVisitor] each kind of node reaches, and which wider hook it falls back to.
 *
 * The assertion observes the hook that actually ran. Checking that a hook of the right name and signature exists —
 * by reflection, or by counting declarations — would accept a hook whose body forwards to a different hook, which
 * is precisely how a dispatch defect looks. This is the public counterpart of `VisitorDispatchTest` in the language
 * module: [GValidationVisitor] declares its own hooks so that a rule never names an internal type, and the two
 * routing tables have to agree.
 */
class GValidationVisitorDispatchTest {

	@Test
	fun testEveryNodeKindReachesItsOwnHook() {
		val mismatches = nodeKindCases.mapNotNull { case ->
			val visitor = OwnHookRecordingVisitor()
			case.node.accept(visitor.toVisitor())

			describeMismatch(case = case, expected = case.ownHookName, actual = visitor.hookNames)
		}

		assertEquals(actual = mismatches, expected = emptyList())
	}

	@Test
	fun testEveryNodeKindFallsBackToItsWiderHook() {
		val mismatches = nodeKindCases.mapNotNull { case ->
			val visitor = WiderHookRecordingVisitor()
			case.node.accept(visitor.toVisitor())

			describeMismatch(case = case, expected = case.widerHookName, actual = visitor.hookNames)
		}

		assertEquals(actual = mismatches, expected = emptyList())
	}

	@Test
	fun testEveryNodeKindReachesOnAnyWhenNothingElseIsOverridden() {
		val mismatches = nodeKindCases.mapNotNull { case ->
			val visitor = OnAnyRecordingVisitor()
			case.node.accept(visitor.toVisitor())

			describeMismatch(case = case, expected = "onAny", actual = visitor.hookNames)
		}

		assertEquals(actual = mismatches, expected = emptyList())
	}

	private fun describeMismatch(case: NodeKindCase, expected: String, actual: List<String>): String? {
		if (actual == listOf(expected)) {
			return null
		}

		return "${case.node::class.simpleName}: expected [$expected] but dispatched to $actual"
	}
}

/**
 * One node paired with the hook of its own kind and with the wider hook it falls back to.
 *
 * [widerHookName] is `onAny` for a kind that has no intermediate hook between its own and [GValidationVisitor.onAny].
 */
private class NodeKindCase(val node: GNode, val ownHookName: String, val widerHookName: String)

/** Records the name of every hook that runs, and prunes the subtree so only the visited node is observed. */
private class HookLog {

	val hookNames = mutableListOf<String>()

	fun record(hookName: String, visit: GValidationVisit) {
		hookNames += hookName
		visit.skipChildren()
	}
}

private val selectionSet = GSelectionSet(selections = listOf(GFieldSelection(name = "field")))

private val nodeKindCases = listOf(
	NodeKindCase(GArgument(name = "argument", value = GBooleanValue(true)), "onArgument", "onAny"),
	NodeKindCase(GBooleanType(), "onScalarType", "onNamedType"),
	NodeKindCase(GBooleanValue(true), "onBooleanValue", "onValue"),
	NodeKindCase(GCustomScalarType(name = "Scalar"), "onScalarType", "onNamedType"),
	NodeKindCase(GDirective(name = "directive"), "onDirective", "onAny"),
	NodeKindCase(GDirectiveArgumentDefinition(name = "argument", type = GTypeRef("Int")), "onArgumentDefinition", "onAny"),
	NodeKindCase(GDirectiveDefinition(name = GName("directive"), locations = listOf(GName("FIELD"))), "onDirectiveDefinition", "onTypeSystemDefinition"),
	NodeKindCase(GDocument(definitions = emptyList()), "onDocument", "onAny"),
	NodeKindCase(GEnumType(name = "Enum", values = emptyList()), "onEnumType", "onLeafType"),
	NodeKindCase(GEnumTypeExtension(name = "Enum", values = emptyList()), "onEnumTypeExtension", "onTypeExtension"),
	NodeKindCase(GEnumValue("VALUE"), "onEnumValue", "onValue"),
	NodeKindCase(GEnumValueDefinition(name = "VALUE"), "onEnumValueDefinition", "onAny"),
	NodeKindCase(GFieldArgumentDefinition(name = "argument", type = GTypeRef("Int")), "onArgumentDefinition", "onAny"),
	NodeKindCase(GFieldDefinition(name = "field", type = GTypeRef("Int")), "onFieldDefinition", "onAny"),
	NodeKindCase(GFieldSelection(name = "field"), "onFieldSelection", "onSelection"),
	NodeKindCase(GFloatType(), "onScalarType", "onNamedType"),
	NodeKindCase(GFloatValue(1.0), "onFloatValue", "onValue"),
	NodeKindCase(
		GFragmentDefinition(name = "fragment", typeCondition = GNamedTypeRef("Type"), selectionSet = selectionSet),
		"onFragmentDefinition",
		"onExecutableDefinition",
	),
	NodeKindCase(GFragmentSelection(name = "fragment"), "onFragmentSelection", "onSelection"),
	NodeKindCase(GIdType(), "onScalarType", "onNamedType"),
	NodeKindCase(GInlineFragmentSelection(selectionSet = selectionSet, typeCondition = null), "onInlineFragmentSelection", "onSelection"),
	NodeKindCase(GInputObjectArgumentDefinition(name = "field", type = GTypeRef("Int")), "onArgumentDefinition", "onAny"),
	NodeKindCase(GInputObjectType(name = "Input", argumentDefinitions = emptyList()), "onInputObjectType", "onNamedType"),
	NodeKindCase(GInputObjectTypeExtension(name = "Input"), "onInputObjectTypeExtension", "onTypeExtension"),
	NodeKindCase(GIntType(), "onScalarType", "onNamedType"),
	NodeKindCase(GIntValue(1), "onIntValue", "onValue"),
	NodeKindCase(GInterfaceType(name = "Interface", fieldDefinitions = emptyList()), "onInterfaceType", "onAbstractType"),
	NodeKindCase(GInterfaceTypeExtension(name = "Interface"), "onInterfaceTypeExtension", "onTypeExtension"),
	NodeKindCase(GListType(GBooleanType()), "onSyntheticNode", "onAny"),
	NodeKindCase(GListTypeRef("Int"), "onListTypeRef", "onTypeRef"),
	NodeKindCase(GListValue(elements = emptyList()), "onListValue", "onValue"),
	NodeKindCase(GName("name"), "onName", "onAny"),
	NodeKindCase(GNamedTypeRef("Int"), "onNamedTypeRef", "onTypeRef"),
	NodeKindCase(GNonNullType(GBooleanType()), "onSyntheticNode", "onAny"),
	NodeKindCase(GNonNullTypeRef("Int"), "onNonNullTypeRef", "onTypeRef"),
	NodeKindCase(GNullValue(), "onNullValue", "onValue"),
	NodeKindCase(GObjectType(name = "Type", fieldDefinitions = emptyList()), "onObjectType", "onCompositeType"),
	NodeKindCase(GObjectTypeExtension(name = "Type"), "onObjectTypeExtension", "onTypeExtension"),
	NodeKindCase(GObjectValue(arguments = emptyList()), "onObjectValue", "onValue"),
	NodeKindCase(GOperationDefinition(type = GOperationType.query, selectionSet = selectionSet), "onOperationDefinition", "onExecutableDefinition"),
	NodeKindCase(GOperationTypeDefinition(operationType = GOperationType.query, type = GNamedTypeRef("Query")), "onOperationTypeDefinition", "onAny"),
	NodeKindCase(GScalarTypeExtension(name = "Scalar"), "onScalarTypeExtension", "onTypeExtension"),
	NodeKindCase(GSchemaDefinition(operationTypeDefinitions = emptyList()), "onSchemaDefinition", "onTypeSystemDefinition"),
	NodeKindCase(GSchemaExtension(), "onSchemaExtensionDefinition", "onTypeSystemExtension"),
	NodeKindCase(GStringType(), "onScalarType", "onNamedType"),
	NodeKindCase(GStringValue("string"), "onStringValue", "onValue"),
	NodeKindCase(selectionSet, "onSelectionSet", "onAny"),
	NodeKindCase(GUnionType(name = "Union", possibleTypes = emptyList()), "onUnionType", "onAbstractType"),
	NodeKindCase(GUnionTypeExtension(name = "Union"), "onUnionTypeExtension", "onTypeExtension"),
	NodeKindCase(GVariableDefinition(name = "variable", type = GTypeRef("Int")), "onVariableDefinition", "onAny"),
	NodeKindCase(GVariableRef("variable"), "onVariableRef", "onValue"),
)

private class OwnHookRecordingVisitor : GValidationVisitor() {

	private val log = HookLog()

	val hookNames: List<String> get() = log.hookNames

	override fun onArgument(argument: GArgument, visit: GValidationVisit) = log.record("onArgument", visit)
	override fun onArgumentDefinition(definition: GArgumentDefinition, visit: GValidationVisit) = log.record("onArgumentDefinition", visit)
	override fun onBooleanValue(value: GBooleanValue, visit: GValidationVisit) = log.record("onBooleanValue", visit)
	override fun onDirective(directive: GDirective, visit: GValidationVisit) = log.record("onDirective", visit)
	override fun onDirectiveDefinition(definition: GDirectiveDefinition, visit: GValidationVisit) = log.record("onDirectiveDefinition", visit)
	override fun onDocument(document: GDocument, visit: GValidationVisit) = log.record("onDocument", visit)
	override fun onEnumType(type: GEnumType, visit: GValidationVisit) = log.record("onEnumType", visit)
	override fun onEnumTypeExtension(extension: GEnumTypeExtension, visit: GValidationVisit) = log.record("onEnumTypeExtension", visit)
	override fun onEnumValue(value: GEnumValue, visit: GValidationVisit) = log.record("onEnumValue", visit)
	override fun onEnumValueDefinition(definition: GEnumValueDefinition, visit: GValidationVisit) = log.record("onEnumValueDefinition", visit)
	override fun onFieldDefinition(definition: GFieldDefinition, visit: GValidationVisit) = log.record("onFieldDefinition", visit)
	override fun onFieldSelection(selection: GFieldSelection, visit: GValidationVisit) = log.record("onFieldSelection", visit)
	override fun onFloatValue(value: GFloatValue, visit: GValidationVisit) = log.record("onFloatValue", visit)
	override fun onFragmentDefinition(definition: GFragmentDefinition, visit: GValidationVisit) = log.record("onFragmentDefinition", visit)
	override fun onFragmentSelection(selection: GFragmentSelection, visit: GValidationVisit) = log.record("onFragmentSelection", visit)
	override fun onInlineFragmentSelection(selection: GInlineFragmentSelection, visit: GValidationVisit) = log.record("onInlineFragmentSelection", visit)
	override fun onInputObjectType(type: GInputObjectType, visit: GValidationVisit) = log.record("onInputObjectType", visit)
	override fun onInputObjectTypeExtension(extension: GInputObjectTypeExtension, visit: GValidationVisit) = log.record("onInputObjectTypeExtension", visit)
	override fun onIntValue(value: GIntValue, visit: GValidationVisit) = log.record("onIntValue", visit)
	override fun onInterfaceType(type: GInterfaceType, visit: GValidationVisit) = log.record("onInterfaceType", visit)
	override fun onInterfaceTypeExtension(extension: GInterfaceTypeExtension, visit: GValidationVisit) = log.record("onInterfaceTypeExtension", visit)
	override fun onListTypeRef(ref: GListTypeRef, visit: GValidationVisit) = log.record("onListTypeRef", visit)
	override fun onListValue(value: GListValue, visit: GValidationVisit) = log.record("onListValue", visit)
	override fun onName(name: GName, visit: GValidationVisit) = log.record("onName", visit)
	override fun onNamedTypeRef(ref: GNamedTypeRef, visit: GValidationVisit) = log.record("onNamedTypeRef", visit)
	override fun onNonNullTypeRef(ref: GNonNullTypeRef, visit: GValidationVisit) = log.record("onNonNullTypeRef", visit)
	override fun onNullValue(value: GNullValue, visit: GValidationVisit) = log.record("onNullValue", visit)
	override fun onObjectType(type: GObjectType, visit: GValidationVisit) = log.record("onObjectType", visit)
	override fun onObjectTypeExtension(extension: GObjectTypeExtension, visit: GValidationVisit) = log.record("onObjectTypeExtension", visit)
	override fun onObjectValue(value: GObjectValue, visit: GValidationVisit) = log.record("onObjectValue", visit)
	override fun onOperationDefinition(definition: GOperationDefinition, visit: GValidationVisit) = log.record("onOperationDefinition", visit)
	override fun onOperationTypeDefinition(definition: GOperationTypeDefinition, visit: GValidationVisit) = log.record("onOperationTypeDefinition", visit)
	override fun onScalarType(type: GScalarType, visit: GValidationVisit) = log.record("onScalarType", visit)
	override fun onScalarTypeExtension(extension: GScalarTypeExtension, visit: GValidationVisit) = log.record("onScalarTypeExtension", visit)
	override fun onSchemaDefinition(definition: GSchemaDefinition, visit: GValidationVisit) = log.record("onSchemaDefinition", visit)
	override fun onSchemaExtensionDefinition(definition: GSchemaExtension, visit: GValidationVisit) = log.record("onSchemaExtensionDefinition", visit)
	override fun onSelectionSet(set: GSelectionSet, visit: GValidationVisit) = log.record("onSelectionSet", visit)
	override fun onStringValue(value: GStringValue, visit: GValidationVisit) = log.record("onStringValue", visit)
	override fun onSyntheticNode(node: GNode, visit: GValidationVisit) = log.record("onSyntheticNode", visit)
	override fun onUnionType(type: GUnionType, visit: GValidationVisit) = log.record("onUnionType", visit)
	override fun onUnionTypeExtension(extension: GUnionTypeExtension, visit: GValidationVisit) = log.record("onUnionTypeExtension", visit)
	override fun onVariableDefinition(definition: GVariableDefinition, visit: GValidationVisit) = log.record("onVariableDefinition", visit)
	override fun onVariableRef(ref: GVariableRef, visit: GValidationVisit) = log.record("onVariableRef", visit)
}

// Overrides only the intermediate hooks, so a node reaches whichever of them its own hook forwards to.
private class WiderHookRecordingVisitor : GValidationVisitor() {

	private val log = HookLog()

	val hookNames: List<String> get() = log.hookNames

	override fun onAny(node: GNode, visit: GValidationVisit) = log.record("onAny", visit)

	override fun onAbstractType(type: GAbstractType, visit: GValidationVisit) = log.record("onAbstractType", visit)
	override fun onCompositeType(type: GCompositeType, visit: GValidationVisit) = log.record("onCompositeType", visit)
	override fun onDefinition(definition: GDefinition, visit: GValidationVisit) = log.record("onDefinition", visit)
	override fun onExecutableDefinition(definition: GExecutableDefinition, visit: GValidationVisit) = log.record("onExecutableDefinition", visit)
	override fun onLeafType(type: GLeafType, visit: GValidationVisit) = log.record("onLeafType", visit)
	override fun onNamedType(type: GNamedType, visit: GValidationVisit) = log.record("onNamedType", visit)
	override fun onSelection(selection: GSelection, visit: GValidationVisit) = log.record("onSelection", visit)
	override fun onType(type: GType, visit: GValidationVisit) = log.record("onType", visit)
	override fun onTypeExtension(extension: GTypeExtension, visit: GValidationVisit) = log.record("onTypeExtension", visit)
	override fun onTypeRef(ref: GTypeRef, visit: GValidationVisit) = log.record("onTypeRef", visit)
	override fun onTypeSystemDefinition(definition: GTypeSystemDefinition, visit: GValidationVisit) = log.record("onTypeSystemDefinition", visit)
	override fun onTypeSystemExtension(extension: GTypeSystemExtension, visit: GValidationVisit) = log.record("onTypeSystemExtension", visit)
	override fun onValue(value: GValue, visit: GValidationVisit) = log.record("onValue", visit)
}

private class OnAnyRecordingVisitor : GValidationVisitor() {

	private val log = HookLog()

	val hookNames: List<String> get() = log.hookNames

	override fun onAny(node: GNode, visit: GValidationVisit) = log.record("onAny", visit)
}
