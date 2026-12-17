package testing

import io.fluidsonic.graphql.FragmentCycleDetectionRule
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.schema
import kotlin.test.Test

// GraphQL Spec — Fragment Spreads Must Not Form Cycles
// https://spec.graphql.org/draft/#sec-Fragment-Spreads-Must-Not-Form-Cycles
// https://spec.graphql.org/draft/#sec-Fragment-Spreads-Must-Not-Form-Cycles.Explanatory-Text
// https://spec.graphql.org/draft/#DetectFragmentCycles()
class Sec5_5_6_FragmentCyclesTests {

	@Test
	fun testAcceptsFragmentWithNoCycles() {
		assertValidationRule(
			rule = ::FragmentCycleDetectionRule,
			errors = emptyList(),
			document = """
				|{ dog { ...fragA } }
				|fragment fragA on Dog { name ...fragB }
				|fragment fragB on Dog { name }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	@Test
	fun testRejectsDirectCycle() {
		assertValidationRule(
			rule = ::FragmentCycleDetectionRule,
			errors = listOf(
				"""
				Fragment 'fragA' cannot recursively reference itself.

				<document>:2:28
				1 | { dog { ...fragA } }
				2 | fragment fragA on Dog { ...fragA }
				  |                            ^
			""",
			),
			document = """
				|{ dog { ...fragA } }
				|fragment fragA on Dog { ...fragA }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	@Test
	fun testRejectsTransitiveCycle() {
		assertValidationRule(
			rule = ::FragmentCycleDetectionRule,
			errors = listOf(
				"""
					Fragment 'fragA' cannot recursively reference itself through 'fragB'.

					<document>:2:28
					1 | { dog { ...fragA } }
					2 | fragment fragA on Dog { ...fragB }
					  |                            ^
					3 | fragment fragB on Dog { ...fragA }

					<document>:3:28
					2 | fragment fragA on Dog { ...fragB }
					3 | fragment fragB on Dog { ...fragA }
					  |                            ^
				""",
			),
			document = """
				|{ dog { ...fragA } }
				|fragment fragA on Dog { ...fragB }
				|fragment fragB on Dog { ...fragA }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	@Test
	fun testRejectsLongCycle() {
		assertValidationRule(
			rule = ::FragmentCycleDetectionRule,
			errors = listOf(
				"""
					Fragment 'fragA' cannot recursively reference itself through 'fragB' -> 'fragC'.

					<document>:2:28
					1 | { dog { ...fragA } }
					2 | fragment fragA on Dog { ...fragB }
					  |                            ^
					3 | fragment fragB on Dog { ...fragC }

					<document>:3:28
					2 | fragment fragA on Dog { ...fragB }
					3 | fragment fragB on Dog { ...fragC }
					  |                            ^
					4 | fragment fragC on Dog { ...fragA }

					<document>:4:28
					3 | fragment fragB on Dog { ...fragC }
					4 | fragment fragC on Dog { ...fragA }
					  |                            ^
				""",
			),
			document = """
				|{ dog { ...fragA } }
				|fragment fragA on Dog { ...fragB }
				|fragment fragB on Dog { ...fragC }
				|fragment fragC on Dog { ...fragA }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	// The diamond: `fragD` is reached through two distinct paths that do not form a cycle. A fragment spread twice
	// whose body holds no spreads at all never reaches the cycle machinery, so it cannot tell a correct implementation
	// from one whose bookkeeping of "fragments on the current path" is scoped to the whole document instead of to the
	// path — that scoping bug reports a re-entered fragment as a cycle. `fragD` spreads `fragE` rather than selecting a
	// field, because a fragment with no spreads of its own is never recorded as being on the path at all, and the
	// reconvergence would go unnoticed again.
	@Test
	fun testAcceptsFragmentUsedMultipleTimesNoCycle() {
		assertValidationRule(
			rule = ::FragmentCycleDetectionRule,
			errors = emptyList(),
			document = """
				|{ dog { ...fragA } }
				|fragment fragA on Dog { ...fragB ...fragC }
				|fragment fragB on Dog { ...fragD }
				|fragment fragC on Dog { ...fragD }
				|fragment fragD on Dog { ...fragE }
				|fragment fragE on Dog { name }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	// Counter Example № 155 — the spec's own mutual-spread fixture.
	@Test
	fun testRejectsCounterExample155MutualSpread() {
		assertValidationRule(
			rule = ::FragmentCycleDetectionRule,
			errors = listOf(
				"""
					Fragment 'nameFragment' cannot recursively reference itself through 'barkVolumeFragment'.

					<document>:2:40
					1 | { dog { ...nameFragment } }
					2 | fragment nameFragment on Dog { name ...barkVolumeFragment }
					  |                                        ^
					3 | fragment barkVolumeFragment on Dog { barkVolume ...nameFragment }

					<document>:3:52
					2 | fragment nameFragment on Dog { name ...barkVolumeFragment }
					3 | fragment barkVolumeFragment on Dog { barkVolume ...nameFragment }
					  |                                                    ^
				""",
			),
			document = """
				|{ dog { ...nameFragment } }
				|fragment nameFragment on Dog { name ...barkVolumeFragment }
				|fragment barkVolumeFragment on Dog { barkVolume ...nameFragment }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String, barkVolume: Int }
			""",
		)
	}

	// Counter Example № 157's shape: the spread that closes the cycle sits nested under a *field* selection rather than
	// directly in the fragment body. This is the only fixture that exercises the field branch of
	// `findImmediateFragmentSelections`, and so the only one that pins "descendants".
	@Test
	fun testRejectsCycleThroughNestedFieldSelections() {
		assertValidationRule(
			rule = ::FragmentCycleDetectionRule,
			errors = listOf(
				"""
					Fragment 'dogFragment' cannot recursively reference itself through 'ownerFragment'.

					<document>:2:47
					1 | { dog { ...dogFragment } }
					2 | fragment dogFragment on Dog { name owner { ...ownerFragment } }
					  |                                               ^
					3 | fragment ownerFragment on Human { name pets { ...dogFragment } }

					<document>:3:50
					2 | fragment dogFragment on Dog { name owner { ...ownerFragment } }
					3 | fragment ownerFragment on Human { name pets { ...dogFragment } }
					  |                                                  ^
				""",
			),
			document = """
				|{ dog { ...dogFragment } }
				|fragment dogFragment on Dog { name owner { ...ownerFragment } }
				|fragment ownerFragment on Human { name pets { ...dogFragment } }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String, owner: Human }
				|type Human { name: String, pets: [Dog] }
			""",
		)
	}

	// The Formal Specification runs `DetectFragmentCycles` for EACH fragmentDefinition, not only for those an operation
	// reaches — so a document with no operation at all must still report the cycle. graphql-js agrees. Every other
	// fixture in this file satisfies the clause incidentally by having an operation spread into the cycle.
	@Test
	fun testRejectsCycleAmongFragmentsNoOperationReaches() {
		assertValidationRule(
			rule = ::FragmentCycleDetectionRule,
			errors = listOf(
				"""
					Fragment 'fragA' cannot recursively reference itself through 'fragB'.

					<document>:1:28
					1 | fragment fragA on Dog { ...fragB }
					  |                            ^
					2 | fragment fragB on Dog { ...fragA }

					<document>:2:28
					1 | fragment fragA on Dog { ...fragB }
					2 | fragment fragB on Dog { ...fragA }
					  |                            ^
				""",
			),
			document = """
				|fragment fragA on Dog { ...fragB }
				|fragment fragB on Dog { ...fragA }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}
}
