package testing

import io.fluidsonic.graphql.GAbstractType
import io.fluidsonic.graphql.GArgument
import io.fluidsonic.graphql.GArgumentDefinition
import io.fluidsonic.graphql.GBooleanValue
import io.fluidsonic.graphql.GCompositeType
import io.fluidsonic.graphql.GDefinition
import io.fluidsonic.graphql.GDirective
import io.fluidsonic.graphql.GDirectiveDefinition
import io.fluidsonic.graphql.GDirectiveExtension
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GEnumType
import io.fluidsonic.graphql.GEnumTypeExtension
import io.fluidsonic.graphql.GEnumValue
import io.fluidsonic.graphql.GEnumValueDefinition
import io.fluidsonic.graphql.GExecutableDefinition
import io.fluidsonic.graphql.GFieldDefinition
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GFloatValue
import io.fluidsonic.graphql.GFragmentDefinition
import io.fluidsonic.graphql.GFragmentSelection
import io.fluidsonic.graphql.GInlineFragmentSelection
import io.fluidsonic.graphql.GInputObjectType
import io.fluidsonic.graphql.GInputObjectTypeExtension
import io.fluidsonic.graphql.GIntValue
import io.fluidsonic.graphql.GInterfaceType
import io.fluidsonic.graphql.GInterfaceTypeExtension
import io.fluidsonic.graphql.GLeafType
import io.fluidsonic.graphql.GListTypeRef
import io.fluidsonic.graphql.GListValue
import io.fluidsonic.graphql.GName
import io.fluidsonic.graphql.GNamedType
import io.fluidsonic.graphql.GNamedTypeRef
import io.fluidsonic.graphql.GNode
import io.fluidsonic.graphql.GNonNullTypeRef
import io.fluidsonic.graphql.GNullValue
import io.fluidsonic.graphql.GObjectType
import io.fluidsonic.graphql.GObjectTypeExtension
import io.fluidsonic.graphql.GObjectValue
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GOperationTypeDefinition
import io.fluidsonic.graphql.GScalarType
import io.fluidsonic.graphql.GScalarTypeExtension
import io.fluidsonic.graphql.GSchemaDefinition
import io.fluidsonic.graphql.GSchemaExtension
import io.fluidsonic.graphql.GSelection
import io.fluidsonic.graphql.GSelectionSet
import io.fluidsonic.graphql.GStringValue
import io.fluidsonic.graphql.GType
import io.fluidsonic.graphql.GTypeExtension
import io.fluidsonic.graphql.GTypeRef
import io.fluidsonic.graphql.GTypeSystemDefinition
import io.fluidsonic.graphql.GTypeSystemExtension
import io.fluidsonic.graphql.GUnionType
import io.fluidsonic.graphql.GUnionTypeExtension
import io.fluidsonic.graphql.GValue
import io.fluidsonic.graphql.GVariableDefinition
import io.fluidsonic.graphql.GVariableRef
import io.fluidsonic.graphql.Visit
import io.fluidsonic.graphql.Visitor
import io.fluidsonic.graphql.accept
import kotlin.test.Test
import kotlin.test.assertEquals

/**
 * Pins which hook each node kind is dispatched to, for every variant of [Visitor].
 *
 * The assertion observes the hook that actually ran. Checking that a hook of the right name and signature exists —
 * by reflection, or by counting declarations — would accept a hook whose body forwards to a different hook, which is
 * precisely how a dispatch defect looks.
 */
class VisitorDispatchTest {

	@Test
	fun testVisitorDispatchesEveryNodeKindToOnNode() {
		val mismatches = nodeKindCorpus.mapNotNull { case ->
			val visitor = OnNodeRecordingVisitor()
			case.node.accept(visitor)

			describeMismatch(case = case, expectedHookNames = listOf("onNode"), actualHookNames = visitor.hookNames)
		}

		assertEquals(actual = mismatches, expected = emptyList())
	}

