package testing

import io.fluidsonic.graphql.FragmentSelectionExistenceRule
import kotlin.test.Test

// GraphQL Spec — Fragment Spread Target Defined
// https://spec.graphql.org/draft/#sec-Fragment-Spread-Target-Defined
// https://spec.graphql.org/draft/#sec-Fragment-Spread-Target-Defined.Formal-Specification
// https://spec.graphql.org/draft/#sec-Fragment-Spread-Target-Defined.Explanatory-Text
class Sec5_5_5_FragmentSpreadTargetDefinedTests {

	@Test
	fun testAcceptsSpreadOfDefinedFragment() {
		assertValidationRule(
			rule = ::FragmentSelectionExistenceRule,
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

	// The Formal Specification's clause quantifies over `namedSpread` only, so an inline fragment has no target to
	// resolve and must not be reported.
	@Test
	fun testAcceptsInlineFragmentWithNoTarget() {
		assertValidationRule(
			rule = ::FragmentSelectionExistenceRule,
			errors = emptyList(),
			document = """
				|{ dog { ... on Dog { name } } }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	// Counter Example № 154.
	@Test
	fun testRejectsSpreadOfUndefinedFragment() {
		assertValidationRule(
			rule = ::FragmentSelectionExistenceRule,
			errors = listOf(
				"""
					Fragment 'undefinedFragment' does not exist.

					<document>:1:12
					1 | { dog { ...undefinedFragment } }
					  |            ^
				""",
			),
			document = """
				|{ dog { ...undefinedFragment } }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}
}
