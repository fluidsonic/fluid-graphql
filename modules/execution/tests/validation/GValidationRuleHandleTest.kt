package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GValidationRule
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertTrue

// graphql-js exports every rule individually and freezes `specifiedRules`, so a consumer selects or drops a single
// rule by identity and cannot corrupt the default set. These tests pin the same two properties for fluid. The handles
// are listed here by hand on purpose: a rule added to `GValidationRule.specified` without a named handle — or a
// handle that is not in `specified` — fails `testEveryRuleInSpecifiedIsReachableAsAHandle`.
class GValidationRuleHandleTest {

	@Test
	fun testEveryRuleInSpecifiedIsReachableAsAHandle() {
		val unreachable = GValidationRule.specified.filter { rule -> handles.none { it === rule } }
		val notSpecified = handles.filter { handle -> GValidationRule.specified.none { it === handle } }

		assertTrue(unreachable.isEmpty(), "${unreachable.size} rule(s) of `specified` have no named handle.")
		assertTrue(notSpecified.isEmpty(), "${notSpecified.size} named handle(s) are not part of `specified`.")
		assertEquals(actual = handles.size, expected = GValidationRule.specified.size)
	}

	@Test
	fun testNoSchemaIntrospectionIsNotPartOfSpecified() {
		assertTrue(GValidationRule.specified.none { it === GValidationRule.noSchemaIntrospection })
	}

	@Test
	fun testSpecifiedCanBeFilteredByHandleIdentity() {
		val withoutDepthLimit = GValidationRule.specified.filter { it !== GValidationRule.maxIntrospectionDepth }

		assertEquals(actual = withoutDepthLimit.size, expected = GValidationRule.specified.size - 1)
		assertContains(tooDeepDocument.validate(schema).map { it.message }, "Maximum introspection depth exceeded")
		assertEquals(actual = tooDeepDocument.validate(schema, rules = withoutDepthLimit), expected = emptyList())
	}

	// `Validator.default` holds the very same list instance, so a successful in-place mutation would replace a rule
	// for every later `GDocument.validate(schema)` in the process.
	@Suppress("UNCHECKED_CAST")
	@Test
	fun testSpecifiedRejectsInPlaceMutation() {
		val specified = GValidationRule.specified

		// The cast itself is what fails: the list is genuinely read-only, not a `MutableList` in disguise.
		assertFails { (specified as MutableList<GValidationRule>)[0] = GValidationRule.noSchemaIntrospection }
		assertFails { (specified as MutableList<GValidationRule>).sortBy { 0 } }
		assertFails { (specified as MutableList<GValidationRule>).clear() }

		assertEquals(actual = GValidationRule.specified, expected = specified)
		assertTrue(GValidationRule.specified.none { it === GValidationRule.noSchemaIntrospection })
	}

	// `Collections.binarySearch`, `reverse`, `shuffle` and `fill` each pick a sequential-access algorithm for a list
	// that does not carry the marker, so dropping it would quietly slow down a consumer that indexes the rule set. The
	// `Arrays$ArrayList` this list replaced carried it, and upstream's frozen array is random-access by nature.
	@Test
	fun testSpecifiedSupportsRandomAccess() {
		assertTrue(GValidationRule.specified is RandomAccess, "The specified rule set must support fast indexed access.")
	}

	private companion object {

		val schema = GSchema.parse("type Query { name: String }").valueOrThrow()

		val tooDeepDocument = GDocument
			.parse("{ __schema { types { fields { type { fields { type { fields { name } } } } } } } }")
			.valueOrThrow()

		val handles = listOf(
			GValidationRule.allVariableUsesDefined,
			GValidationRule.allVariablesUsed,
			GValidationRule.anonymousOperationExclusivity,
			GValidationRule.argumentExistence,
			GValidationRule.argumentRequirement,
			GValidationRule.argumentUniqueness,
			GValidationRule.directiveExclusivity,
			GValidationRule.directiveExistence,
			GValidationRule.directiveLocationValidity,
			GValidationRule.documentExecutability,
			GValidationRule.fieldSelectionExistence,
			GValidationRule.fragmentCycleDetection,
			GValidationRule.fragmentDefinitionNameExclusivity,
			GValidationRule.fragmentDefinitionUsage,
			GValidationRule.fragmentSelectionExistence,
			GValidationRule.fragmentSelectionPossibility,
			GValidationRule.fragmentTypeConditionExistence,
			GValidationRule.fragmentTypeConditionValidity,
			GValidationRule.maxIntrospectionDepth,
			GValidationRule.objectFieldExistence,
			GValidationRule.objectFieldNameExclusivity,
			GValidationRule.operationDefinitionNameExclusivity,
			GValidationRule.operationTypeExistence,
			GValidationRule.scalarLeaves,
			GValidationRule.selectionUnambiguity,
			GValidationRule.subscriptionRootFieldExclusivity,
			GValidationRule.valueValidity,
			GValidationRule.variableDefinitionNameExclusivity,
			GValidationRule.variableDefinitionTypeValidity,
			GValidationRule.variablesInAllowedPosition,
		)
	}
}