	@Test
	fun testTypedVisitorDispatchesEveryNodeKindToItsOwnHook() {
		assertEachNodeKindReachesItsOwnHook { node ->
			val visitor = TypedHookRecordingVisitor()
			node.accept(visitor)

			visitor.hookNames
		}
	}

	@Test
	fun testHierarchicalVisitorDispatchesEveryNodeKindToItsOwnHook() {
		assertEachNodeKindReachesItsOwnHook { node ->
			val visitor = HierarchicalHookRecordingVisitor()
			node.accept(visitor)

			visitor.hookNames
		}
	}

	/**
	 * Pins the category hooks each node kind routes through in a [Visitor.Hierarchical].
	 *
	 * [testHierarchicalVisitorDispatchesEveryNodeKindToItsOwnHook] cannot observe any of this: a subclass overriding
	 * every per-type hook never reaches a category hook at all, so the routes a subclass relies on when it overrides a
	 * category instead are only observable from one that overrides nothing else.
	 */
	@Test
	fun testHierarchicalVisitorRoutesEveryNodeKindThroughItsCategoryHooks() {
		val mismatches = nodeKindCorpus.mapNotNull { case ->
			val visitor = CategoryHookRecordingVisitor()
			case.node.accept(visitor)

			describeMismatch(
				case = case,
				expectedHookNames = expectedCategoryRoutes.getValue(case.expectedHookName),
				actualHookNames = visitor.hookNames,
			)
		}

		assertEquals(actual = mismatches, expected = emptyList())
	}

	// A node kind added later must have its route pinned deliberately rather than silently inherit whichever one its
	// per-type hook happens to forward to, so the table has to name every per-type hook the corpus reaches — and no
	// other, since an entry for a hook no node reaches asserts nothing.
	@Test
	fun testCategoryRouteTablePinsEveryPerTypeHook() {
		assertEquals(
			actual = expectedCategoryRoutes.keys.sorted(),
			expected = nodeKindCorpus.map { case -> case.expectedHookName }.distinct().sorted(),
		)
	}

	private fun assertEachNodeKindReachesItsOwnHook(dispatch: (node: GNode) -> List<String>) {
		val mismatches = nodeKindCorpus.mapNotNull { case ->
			describeMismatch(case = case, expectedHookNames = listOf(case.expectedHookName), actualHookNames = dispatch(case.node))
		}

		assertEquals(actual = mismatches, expected = emptyList())
	}

	private fun describeMismatch(case: NodeKindCase, expectedHookNames: List<String>, actualHookNames: List<String>): String? {
		if (actualHookNames == expectedHookNames) {
			return null
		}

		return "${case.node::class.simpleName}: expected $expectedHookNames but dispatched to $actualHookNames"
	}
}

/** Records the name of every hook that runs, and ends the visit at the hook a node's route terminates in. */
private class HookLog {

	val hookNames = mutableListOf<String>()

	/** Records [hookName] and ends the visit there, so only the visited node is observed. */
	fun record(hookName: String, visit: Visit) {
		hookNames += hookName
		visit.abort()
	}

	/** Records [hookName] and lets the route carry on, so a whole route is observed rather than only its first step. */
	fun record(hookName: String, forwardToBroaderHook: () -> Unit) {
		hookNames += hookName
		forwardToBroaderHook()
	}
}

private class OnNodeRecordingVisitor : Visitor<Nothing?>() {

	private val log = HookLog()

	val hookNames: List<String> get() = log.hookNames

	override fun onNode(node: GNode, data: Nothing?, visit: Visit) = log.record("onNode", visit)
}

private class TypedHookRecordingVisitor : Visitor.Typed<Nothing?>() {

	private val log = HookLog()

	val hookNames: List<String> get() = log.hookNames

