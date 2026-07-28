package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GValidationContext
import io.fluidsonic.graphql.GValidationRule
import io.fluidsonic.graphql.GValidationVisit
import io.fluidsonic.graphql.GValidationVisitor
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// The rules below are written the way a library consumer writes one: they name only public `G…` types and never
// touch the visitor framework, `Validator` or `ValidationContext`. That is the point of this test — if the public
// rule surface ever needs an internal type to be usable, these declarations stop compiling.
class GValidationRuleTest {

	private val schema = GSchema.parse(
		"""
			type Query {
				forbiddenField: Obj
				allowed: Obj
			}

			type Obj {
				forbiddenNested: String
				x: String
			}
		""".trimIndent(),
	).valueOrThrow()

	private val document = GDocument.parse("{ forbiddenField { forbiddenNested x } allowed { forbiddenNested } }").valueOrThrow()

	@Test
	fun testCustomRuleReportsErrorsThroughPublicValidate() {
		assertEquals(
			actual = document.validate(schema, rules = listOf(GValidationRule(::ForbiddenFieldNameRule))).map { it.message },
			expected = listOf(
				"Field 'forbiddenField' is forbidden on type 'Query'.",
				"Field 'forbiddenNested' is forbidden on type 'Obj'.",
			),
		)
	}

	@Test
	fun testEveryReportedErrorIsARequestError() {
		assertTrue(
			document.validate(schema, rules = listOf(GValidationRule(::ForbiddenFieldNameRule))).all { it.isRequestError },
			"A document that fails validation is never executed, so every error must be a request error.",
		)
	}

	@Test
	fun testRuleInstanceIsNotSharedBetweenValidations() {
		val rules = listOf(GValidationRule(::ForbiddenFieldNameRule))

		val first = document.validate(schema, rules = rules).map { it.message }
		val second = document.validate(schema, rules = rules).map { it.message }

		// `ForbiddenFieldNameRule` reports every forbidden name at most once, so a rule instance reused across the two
		// runs would remember the first run's names and report nothing at all the second time.
		assertEquals(actual = second, expected = first)
		assertTrue(second.isNotEmpty(), "The second run must report the same errors as the first, not none.")
	}

	@Test
	fun testRuleCanBeWrittenAsALambda() {
		val rule = GValidationRule { context ->
			object : GValidationVisitor() {

				override fun onFieldSelection(selection: GFieldSelection, visit: GValidationVisit) {
					context.reportError(message = "Saw '${selection.name}'.", nodes = listOf(selection.nameNode))
				}
			}
		}

		assertEquals(
			actual = document.validate(schema, rules = listOf(rule)).map { it.message },
			expected = listOf(
				"Saw 'forbiddenField'.",
				"Saw 'forbiddenNested'.",
				"Saw 'x'.",
				"Saw 'allowed'.",
				"Saw 'forbiddenNested'.",
			),
		)
	}

	@Test
	fun testOnlyTheGivenRulesRun() {
		// `x` does not exist on `Query`, which the default rule set rejects — an explicit rule list must not.
		val invalidDocument = GDocument.parse("{ x }").valueOrThrow()

		assertEquals(actual = invalidDocument.validate(schema, rules = listOf(GValidationRule(::ForbiddenFieldNameRule))), expected = emptyList())
		assertTrue(invalidDocument.validate(schema).isNotEmpty(), "The default rule set must still reject the document.")
	}

	@Test
	fun testSpecifiedRulesReproduceTheDefaultRuleSet() {
		val invalidDocument = GDocument.parse("{ x forbiddenField }").valueOrThrow()

		assertEquals(
			actual = invalidDocument.validate(schema, rules = GValidationRule.specified).map { it.message },
			expected = invalidDocument.validate(schema).map { it.message },
		)
		assertTrue(GValidationRule.specified.isNotEmpty(), "The specified rule set must not be empty.")
	}

	@Test
	fun testSkipChildrenPrunesTheSubtreeForTheSkippingRuleOnly() {
		val skipped = mutableListOf<String>()
		val descended = mutableListOf<String>()

		document.validate(
			schema,
			rules = listOf(
				GValidationRule { _ -> FieldNameCollectingVisitor(target = skipped, skipsChildren = true) },
				GValidationRule { _ -> FieldNameCollectingVisitor(target = descended, skipsChildren = false) },
			),
		)

		assertEquals(actual = skipped, expected = listOf("forbiddenField", "allowed"))
		assertEquals(actual = descended, expected = listOf("forbiddenField", "forbiddenNested", "x", "allowed", "forbiddenNested"))
	}

	@Test
	fun testAfterChildrenRunsOnceTheSubtreeHasBeenVisited() {
		assertEquals(
			actual = document.validate(schema, rules = listOf(GValidationRule(::FieldCountingRule))).map { it.message },
			expected = listOf("The operation selects 5 fields."),
		)
	}

	@Test
	fun testContextExposesTheDocumentAndSchema() {
		val rule = GValidationRule { context ->
			object : GValidationVisitor() {

				override fun onOperationDefinition(definition: GOperationDefinition, visit: GValidationVisit) {
					context.reportError(
						message = "definitions=${context.document.definitions.size} queryType=${context.schema.queryType?.name}",
						nodes = emptyList(),
					)
				}
			}
		}

		assertEquals(
			actual = document.validate(schema, rules = listOf(rule)).map { it.message },
			expected = listOf("definitions=1 queryType=Query"),
		)
	}
}

// Reports every field selection whose name starts with "forbidden", naming the type it was selected on. The type
// comes from the context, so a validation that fails to thread the context reports "null" instead.
private class ForbiddenFieldNameRule(private val context: GValidationContext) : GValidationVisitor() {

	private val reportedNames = mutableSetOf<String>()

	override fun onFieldSelection(selection: GFieldSelection, visit: GValidationVisit) {
		if (!selection.name.startsWith("forbidden") || !reportedNames.add(selection.name)) {
			return
		}

		context.reportError(
			message = "Field '${selection.name}' is forbidden on type '${context.relatedParentType?.name}'.",
			nodes = listOf(selection.nameNode),
		)
	}
}

private class FieldNameCollectingVisitor(private val target: MutableList<String>, private val skipsChildren: Boolean) : GValidationVisitor() {

	override fun onFieldSelection(selection: GFieldSelection, visit: GValidationVisit) {
		target += selection.name

		if (skipsChildren) {
			visit.skipChildren()
		}
	}
}

// Counts field selections and reports the total once the operation's subtree has been traversed. A block that ran
// too early would report a smaller count.
private class FieldCountingRule(private val context: GValidationContext) : GValidationVisitor() {

	private var fieldCount = 0

	override fun onOperationDefinition(definition: GOperationDefinition, visit: GValidationVisit) {
		visit.afterChildren {
			context.reportError(message = "The operation selects $fieldCount fields.", nodes = emptyList())
		}
	}

	override fun onFieldSelection(selection: GFieldSelection, visit: GValidationVisit) {
		fieldCount += 1
	}
}
