package testing
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GNode
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GOperationType
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GSelectionSet
import io.fluidsonic.graphql.Visit
import io.fluidsonic.graphql.Visitor
import io.fluidsonic.graphql.VisitorContext
import io.fluidsonic.graphql.accept
import io.fluidsonic.graphql.contextualize
import io.fluidsonic.graphql.parallelizeContextualized
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ContextualizedVisitTests {

	@Test
	fun visitorProvidesContextToChildVisitors() {
		val document = GDocument(
			definitions = listOf(
				GOperationDefinition(
					type = GOperationType.query,
					selectionSet = GSelectionSet(
						selections = listOf(
							GFieldSelection(name = "field"),
						),
					),
				),
			),
		)

		val schema = GSchema.parse(
			"""
			|type Query { field: String }
			""".trimMargin(),
		).valueWithoutErrorsOrThrow()

		val visitedNodes = mutableListOf<String>()
		val parentNodes = mutableListOf<String?>()

		val visitor = object : Visitor.Hierarchical<CapturingVisitorContext>() {
			override fun onAny(node: GNode, data: CapturingVisitorContext, visit: Visit) {
				visitedNodes += node::class.simpleName ?: "Unknown"
				parentNodes += data.parentNode?.let { it::class.simpleName }
			}
		}

		val context = CapturingVisitorContext(document, schema)
		document.accept(visitor.contextualize(context))

		// The document should be visited first with no parent
		assertTrue(visitedNodes.contains("GDocument"))
		assertEquals(actual = parentNodes[0], expected = null)

		// Subsequent nodes should have parent context set
		val operationIndex = visitedNodes.indexOf("GOperationDefinition")
		assertTrue(operationIndex > 0)
		assertEquals(actual = parentNodes[operationIndex], expected = "GDocument")
	}

	@Test
	fun visitChildrenCalledAutomatically() {
		// The coordinator descends on its own; a visitor calls visitChildren() only to hand its children other data.
		val document = GDocument(
			definitions = listOf(
				GOperationDefinition(
					type = GOperationType.query,
					selectionSet = GSelectionSet(
						selections = listOf(
							GFieldSelection(name = "field"),
						),
					),
				),
			),
		)

		val schema = GSchema.parse(
			"""
			|type Query { field: String }
			""".trimMargin(),
		).valueWithoutErrorsOrThrow()

		val visitedNodeTypes = mutableListOf<String>()

		// This visitor does NOT call visitChildren() — the children must be traversed anyway.
		val visitor = object : Visitor.Hierarchical<CapturingVisitorContext>() {
			override fun onAny(node: GNode, data: CapturingVisitorContext, visit: Visit) {
				visitedNodeTypes += node::class.simpleName ?: "Unknown"
				// Deliberately NOT calling visit.visitChildren()
			}
		}

		val context = CapturingVisitorContext(document, schema)
		document.accept(visitor.contextualize(context))

		// Even though we never called visitChildren(), the child nodes must have been visited.
		assertTrue(visitedNodeTypes.size > 1, "Expected multiple nodes to be visited, got: $visitedNodeTypes")
		assertTrue(visitedNodeTypes.contains("GDocument"))
		assertTrue(visitedNodeTypes.contains("GOperationDefinition"))
		assertTrue(visitedNodeTypes.contains("GSelectionSet"))
		assertTrue(visitedNodeTypes.contains("GFieldSelection"))
	}

	@Test
	fun skipChildrenPreventsAutomaticVisitChildren() {
		val document = GDocument(
			definitions = listOf(
				GOperationDefinition(
					type = GOperationType.query,
					selectionSet = GSelectionSet(
						selections = listOf(
							GFieldSelection(name = "field"),
						),
					),
				),
			),
		)

		val schema = GSchema.parse(
			"""
			|type Query { field: String }
			""".trimMargin(),
		).valueWithoutErrorsOrThrow()

		val visitedNodeTypes = mutableListOf<String>()

		// This visitor skips children at the document level.
		val visitor = object : Visitor.Hierarchical<CapturingVisitorContext>() {
			override fun onAny(node: GNode, data: CapturingVisitorContext, visit: Visit) {
				visitedNodeTypes += node::class.simpleName ?: "Unknown"
				if (node is GDocument) {
					visit.skipChildren()
				}
			}
		}

		val context = CapturingVisitorContext(document, schema)
		document.accept(visitor.contextualize(context))

		// Only the document should be visited since we skipped its children
		assertEquals(actual = visitedNodeTypes, expected = listOf("GDocument"))
	}

	@Test
	fun contextScopedToSubtree() {
		// Verify that context (parent node, related operation, etc.) is correctly
		// scoped so that visiting one subtree doesn't leak context into another.
		val field1 = GFieldSelection(name = "field1")
		val field2 = GFieldSelection(name = "field2")

		val document = GDocument(
			definitions = listOf(
				GOperationDefinition(
					type = GOperationType.query,
					selectionSet = GSelectionSet(
						selections = listOf(field1, field2),
					),
				),
			),
		)

		val schema = GSchema.parse(
			"""
			|type Query { field1: String, field2: String }
			""".trimMargin(),
		).valueWithoutErrorsOrThrow()

		val fieldParents = mutableMapOf<String, String?>()

		val visitor = object : Visitor.Hierarchical<CapturingVisitorContext>() {
			override fun onAny(node: GNode, data: CapturingVisitorContext, visit: Visit) {
				if (node is GFieldSelection) {
					fieldParents[node.name] = data.parentNode?.let { it::class.simpleName }
				}
			}
		}

		val context = CapturingVisitorContext(document, schema)
		document.accept(visitor.contextualize(context))

		// Both fields should have GSelectionSet as their parent, not each other
		assertEquals(actual = fieldParents["field1"], expected = "GSelectionSet")
		assertEquals(actual = fieldParents["field2"], expected = "GSelectionSet")
	}

	// Skipping a node's children ends the visitor's business with that node, so no `afterChildren` block runs for it —
	// but the coordinator still leaves it, which is what keeps the context right for whatever comes next. The restore
	// riding on `afterChildren` instead is exactly the shape that got this wrong.
	@Test
	fun skipChildrenRestoresTheContextForTheFollowingSiblings() {
		val document = GDocument.parse("query { a { x } b { y } }").valueWithoutErrorsOrThrow()

		val schema = GSchema.parse(
			"""
			|type Query { a: A, b: B }
			|type A { x: String }
			|type B { y: String }
			""".trimMargin(),
		).valueWithoutErrorsOrThrow()

		val parentsOfFieldSelections = mutableListOf<String>()

		val visitor = object : Visitor.Hierarchical<CapturingVisitorContext>() {
			override fun onAny(node: GNode, data: CapturingVisitorContext, visit: Visit) {
				if (node is GFieldSelection) {
					parentsOfFieldSelections += "${node.name} parent=${data.parentNode?.let { it::class.simpleName }}"

					if (node.name == "a") {
						visit.skipChildren()
					}
				}
			}
		}

		document.accept(visitor.contextualize(CapturingVisitorContext(document, schema)))

		// 'b' is a sibling of the skipped 'a', so its parent is the selection set — not the node whose subtree the
		// visitor never entered.
		assertEquals(actual = parentsOfFieldSelections, expected = listOf("a parent=GSelectionSet", "b parent=GSelectionSet", "y parent=GSelectionSet"))
	}

	// A `VisitorContext` outlives the traversal it is handed to — `ValidationContext` spans a whole validation, and
	// `contextualize(context)` takes a context the caller owns — so abandoning the traversal must not leave it advanced
	// to wherever the abort happened. graphql-js does leave its `TypeInfo` advanced there; see the divergence register
	// in the README.
	@Test
	fun abortRestoresTheContext() {
		val document = GDocument.parse("query { a { deep } }").valueWithoutErrorsOrThrow()

		val schema = GSchema.parse(
			"""
			|type Query { a: Inner }
			|type Inner { deep: String }
			""".trimMargin(),
		).valueWithoutErrorsOrThrow()

		val abortingVisitor = object : Visitor.Hierarchical<CapturingVisitorContext>() {
			override fun onAny(node: GNode, data: CapturingVisitorContext, visit: Visit) {
				if (node is GFieldSelection && node.name == "deep") {
					visit.abort()
				}
			}
		}

		val context = CapturingVisitorContext(document, schema)
		document.accept(abortingVisitor.contextualize(context))

		// Without the restore the context stays where 'deep' aborted: parentNode=GSelectionSet, relatedParentType=Inner.
		assertEquals(actual = context.parentNode, expected = null)
		assertEquals(actual = context.relatedType, expected = null)
		assertEquals(actual = context.relatedParentType, expected = null)

		// The three assertions above can only prove the innermost level was restored. Reusing the very context that was
		// abandoned is what proves every level was, since one level left behind shifts every parent reported below it.
		val observationsOfReusedContext = mutableListOf<String>()
		document.accept(observingVisitor(observationsOfReusedContext).contextualize(context))

		val observationsOfFreshContext = mutableListOf<String>()
		document.accept(observingVisitor(observationsOfFreshContext).contextualize(CapturingVisitorContext(document, schema)))

		assertEquals(actual = observationsOfReusedContext, expected = observationsOfFreshContext)
	}

	// An exception thrown by an `afterChildren` block abandons the traversal just as an abort does, so the same promise
	// holds: the context the caller lent out comes back where it started. The node whose block threw is the one at risk
	// — the traversal's own unwind leaves the ancestors only.
	@Test
	fun testExceptionFromAnAfterChildrenBlockRestoresTheContext() {
		val document = throwingBlockDocument()
		val schema = throwingBlockSchema()
		val context = CapturingVisitorContext(document, schema)

		assertFailsWith<IllegalStateException> { document.accept(throwingBlockVisitor().contextualize(context)) }

		assertContextIsRestored(context = context, document = document, schema = schema)
	}

	@Test
	fun testExceptionFromAnAfterChildrenBlockRestoresTheContext_parallel() {
		val document = throwingBlockDocument()
		val schema = throwingBlockSchema()
		val context = CapturingVisitorContext(document, schema)

		assertFailsWith<IllegalStateException> {
			document.accept(listOf(throwingBlockVisitor()).parallelizeContextualized(), data = context)
		}

		assertContextIsRestored(context = context, document = document, schema = schema)
	}

	private fun throwingBlockDocument() = GDocument.parse("query { a { deep } }").valueWithoutErrorsOrThrow()

	private fun throwingBlockSchema() = GSchema.parse(
		"""
		|type Query { a: Inner }
		|type Inner { deep: String }
		""".trimMargin(),
	).valueWithoutErrorsOrThrow()

	/** Registers a block for every node and throws from the one registered for the innermost field selection. */
	private fun throwingBlockVisitor() = object : Visitor.Hierarchical<CapturingVisitorContext>() {
		override fun onAny(node: GNode, data: CapturingVisitorContext, visit: Visit) {
			visit.afterChildren {
				if (node is GFieldSelection && node.name == "deep") {
					error("Failing in the block for '${node.name}'.")
				}
			}
		}
	}

	private fun assertContextIsRestored(context: CapturingVisitorContext, document: GDocument, schema: GSchema) {
		// Reusing the very context that was abandoned is what proves every level was restored, since one level left
		// behind shifts every parent reported below it.
		val observationsOfReusedContext = mutableListOf<String>()
		document.accept(observingVisitor(observationsOfReusedContext).contextualize(context))

		val observationsOfFreshContext = mutableListOf<String>()
		document.accept(observingVisitor(observationsOfFreshContext).contextualize(CapturingVisitorContext(document, schema)))

		assertEquals(actual = observationsOfReusedContext, expected = observationsOfFreshContext)
	}

	private fun observingVisitor(observations: MutableList<String>) = object : Visitor.Hierarchical<CapturingVisitorContext>() {
		override fun onAny(node: GNode, data: CapturingVisitorContext, visit: Visit) {
			observations += "${node::class.simpleName} parent=${data.parentNode?.let { it::class.simpleName }} " +
				"parentType=${data.relatedParentType} type=${data.relatedType}"
		}
	}

	@Test
	fun explicitVisitChildrenNotCalledTwice() {
		// Calling visitChildren() explicitly must not descend a second time on top of the coordinator's own descent.
		val document = GDocument(
			definitions = listOf(
				GOperationDefinition(
					type = GOperationType.query,
					selectionSet = GSelectionSet(
						selections = listOf(
							GFieldSelection(name = "field"),
						),
					),
				),
			),
		)

		val schema = GSchema.parse(
			"""
			|type Query { field: String }
			""".trimMargin(),
		).valueWithoutErrorsOrThrow()

		var visitCount = 0

		val visitor = object : Visitor.Hierarchical<CapturingVisitorContext>() {
			override fun onAny(node: GNode, data: CapturingVisitorContext, visit: Visit) {
				if (node is GFieldSelection) {
					visitCount++
				}
				// Explicitly call visitChildren()
				visit.visitChildren()
			}
		}

		val context = CapturingVisitorContext(document, schema)
		document.accept(visitor.contextualize(context))

		// The field should be visited exactly once -- explicit visitChildren should not cause double visits
		assertEquals(actual = visitCount, expected = 1)
	}

	private class CapturingVisitorContext(document: GDocument, schema: GSchema) : VisitorContext(document, schema)
}