	override fun onArgument(argument: GArgument, data: Nothing?, visit: Visit) = log.record("onArgument", visit)
	override fun onArgumentDefinition(definition: GArgumentDefinition, data: Nothing?, visit: Visit) = log.record("onArgumentDefinition", visit)
	override fun onBooleanValue(value: GBooleanValue, data: Nothing?, visit: Visit) = log.record("onBooleanValue", visit)
	override fun onDirective(directive: GDirective, data: Nothing?, visit: Visit) = log.record("onDirective", visit)
	override fun onDirectiveDefinition(definition: GDirectiveDefinition, data: Nothing?, visit: Visit) = log.record("onDirectiveDefinition", visit)
	override fun onDirectiveExtension(extension: GDirectiveExtension, data: Nothing?, visit: Visit) = log.record("onDirectiveExtension", visit)
	override fun onDocument(document: GDocument, data: Nothing?, visit: Visit) = log.record("onDocument", visit)
	override fun onEnumType(type: GEnumType, data: Nothing?, visit: Visit) = log.record("onEnumType", visit)
	override fun onEnumTypeExtension(extension: GEnumTypeExtension, data: Nothing?, visit: Visit) = log.record("onEnumTypeExtension", visit)
	override fun onEnumValue(value: GEnumValue, data: Nothing?, visit: Visit) = log.record("onEnumValue", visit)
	override fun onEnumValueDefinition(definition: GEnumValueDefinition, data: Nothing?, visit: Visit) = log.record("onEnumValueDefinition", visit)
	override fun onFieldDefinition(definition: GFieldDefinition, data: Nothing?, visit: Visit) = log.record("onFieldDefinition", visit)
	override fun onFieldSelection(selection: GFieldSelection, data: Nothing?, visit: Visit) = log.record("onFieldSelection", visit)
	override fun onFloatValue(value: GFloatValue, data: Nothing?, visit: Visit) = log.record("onFloatValue", visit)
	override fun onFragmentDefinition(definition: GFragmentDefinition, data: Nothing?, visit: Visit) = log.record("onFragmentDefinition", visit)
	override fun onFragmentSelection(selection: GFragmentSelection, data: Nothing?, visit: Visit) = log.record("onFragmentSelection", visit)
	override fun onInlineFragmentSelection(selection: GInlineFragmentSelection, data: Nothing?, visit: Visit) = log.record("onInlineFragmentSelection", visit)
	override fun onInputObjectType(type: GInputObjectType, data: Nothing?, visit: Visit) = log.record("onInputObjectType", visit)
	override fun onInputObjectTypeExtension(extension: GInputObjectTypeExtension, data: Nothing?, visit: Visit) = log.record("onInputObjectTypeExtension", visit)
	override fun onIntValue(value: GIntValue, data: Nothing?, visit: Visit) = log.record("onIntValue", visit)
	override fun onInterfaceType(type: GInterfaceType, data: Nothing?, visit: Visit) = log.record("onInterfaceType", visit)
	override fun onInterfaceTypeExtension(extension: GInterfaceTypeExtension, data: Nothing?, visit: Visit) = log.record("onInterfaceTypeExtension", visit)
	override fun onListTypeRef(ref: GListTypeRef, data: Nothing?, visit: Visit) = log.record("onListTypeRef", visit)
	override fun onListValue(value: GListValue, data: Nothing?, visit: Visit) = log.record("onListValue", visit)
	override fun onName(name: GName, data: Nothing?, visit: Visit) = log.record("onName", visit)
	override fun onNamedTypeRef(ref: GNamedTypeRef, data: Nothing?, visit: Visit) = log.record("onNamedTypeRef", visit)
	override fun onNonNullTypeRef(ref: GNonNullTypeRef, data: Nothing?, visit: Visit) = log.record("onNonNullTypeRef", visit)
	override fun onNullValue(value: GNullValue, data: Nothing?, visit: Visit) = log.record("onNullValue", visit)
	override fun onObjectType(type: GObjectType, data: Nothing?, visit: Visit) = log.record("onObjectType", visit)
	override fun onObjectTypeExtension(extension: GObjectTypeExtension, data: Nothing?, visit: Visit) = log.record("onObjectTypeExtension", visit)
	override fun onObjectValue(value: GObjectValue, data: Nothing?, visit: Visit) = log.record("onObjectValue", visit)
	override fun onOperationDefinition(definition: GOperationDefinition, data: Nothing?, visit: Visit) = log.record("onOperationDefinition", visit)
	override fun onOperationTypeDefinition(definition: GOperationTypeDefinition, data: Nothing?, visit: Visit) = log.record("onOperationTypeDefinition", visit)
	override fun onScalarType(type: GScalarType, data: Nothing?, visit: Visit) = log.record("onScalarType", visit)
	override fun onScalarTypeExtension(extension: GScalarTypeExtension, data: Nothing?, visit: Visit) = log.record("onScalarTypeExtension", visit)
	override fun onSchemaDefinition(definition: GSchemaDefinition, data: Nothing?, visit: Visit) = log.record("onSchemaDefinition", visit)
	override fun onSchemaExtensionDefinition(definition: GSchemaExtension, data: Nothing?, visit: Visit) = log.record("onSchemaExtensionDefinition", visit)
	override fun onSelectionSet(set: GSelectionSet, data: Nothing?, visit: Visit) = log.record("onSelectionSet", visit)
	override fun onStringValue(value: GStringValue, data: Nothing?, visit: Visit) = log.record("onStringValue", visit)
	override fun onSyntheticNode(node: GNode, data: Nothing?, visit: Visit) = log.record("onSyntheticNode", visit)
	override fun onUnionType(type: GUnionType, data: Nothing?, visit: Visit) = log.record("onUnionType", visit)
	override fun onUnionTypeExtension(extension: GUnionTypeExtension, data: Nothing?, visit: Visit) = log.record("onUnionTypeExtension", visit)
	override fun onVariableDefinition(definition: GVariableDefinition, data: Nothing?, visit: Visit) = log.record("onVariableDefinition", visit)
	override fun onVariableRef(ref: GVariableRef, data: Nothing?, visit: Visit) = log.record("onVariableRef", visit)
}

