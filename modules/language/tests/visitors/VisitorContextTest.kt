package testing
import io.fluidsonic.graphql.GArgument
import io.fluidsonic.graphql.GArgumentDefinition
import io.fluidsonic.graphql.GCustomScalarType
import io.fluidsonic.graphql.GDirective
import io.fluidsonic.graphql.GDirectiveDefinition
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldDefinition
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GFragmentDefinition
import io.fluidsonic.graphql.GFragmentSelection
import io.fluidsonic.graphql.GInlineFragmentSelection
import io.fluidsonic.graphql.GInputObjectType
import io.fluidsonic.graphql.GListType
import io.fluidsonic.graphql.GNamedTypeRef
import io.fluidsonic.graphql.GNode
import io.fluidsonic.graphql.GNonNullType
import io.fluidsonic.graphql.GObjectValue
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GOperationType
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GSelection
import io.fluidsonic.graphql.GSelectionSet
import io.fluidsonic.graphql.GStringValue
import io.fluidsonic.graphql.GType
import io.fluidsonic.graphql.Visit
import io.fluidsonic.graphql.Visitor
import io.fluidsonic.graphql.VisitorContext
import io.fluidsonic.graphql.accept
import io.fluidsonic.graphql.contextualize
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class VisitorContextTest {

	// FIXME We only test GArgument for now. Add more cases.
	@Test
	fun testProvidesCorrectInformation() {
		val stringValue = GStringValue("value")
		val stringArgument = GArgument(name = "string", value = stringValue)
		val scalarObjectValue = GObjectValue(listOf(stringArgument))
		val scalarArgument = GArgument(name = "scalar", value = scalarObjectValue)
		val objectValue = GObjectValue(listOf(stringArgument, scalarArgument))
		val inputArgument = GArgument(name = "input", value = objectValue)
		val directive = GDirective(name = "directive", arguments = listOf(stringArgument, inputArgument))
		val fieldSelection = GFieldSelection(name = "field", arguments = listOf(stringArgument, inputArgument))
		val fragmentSelection = GFragmentSelection(name = "fragment")
		val selectionSet = GSelectionSet(selections = listOf(fieldSelection, fragmentSelection))
		val operationDefinition = GOperationDefinition(type = GOperationType.query, selectionSet = selectionSet, directives = listOf(directive))

		// A fragment definition is the only thing that populates `relatedFragmentDefinition`, and a selection set
		// nested in another the only thing that populates `relatedParentSelectionSet` — hence the inline fragment.
		val fragmentFieldSelection = GFieldSelection(name = "field")
		val inlineFragmentSelectionSet = GSelectionSet(selections = listOf(fragmentFieldSelection))
		val inlineFragmentSelection = GInlineFragmentSelection(selectionSet = inlineFragmentSelectionSet, typeCondition = null)
		val fragmentSelectionSet = GSelectionSet(selections = listOf(inlineFragmentSelection))
		val fragmentTypeCondition = GNamedTypeRef("Query")
		val fragmentDefinition = GFragmentDefinition(
			name = "fragment",
			typeCondition = fragmentTypeCondition,
			selectionSet = fragmentSelectionSet,
		)
		val document = GDocument(definitions = listOf(operationDefinition, fragmentDefinition))

		/*
		 * query @directive(string: "value", input: { string: "value", scalar: { string: "value" } }) {
		 *    field(string: "value", input: { string: "value", scalar: { string: "value" } })
		 *    ...fragment
		 * }
		 *
		 * fragment fragment on Query {
		 *    ... { field }
		 * }
		 */

		val schema = GSchema.parse(
			"""
			|directive @directive(string: String!, input: Input!) on QUERY
			|scalar Scalar
			|input Input { string: String!, scalar: Scalar }
			|type Query { field(string: String!, input: Input!): String! }
			""".trimMargin(),
		).valueWithoutErrorsOrThrow()

		val directiveDefinition = schema.directiveDefinition("directive")!!
		val directiveStringArgumentDefinition = directiveDefinition.argumentDefinition("string")!!
		val directiveInputArgumentDefinition = directiveDefinition.argumentDefinition("input")!!
		val queryType = schema.rootTypeForOperationType(GOperationType.query)!!
		val inputType = schema.resolveType("Input") as GInputObjectType
		val scalarType = schema.resolveType("Scalar") as GCustomScalarType
		val fieldDefinition = queryType.fieldDefinition("field")!!
		val fieldStringArgumentDefinition = fieldDefinition.argumentDefinition("string")!!
		val fieldInputArgumentDefinition = fieldDefinition.argumentDefinition("input")!!
		val inputScalarArgumentDefinition = inputType.argumentDefinition("scalar")!!
		val inputStringArgumentDefinition = inputType.argumentDefinition("string")!!
		val nonNullInputType = GNonNullType(inputType)

		// The schema's own `String`, not a fresh `GStringType()`: every captured node is compared by identity, and
		// only the non-null wrapper around it is exempt (see `equalsResolvedType`).
		val nonNullStringType = GNonNullType(schema.resolveType("String")!!)

		val context = CapturingContext(document, schema)
		document.accept(CapturingVisitor().contextualize(context))

		val actualElements = context.elements
		val expectedElements = listOf(
			CapturedElement(
				node = document,
			),
			CapturedElement(
				node = operationDefinition,
				parentNode = document,
				relatedOperationDefinition = operationDefinition,
				relatedType = queryType,
			),
			CapturedElement(
				node = directive,
				parentNode = operationDefinition,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
			),
			CapturedElement(
				node = directive.nameNode,
				parentNode = directive,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
			),
			CapturedElement(
				node = stringArgument,
				parentNode = directive,
				relatedArgumentDefinition = directiveStringArgumentDefinition,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = stringArgument.nameNode,
				parentNode = stringArgument,
				relatedArgumentDefinition = directiveStringArgumentDefinition,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = stringValue,
				parentNode = stringArgument,
				relatedArgumentDefinition = directiveStringArgumentDefinition,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = inputArgument,
				parentNode = directive,
				relatedArgumentDefinition = directiveInputArgumentDefinition,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedType = nonNullInputType,
			),
			CapturedElement(
				node = inputArgument.nameNode,
				parentNode = inputArgument,
				relatedArgumentDefinition = directiveInputArgumentDefinition,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedType = nonNullInputType,
			),
			CapturedElement(
				node = objectValue,
				parentNode = inputArgument,
				relatedArgumentDefinition = directiveInputArgumentDefinition,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedType = nonNullInputType,
			),
			CapturedElement(
				node = stringArgument,
				parentNode = objectValue,
				relatedArgumentDefinition = inputStringArgumentDefinition,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = inputType,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = stringArgument.nameNode,
				parentNode = stringArgument,
				relatedArgumentDefinition = inputStringArgumentDefinition,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = inputType,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = stringValue,
				parentNode = stringArgument,
				relatedArgumentDefinition = inputStringArgumentDefinition,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = inputType,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = scalarArgument,
				parentNode = objectValue,
				relatedArgumentDefinition = inputScalarArgumentDefinition,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = inputType,
				relatedType = scalarType,
			),
			CapturedElement(
				node = scalarArgument.nameNode,
				parentNode = scalarArgument,
				relatedArgumentDefinition = inputScalarArgumentDefinition,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = inputType,
				relatedType = scalarType,
			),
			CapturedElement(
				node = scalarObjectValue,
				parentNode = scalarArgument,
				relatedArgumentDefinition = inputScalarArgumentDefinition,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = inputType,
				relatedType = scalarType,
			),
			CapturedElement(
				node = stringArgument,
				parentNode = scalarObjectValue,
				relatedArgumentDefinition = null,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = scalarType,
			),
			CapturedElement(
				node = stringArgument.nameNode,
				parentNode = stringArgument,
				relatedArgumentDefinition = null,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = scalarType,
			),
			CapturedElement(
				node = stringValue,
				parentNode = stringArgument,
				relatedArgumentDefinition = null,
				relatedDirective = directive,
				relatedDirectiveDefinition = directiveDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = scalarType,
			),
			CapturedElement(
				node = selectionSet,
				parentNode = operationDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = queryType,
				relatedSelectionSet = selectionSet,
			),
			CapturedElement(
				node = fieldSelection,
				parentNode = selectionSet,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = queryType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = fieldSelection.nameNode,
				parentNode = fieldSelection,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = queryType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = stringArgument,
				parentNode = fieldSelection,
				relatedArgumentDefinition = fieldStringArgumentDefinition,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = queryType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = stringArgument.nameNode,
				parentNode = stringArgument,
				relatedArgumentDefinition = fieldStringArgumentDefinition,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = queryType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = stringValue,
				parentNode = stringArgument,
				relatedArgumentDefinition = fieldStringArgumentDefinition,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = queryType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = inputArgument,
				parentNode = fieldSelection,
				relatedArgumentDefinition = fieldInputArgumentDefinition,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = queryType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
				relatedType = nonNullInputType,
			),
			CapturedElement(
				node = inputArgument.nameNode,
				parentNode = inputArgument,
				relatedArgumentDefinition = fieldInputArgumentDefinition,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = queryType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
				relatedType = nonNullInputType,
			),
			CapturedElement(
				node = objectValue,
				parentNode = inputArgument,
				relatedArgumentDefinition = fieldInputArgumentDefinition,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = queryType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
				relatedType = nonNullInputType,
			),
			CapturedElement(
				node = stringArgument,
				parentNode = objectValue,
				relatedArgumentDefinition = inputStringArgumentDefinition,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = inputType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = stringArgument.nameNode,
				parentNode = stringArgument,
				relatedArgumentDefinition = inputStringArgumentDefinition,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = inputType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = stringValue,
				parentNode = stringArgument,
				relatedArgumentDefinition = inputStringArgumentDefinition,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = inputType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = scalarArgument,
				parentNode = objectValue,
				relatedArgumentDefinition = inputScalarArgumentDefinition,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = inputType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
				relatedType = scalarType,
			),
			CapturedElement(
				node = scalarArgument.nameNode,
				parentNode = scalarArgument,
				relatedArgumentDefinition = inputScalarArgumentDefinition,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = inputType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
				relatedType = scalarType,
			),
			CapturedElement(
				node = scalarObjectValue,
				parentNode = scalarArgument,
				relatedArgumentDefinition = inputScalarArgumentDefinition,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = inputType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
				relatedType = scalarType,
			),
			CapturedElement(
				node = stringArgument,
				parentNode = scalarObjectValue,
				relatedArgumentDefinition = null,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = scalarType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
			),
			CapturedElement(
				node = stringArgument.nameNode,
				parentNode = stringArgument,
				relatedArgumentDefinition = null,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = scalarType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
			),
			CapturedElement(
				node = stringValue,
				parentNode = stringArgument,
				relatedArgumentDefinition = null,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fieldSelection,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = scalarType,
				relatedSelection = fieldSelection,
				relatedSelectionSet = selectionSet,
			),
			CapturedElement(
				node = fragmentSelection,
				parentNode = selectionSet,
				relatedFragmentDefinition = fragmentDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = queryType,
				relatedSelection = fragmentSelection,
				relatedSelectionSet = selectionSet,
				relatedType = queryType,
			),
			CapturedElement(
				node = fragmentSelection.nameNode,
				parentNode = fragmentSelection,
				relatedFragmentDefinition = fragmentDefinition,
				relatedOperationDefinition = operationDefinition,
				relatedParentType = queryType,
				relatedSelection = fragmentSelection,
				relatedSelectionSet = selectionSet,
				relatedType = queryType,
			),
			CapturedElement(
				node = fragmentDefinition,
				parentNode = document,
				relatedFragmentDefinition = fragmentDefinition,
				relatedParentType = queryType,
				relatedType = queryType,
			),
			CapturedElement(
				node = fragmentDefinition.nameNode,
				parentNode = fragmentDefinition,
				relatedFragmentDefinition = fragmentDefinition,
				relatedParentType = queryType,
				relatedType = queryType,
			),
			CapturedElement(
				node = fragmentTypeCondition,
				parentNode = fragmentDefinition,
				relatedFragmentDefinition = fragmentDefinition,
				relatedParentType = queryType,
				relatedType = queryType,
			),
			CapturedElement(
				node = fragmentTypeCondition.nameNode,
				parentNode = fragmentTypeCondition,
				relatedFragmentDefinition = fragmentDefinition,
				relatedParentType = queryType,
				relatedType = queryType,
			),
			CapturedElement(
				node = fragmentSelectionSet,
				parentNode = fragmentDefinition,
				relatedFragmentDefinition = fragmentDefinition,
				relatedParentType = queryType,
				relatedSelectionSet = fragmentSelectionSet,
			),
			// An inline fragment clears `relatedFragmentDefinition`, so nothing below it belongs to the fragment
			// definition it is written in.
			CapturedElement(
				node = inlineFragmentSelection,
				parentNode = fragmentSelectionSet,
				relatedParentType = queryType,
				relatedSelection = inlineFragmentSelection,
				relatedSelectionSet = fragmentSelectionSet,
				relatedType = queryType,
			),
			CapturedElement(
				node = inlineFragmentSelectionSet,
				parentNode = inlineFragmentSelection,
				relatedParentSelectionSet = fragmentSelectionSet,
				relatedParentType = queryType,
				relatedSelection = inlineFragmentSelection,
				relatedSelectionSet = inlineFragmentSelectionSet,
			),
			CapturedElement(
				node = fragmentFieldSelection,
				parentNode = inlineFragmentSelectionSet,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fragmentFieldSelection,
				relatedParentSelectionSet = fragmentSelectionSet,
				relatedParentType = queryType,
				relatedSelection = fragmentFieldSelection,
				relatedSelectionSet = inlineFragmentSelectionSet,
				relatedType = nonNullStringType,
			),
			CapturedElement(
				node = fragmentFieldSelection.nameNode,
				parentNode = fragmentFieldSelection,
				relatedFieldDefinition = fieldDefinition,
				relatedFieldSelection = fragmentFieldSelection,
				relatedParentSelectionSet = fragmentSelectionSet,
				relatedParentType = queryType,
				relatedSelection = fragmentFieldSelection,
				relatedSelectionSet = inlineFragmentSelectionSet,
				relatedType = nonNullStringType,
			),
		)

		// Two context members are only ever populated by a fragment and by a nested selection set. Without them in the
		// fixture the golden above would assert them absent everywhere and pass however broken they were.
		assertTrue(
			actualElements.any { it.relatedFragmentDefinition !== null },
			"The fixture must reach a node with a related fragment definition.",
		)
		assertTrue(
			actualElements.any { it.relatedParentSelectionSet !== null },
			"The fixture must reach a node with a related parent selection set.",
		)

		assertEquals(expected = expectedElements, actual = actualElements)
	}

	// `relatedSelectionSet` was assigned on entering a selection set but never restored on leaving it, so it
	// leaked out of the first selection set visited and every later sibling saw it as its parent.
	//
	// Two sibling operations are the smallest fixture that shows this. The golden test above has a single
	// selection set, which is precisely why the bug survived: with one selection set there is nothing to leak into.
	@Test
	fun testRestoresRelatedSelectionSetBetweenSiblingDefinitions() {
		val document = GDocument.parse(
			"""
			|query A { field }
			|query B { field }
			""".trimMargin(),
		).valueWithoutErrorsOrThrow()

		val schema = GSchema.parse("type Query { field: String }").valueWithoutErrorsOrThrow()

		val parentSelectionSets = mutableListOf<GSelectionSet?>()
		val visitor = object : Visitor<VisitorContext>() {

			override fun onNode(node: GNode, data: VisitorContext, visit: Visit) {
				if (node is GSelectionSet) {
					parentSelectionSets += data.relatedParentSelectionSet
				}
			}
		}

		document.accept(visitor.contextualize(VisitorContext(document, schema)))

		assertEquals(
			actual = parentSelectionSets,
			expected = listOf<GSelectionSet?>(null, null),
			message = "Each operation's top-level selection set is a root, so neither has a parent selection set.",
		)
	}

	@Suppress("EqualsOrHashCode")
	private data class CapturedElement(
		val node: GNode,
		val parentNode: GNode? = null,
		val relatedArgumentDefinition: GArgumentDefinition? = null,
		val relatedDirective: GDirective? = null,
		val relatedDirectiveDefinition: GDirectiveDefinition? = null,
		val relatedFieldDefinition: GFieldDefinition? = null,
		val relatedFieldSelection: GFieldSelection? = null,
		val relatedFragmentDefinition: GFragmentDefinition? = null,
		val relatedOperationDefinition: GOperationDefinition? = null,
		val relatedParentSelectionSet: GSelectionSet? = null,
		val relatedParentType: GType? = null,
		val relatedSelection: GSelection? = null,
		val relatedSelectionSet: GSelectionSet? = null,
		val relatedType: GType? = null,
	) {

		override fun equals(other: Any?): Boolean {
			if (this === other) return true
			if (other !is CapturedElement) return false

			if (node !== other.node) return false
			if (parentNode !== other.parentNode) return false
			if (relatedArgumentDefinition !== other.relatedArgumentDefinition) return false
			if (relatedDirective !== other.relatedDirective) return false
			if (relatedDirectiveDefinition !== other.relatedDirectiveDefinition) return false
			if (relatedFieldDefinition !== other.relatedFieldDefinition) return false
			if (relatedFieldSelection !== other.relatedFieldSelection) return false
			if (relatedFragmentDefinition !== other.relatedFragmentDefinition) return false
			if (relatedOperationDefinition !== other.relatedOperationDefinition) return false
			if (relatedParentSelectionSet !== other.relatedParentSelectionSet) return false
			if (!relatedParentType.equalsResolvedType(other.relatedParentType)) return false
			if (relatedSelection !== other.relatedSelection) return false
			if (relatedSelectionSet !== other.relatedSelectionSet) return false
			if (!relatedType.equalsResolvedType(other.relatedType)) return false

			return true
		}

		override fun toString(): String = "CapturedElement(\n" +
			"\tnode=${identityOf(node)}, \n" +
			parentNode?.let { "\tparentNode=${identityOf(parentNode)}, \n" }.orEmpty() +
			relatedArgumentDefinition?.let { "\trelatedArgumentDefinition=${identityOf(relatedArgumentDefinition)}, \n" }.orEmpty() +
			relatedDirective?.let { "\trelatedDirective=${identityOf(relatedDirective)}, \n" }.orEmpty() +
			relatedDirectiveDefinition?.let { "\trelatedDirectiveDefinition=${identityOf(relatedDirectiveDefinition)}, \n" }.orEmpty() +
			relatedFieldDefinition?.let { "\trelatedFieldDefinition=${identityOf(relatedFieldDefinition)}, \n" }.orEmpty() +
			relatedFieldSelection?.let { "\trelatedFieldSelection=${identityOf(relatedFieldSelection)}, \n" }.orEmpty() +
			relatedFragmentDefinition?.let { "\trelatedFragmentDefinition=${identityOf(relatedFragmentDefinition)}, \n" }.orEmpty() +
			relatedOperationDefinition?.let { "\trelatedOperationDefinition=${identityOf(relatedOperationDefinition)}, \n" }.orEmpty() +
			relatedParentSelectionSet?.let { "\trelatedParentSelectionSet=${identityOf(relatedParentSelectionSet)}, \n" }.orEmpty() +
			relatedParentType?.let { "\trelatedParentType=${identityOf(relatedParentType)}, \n" }.orEmpty() +
			relatedSelection?.let { "\trelatedSelection=${identityOf(relatedSelection)}, \n" }.orEmpty() +
			relatedSelectionSet?.let { "\trelatedSelectionSet=${identityOf(relatedSelectionSet)}, \n" }.orEmpty() +
			relatedType?.let { "\trelatedType=${identityOf(relatedType)}\n" }.orEmpty() +
			")"
	}

	private class CapturingContext(document: GDocument, schema: GSchema) : VisitorContext(document, schema) {

		val elements = mutableListOf<CapturedElement>()
	}

	private class CapturingVisitor : Visitor.Hierarchical<CapturingContext>() {

		override fun onAny(node: GNode, data: CapturingContext, visit: Visit) {
			data.elements += CapturedElement(
				node = node,
				parentNode = data.parentNode,
				relatedArgumentDefinition = data.relatedArgumentDefinition,
				relatedDirective = data.relatedDirective,
				relatedDirectiveDefinition = data.relatedDirectiveDefinition,
				relatedFieldDefinition = data.relatedFieldDefinition,
				relatedFieldSelection = data.relatedFieldSelection,
				relatedFragmentDefinition = data.relatedFragmentDefinition,
				relatedOperationDefinition = data.relatedOperationDefinition,
				relatedParentSelectionSet = data.relatedParentSelectionSet,
				relatedParentType = data.relatedParentType,
				relatedSelection = data.relatedSelection,
				relatedSelectionSet = data.relatedSelectionSet,
				relatedType = data.relatedType,
			)
		}
	}
}

/**
 * Compares two resolved types, matching list and non-null wrappers by shape and everything else by identity.
 *
 * A wrapper cannot be held to identity: `GSchema.resolveType` builds a fresh one on every call rather than handing out
 * a node of the schema document, so no two resolutions of `String!` are ever the same object. The named type at the
 * bottom of the wrappers does come out of the schema's type map and is held to identity.
 */
private fun GType?.equalsResolvedType(other: GType?): Boolean = when {
	this === other -> true
	this is GListType && other is GListType -> elementType.equalsResolvedType(other.elementType)
	this is GNonNullType && other is GNonNullType -> nullableType.equalsResolvedType(other.nullableType)
	else -> false
}
