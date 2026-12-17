package testing

import io.fluidsonic.graphql.FragmentDefinitionUsageRule
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.schema
import kotlin.test.Test

// GraphQL Spec — Fragments Must Be Used
// https://spec.graphql.org/draft/#sec-Fragments-Must-Be-Used
// https://spec.graphql.org/draft/#sec-Fragments-Must-Be-Used.Formal-Specification
// https://spec.graphql.org/draft/#sec-Fragments-Must-Be-Used.Explanatory-Text
class Sec5_5_4_FragmentsMustBeUsedTests {

	@Test
	fun testAcceptsUsedFragment() {
		assertValidationRule(
			rule = ::FragmentDefinitionUsageRule,
			errors = emptyList(),
			document = """
				|{ dog { ...dogFields } }
				|fragment dogFields on Dog { name }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	@Test
	fun testRejectsUnusedFragment() {
		assertValidationRule(
			rule = ::FragmentDefinitionUsageRule,
			errors = listOf(
				"""
				Fragment 'dogFields' is not used by any operation.

				<document>:2:10
				1 | { dog { name } }
				2 | fragment dogFields on Dog { name }
				  |          ^
			""",
			),
			document = """
				|{ dog { name } }
				|fragment dogFields on Dog { name }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	@Test
	fun testAcceptsMultipleUsedFragments() {
		assertValidationRule(
			rule = ::FragmentDefinitionUsageRule,
			errors = emptyList(),
			document = """
				|{ dog { ...fragA } cat { ...fragB } }
				|fragment fragA on Dog { name }
				|fragment fragB on Cat { name }
			""",
			schema = """
				|type Query { dog: Dog cat: Cat }
				|type Dog { name: String }
				|type Cat { name: String }
			""",
		)
	}

	@Test
	fun testRejectsMultipleUnusedFragments() {
		assertValidationRule(
			rule = ::FragmentDefinitionUsageRule,
			errors = listOf(
				"""
					Fragment 'fragA' is not used by any operation.

					<document>:2:10
					1 | { id }
					2 | fragment fragA on Query { id }
					  |          ^
					3 | fragment fragB on Query { id }
				""",
				"""
					Fragment 'fragB' is not used by any operation.

					<document>:3:10
					2 | fragment fragA on Query { id }
					3 | fragment fragB on Query { id }
					  |          ^
				""",
			),
			document = """
				|{ id }
				|fragment fragA on Query { id }
				|fragment fragB on Query { id }
			""",
			schema = """
				|type Query { id: ID }
			""",
		)
	}

	// Reachability follows spreads *inside* fragments, not only those written directly in an operation.
	@Test
	fun testAcceptsTransitivelyUsedFragment() {
		assertValidationRule(
			rule = ::FragmentDefinitionUsageRule,
			errors = emptyList(),
			document = """
				|{ dog { ...A } }
				|fragment A on Dog { ...B }
				|fragment B on Dog { name }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	// The Formal Specification asks only that a fragment be "the target of at least one spread in the document", which
	// read literally would spare `fragB`. graphql-js' `NoUnusedFragmentsRule` requires reachability from an operation
	// and reports both; this is the upstream-stricter reading, deliberately pinned.
	@Test
	fun testRejectsFragmentReachableOnlyFromAnotherUnusedFragment() {
		assertValidationRule(
			rule = ::FragmentDefinitionUsageRule,
			errors = listOf(
				"""
					Fragment 'fragA' is not used by any operation.

					<document>:2:10
					1 | { dog { name } }
					2 | fragment fragA on Dog { ...fragB }
					  |          ^
					3 | fragment fragB on Dog { name }
				""",
				"""
					Fragment 'fragB' is not used by any operation.

					<document>:3:10
					2 | fragment fragA on Dog { ...fragB }
					3 | fragment fragB on Dog { name }
					  |          ^
				""",
			),
			document = """
				|{ dog { name } }
				|fragment fragA on Dog { ...fragB }
				|fragment fragB on Dog { name }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	// Two definitions sharing one name are two unused definitions, so both must be reported — graphql-js reports two
	// here as well. The rule used to collapse them by name and report only the first.
	@Test
	fun testRejectsBothUnusedFragmentsWithTheSameName() {
		assertValidationRule(
			rule = ::FragmentDefinitionUsageRule,
			errors = listOf(
				"""
					Fragment 'A' is not used by any operation.

					<document>:2:10
					1 | { dog { name } }
					2 | fragment A on Dog { name }
					  |          ^
					3 | fragment A on Dog { name }
				""",
				"""
					Fragment 'A' is not used by any operation.

					<document>:3:10
					2 | fragment A on Dog { name }
					3 | fragment A on Dog { name }
					  |          ^
				""",
			),
			document = """
				|{ dog { name } }
				|fragment A on Dog { name }
				|fragment A on Dog { name }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	// Counter Example № 153 — the definition precedes the operation, which uses it nowhere.
	@Test
	fun testRejectsUnusedFragmentDefinedBeforeTheOperation() {
		assertValidationRule(
			rule = ::FragmentDefinitionUsageRule,
			errors = listOf(
				"""
					Fragment 'nameFragment' is not used by any operation.

					<document>:1:10
					1 | fragment nameFragment on Dog { name }
					  |          ^
					2 | { dog { name } }
				""",
			),
			document = """
				|fragment nameFragment on Dog { name }
				|{ dog { name } }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}
}