/**
 * Records the route a [Visitor.Hierarchical] takes for a node, one category hook at a time.
 *
 * Overrides the category hooks only — never a per-type hook — which is what leaves the per-type routes in place to be
 * observed. Each override forwards to the next broader hook, so the whole route comes out rather than only its first
 * step, and every route ends in [onAny], which ends the visit.
 */
private class CategoryHookRecordingVisitor : Visitor.Hierarchical<Nothing?>() {

	private val log = HookLog()

	val hookNames: List<String> get() = log.hookNames

	override fun onAny(node: GNode, data: Nothing?, visit: Visit) = log.record("onAny", visit)

	override fun onAbstractType(type: GAbstractType, data: Nothing?, visit: Visit) = log.record("onAbstractType") { super.onAbstractType(type, data, visit) }

	override fun onCompositeType(type: GCompositeType, data: Nothing?, visit: Visit) = log.record("onCompositeType") { super.onCompositeType(type, data, visit) }

	override fun onDefinition(definition: GDefinition, data: Nothing?, visit: Visit) = log.record("onDefinition") { super.onDefinition(definition, data, visit) }

	override fun onExecutableDefinition(definition: GExecutableDefinition, data: Nothing?, visit: Visit) =
		log.record("onExecutableDefinition") { super.onExecutableDefinition(definition, data, visit) }

	override fun onLeafType(type: GLeafType, data: Nothing?, visit: Visit) = log.record("onLeafType") { super.onLeafType(type, data, visit) }

	override fun onNamedType(type: GNamedType, data: Nothing?, visit: Visit) = log.record("onNamedType") { super.onNamedType(type, data, visit) }

	override fun onSelection(selection: GSelection, data: Nothing?, visit: Visit) = log.record("onSelection") { super.onSelection(selection, data, visit) }

	override fun onType(type: GType, data: Nothing?, visit: Visit) = log.record("onType") { super.onType(type, data, visit) }

