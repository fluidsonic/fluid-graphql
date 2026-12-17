package testing

import io.fluidsonic.graphql.DirectiveLocationValidityRule
import kotlin.test.Test

// GraphQL Spec — Directives Are in Valid Locations
// https://spec.graphql.org/draft/#sec-Directives-Are-in-Valid-Locations
class Sec5_7_2_DirectivesInValidLocationsTests {

	@Test
	fun testAcceptsSkipOnField() {
		assertValidationRule(
			rule = ::DirectiveLocationValidityRule,
			errors = emptyList(),
			document = """
				|{ field @skip(if: false) }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	@Test
	fun testAcceptsIncludeOnField() {
		assertValidationRule(
			rule = ::DirectiveLocationValidityRule,
			errors = emptyList(),
			document = """
				|{ field @include(if: true) }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	@Test
	fun testAcceptsSkipOnFragmentSpread() {
		assertValidationRule(
			rule = ::DirectiveLocationValidityRule,
			errors = emptyList(),
			document = """
				|{ ...frag @skip(if: false) }
				|fragment frag on Query { field }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	@Test
	fun testAcceptsSkipOnInlineFragment() {
		assertValidationRule(
			rule = ::DirectiveLocationValidityRule,
			errors = emptyList(),
			document = """
				|{ ... on Query @skip(if: false) { field } }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	@Test
	fun testRejectsFieldDirectiveOnOperation() {
		assertValidationRule(
			rule = ::DirectiveLocationValidityRule,
			errors = listOf(
				"""
				Directive '@onField' is not valid on QUERY but only on FIELD.

				<document>:1:8
				1 | query @onField { field }
				  |        ^

				<document>:2:23
				1 | type Query { field: String }
				2 | directive @onField on FIELD
				  |                       ^
			""",
			),
			document = """
				|query @onField { field }
			""",
			schema = """
				|type Query { field: String }
				|directive @onField on FIELD
			""",
		)
	}

	// Counter Example № 172 — the section's own counter-example, `@skip` on an operation.
	@Test
	fun testRejectsSkipOnQuery_counterExample172() {
		assertValidationRule(
			rule = ::DirectiveLocationValidityRule,
			errors = listOf(
				"""
					Directive '@skip' is not valid on QUERY but only on FIELD, FRAGMENT_SPREAD or INLINE_FRAGMENT.

					<document>:1:8
					1 | query @skip(if: ${'$'}foo) { field }
					  |        ^
				""",
			),
			document = """
				|query @skip(if: ${'$'}foo) { field }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}
}