	override fun onTypeExtension(extension: GTypeExtension, data: Nothing?, visit: Visit) =
		log.record("onTypeExtension") { super.onTypeExtension(extension, data, visit) }

	override fun onTypeRef(ref: GTypeRef, data: Nothing?, visit: Visit) = log.record("onTypeRef") { super.onTypeRef(ref, data, visit) }

	override fun onTypeSystemDefinition(definition: GTypeSystemDefinition, data: Nothing?, visit: Visit) =
		log.record("onTypeSystemDefinition") { super.onTypeSystemDefinition(definition, data, visit) }

	override fun onTypeSystemExtension(extension: GTypeSystemExtension, data: Nothing?, visit: Visit) =
		log.record("onTypeSystemExtension") { super.onTypeSystemExtension(extension, data, visit) }

	override fun onValue(value: GValue, data: Nothing?, visit: Visit) = log.record("onValue") { super.onValue(value, data, visit) }
}

/**
 * The category hooks each per-type hook of [Visitor.Hierarchical] routes through, entry point first.
 *
 * Keyed by the per-type hook a node kind reaches, because that hook alone decides the route — every node kind sharing
 * a per-type hook shares its route. Two entries are counter-intuitive and are why the table is spelled out here rather
 * than derived from anything: `onScalarType` enters at `onNamedType`, so a subclass overriding `onLeafType` catches
 * enum types but not scalar types; and the `…Definition` hooks for nodes that are not type-system definitions —
 * argument, enum-value, field, operation-type and variable definitions — enter at `onAny`, bypassing `onDefinition`.
 */
private val expectedCategoryRoutes: Map<String, List<String>> = categoryRouteTable()

/**
 * The route from each category hook of [Visitor.Hierarchical] up to `onAny`, which every route ends in.
 *
 * One object rather than a series of top-level properties, so that the declaration order these depend on is contained
 * and visible in one place.
 */
private object CategoryRoutes {

	val fromAny = listOf("onAny")
	val fromDefinition = listOf("onDefinition") + fromAny
	val fromTypeSystemDefinition = listOf("onTypeSystemDefinition") + fromDefinition
	val fromType = listOf("onType") + fromTypeSystemDefinition
	val fromNamedType = listOf("onNamedType") + fromType
	val fromCompositeType = listOf("onCompositeType") + fromNamedType
	val fromAbstractType = listOf("onAbstractType") + fromCompositeType
	val fromLeafType = listOf("onLeafType") + fromNamedType
	val fromTypeSystemExtension = listOf("onTypeSystemExtension") + fromDefinition
	val fromTypeExtension = listOf("onTypeExtension") + fromTypeSystemExtension
	val fromExecutableDefinition = listOf("onExecutableDefinition") + fromDefinition
	val fromSelection = listOf("onSelection") + fromAny
	val fromTypeRef = listOf("onTypeRef") + fromAny
	val fromValue = listOf("onValue") + fromAny
}

private fun categoryRouteTable(): Map<String, List<String>> = with(CategoryRoutes) {
	mapOf(
		"onArgument" to fromAny,
		"onArgumentDefinition" to fromAny,
		"onBooleanValue" to fromValue,
		"onDirective" to fromAny,
		"onDirectiveDefinition" to fromTypeSystemDefinition,
		"onDirectiveExtension" to fromTypeSystemExtension,
		"onDocument" to fromAny,
		"onEnumType" to fromLeafType,
		"onEnumTypeExtension" to fromTypeExtension,
		"onEnumValue" to fromValue,
		"onEnumValueDefinition" to fromAny,
		"onFieldDefinition" to fromAny,
		"onFieldSelection" to fromSelection,
		"onFloatValue" to fromValue,
		"onFragmentDefinition" to fromExecutableDefinition,
		"onFragmentSelection" to fromSelection,
		"onInlineFragmentSelection" to fromSelection,
		"onInputObjectType" to fromNamedType,
		"onInputObjectTypeExtension" to fromTypeExtension,
		"onIntValue" to fromValue,
		"onInterfaceType" to fromAbstractType,
		"onInterfaceTypeExtension" to fromTypeExtension,
		"onListTypeRef" to fromTypeRef,
		"onListValue" to fromValue,
		"onName" to fromAny,
		"onNamedTypeRef" to fromTypeRef,
		"onNonNullTypeRef" to fromTypeRef,
		"onNullValue" to fromValue,
		"onObjectType" to fromCompositeType,
		"onObjectTypeExtension" to fromTypeExtension,
		"onObjectValue" to fromValue,
		"onOperationDefinition" to fromExecutableDefinition,
		"onOperationTypeDefinition" to fromAny,
		"onScalarType" to fromNamedType,
		"onScalarTypeExtension" to fromTypeExtension,
		"onSchemaDefinition" to fromTypeSystemDefinition,
		"onSchemaExtensionDefinition" to fromTypeSystemExtension,
		"onSelectionSet" to fromAny,
		"onStringValue" to fromValue,
		"onSyntheticNode" to fromAny,
		"onUnionType" to fromAbstractType,
		"onUnionTypeExtension" to fromTypeExtension,
		"onVariableDefinition" to fromAny,
		"onVariableRef" to fromValue,
	)
}

private class HierarchicalHookRecordingVisitor : Visitor.Hierarchical<Nothing?>() {

	private val log = HookLog()

	val hookNames: List<String> get() = log.hookNames

	override fun onAny(node: GNode, data: Nothing?, visit: Visit) = log.record("onAny", visit)

	override fun onArgument(argument: GArgument, data: Nothing?, visit: Visit) = log.record("onArgument", visit)
	override fun onArgumentDefinition(definition: GArgumentDefinition, data: Nothing?, visit: Visit) = log.record("onArgumentDefinition", visit)
	override fun onBooleanValue(value: GBooleanValue, data: Nothing?, visit: Visit) = log.record("onBooleanValue", visit)
	override fun onDirective(directive: GDirective, data: Nothing?, visit: Visit) = log.record("onDirective", visit)
	override fun onDirectiveDefinition(definition: GDirectiveDefinition, data: Nothing?, visit: Visit) = log.record("onDirectiveDefinition", visit)
	override fun onDirectiveExtension(extension: GDirectiveExtension, data: Nothing?, visit: Visit) = log.record("onDirectiveExtension", visit)
	override fun onDocument(document: GDocument, data: Nothing?, visit: Visit) = log.record("onDocument", visit)
	override fun onEnumType(type: GEnumType, data: Nothing?, visit: Visit) = log.record("onEnumType", visit)
	override fun onEnumTypeExtension(extension: GEnumTypeExtension, data: Nothing?, visit: Visit) = log.record("onEnumTypeExtension", visit)
	override fun onEnumValue(value: GEnumValue, data: Nothing?, visit: Visit) = log.record("onEnumValue", visit)
	override fun onEnumValueDefinition(definition: GEnumValueDefinition, data: Nothing?, visit: Visit) = log.record("onEnumValueDefinition", visit)
	override fun onFieldDefinition(definition: GFieldDefinition, data: Nothing?, visit: Visit) = log.record("onFieldDefinition", visit)
	override fun onFieldSelection(selection: GFieldSelection, data: Nothing?, visit: Visit) = log.record("onFieldSelection", visit)
	override fun onFloatValue(value: GFloatValue, data: Nothing?, visit: Visit) = log.record("onFloatValue", visit)
	override fun onFragmentDefinition(definition: GFragmentDefinition, data: Nothing?, visit: Visit) = log.record("onFragmentDefinition", visit)
	override fun onFragmentSelection(selection: GFragmentSelection, data: Nothing?, visit: Visit) = log.record("onFragmentSelection", visit)
	override fun onInlineFragmentSelection(selection: GInlineFragmentSelection, data: Nothing?, visit: Visit) = log.record("onInlineFragmentSelection", visit)
	override fun onInputObjectType(type: GInputObjectType, data: Nothing?, visit: Visit) = log.record("onInputObjectType", visit)
	override fun onInputObjectTypeExtension(extension: GInputObjectTypeExtension, data: Nothing?, visit: Visit) = log.record("onInputObjectTypeExtension", visit)
	override fun onIntValue(value: GIntValue, data: Nothing?, visit: Visit) = log.record("onIntValue", visit)
	override fun onInterfaceType(type: GInterfaceType, data: Nothing?, visit: Visit) = log.record("onInterfaceType", visit)
	override fun onInterfaceTypeExtension(extension: GInterfaceTypeExtension, data: Nothing?, visit: Visit) = log.record("onInterfaceTypeExtension", visit)
	override fun onListTypeRef(ref: GListTypeRef, data: Nothing?, visit: Visit) = log.record("onListTypeRef", visit)
	override fun onListValue(value: GListValue, data: Nothing?, visit: Visit) = log.record("onListValue", visit)
	override fun onName(name: GName, data: Nothing?, visit: Visit) = log.record("onName", visit)
	override fun onNamedTypeRef(ref: GNamedTypeRef, data: Nothing?, visit: Visit) = log.record("onNamedTypeRef", visit)
	override fun onNonNullTypeRef(ref: GNonNullTypeRef, data: Nothing?, visit: Visit) = log.record("onNonNullTypeRef", visit)
	override fun onNullValue(value: GNullValue, data: Nothing?, visit: Visit) = log.record("onNullValue", visit)
	override fun onObjectType(type: GObjectType, data: Nothing?, visit: Visit) = log.record("onObjectType", visit)
	override fun onObjectTypeExtension(extension: GObjectTypeExtension, data: Nothing?, visit: Visit) = log.record("onObjectTypeExtension", visit)
	override fun onObjectValue(value: GObjectValue, data: Nothing?, visit: Visit) = log.record("onObjectValue", visit)
	override fun onOperationDefinition(definition: GOperationDefinition, data: Nothing?, visit: Visit) = log.record("onOperationDefinition", visit)
	override fun onOperationTypeDefinition(definition: GOperationTypeDefinition, data: Nothing?, visit: Visit) = log.record("onOperationTypeDefinition", visit)
	override fun onScalarType(type: GScalarType, data: Nothing?, visit: Visit) = log.record("onScalarType", visit)
	override fun onScalarTypeExtension(extension: GScalarTypeExtension, data: Nothing?, visit: Visit) = log.record("onScalarTypeExtension", visit)
	override fun onSchemaDefinition(definition: GSchemaDefinition, data: Nothing?, visit: Visit) = log.record("onSchemaDefinition", visit)
	override fun onSchemaExtensionDefinition(definition: GSchemaExtension, data: Nothing?, visit: Visit) = log.record("onSchemaExtensionDefinition", visit)
	override fun onSelectionSet(set: GSelectionSet, data: Nothing?, visit: Visit) = log.record("onSelectionSet", visit)
	override fun onStringValue(value: GStringValue, data: Nothing?, visit: Visit) = log.record("onStringValue", visit)
	override fun onSyntheticNode(node: GNode, data: Nothing?, visit: Visit) = log.record("onSyntheticNode", visit)
	override fun onUnionType(type: GUnionType, data: Nothing?, visit: Visit) = log.record("onUnionType", visit)
	override fun onUnionTypeExtension(extension: GUnionTypeExtension, data: Nothing?, visit: Visit) = log.record("onUnionTypeExtension", visit)
	override fun onVariableDefinition(definition: GVariableDefinition, data: Nothing?, visit: Visit) = log.record("onVariableDefinition", visit)
	override fun onVariableRef(ref: GVariableRef, data: Nothing?, visit: Visit) = log.record("onVariableRef", visit)
}
