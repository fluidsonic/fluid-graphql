package testing

import io.fluidsonic.graphql.DirectiveExistenceRule
import kotlin.test.Test

// GraphQL Spec — Directives Are Defined
// https://spec.graphql.org/draft/#sec-Directives-Are-Defined
class Sec5_7_1_DirectivesAreDefinedTests {

	@Test
	fun testAcceptsKnownDirective() {
		assertValidationRule(
			rule = ::DirectiveExistenceRule,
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
	fun testRejectsUnknownDirective() {
		assertValidationRule(
			rule = ::DirectiveExistenceRule,
			errors = listOf(
				"""
				Unknown directive '@unknown'.

				<document>:1:10
				1 | { field @unknown }
				  |          ^
			""",
			),
			document = """
				|{ field @unknown }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	@Test
	fun testAcceptsCustomDefinedDirective() {
		assertValidationRule(
			rule = ::DirectiveExistenceRule,
			errors = emptyList(),
			document = """
				|{ field @myDirective }
			""",
			schema = """
				|type Query { field: String }
				|directive @myDirective on FIELD
			""",
		)
	}

	@Test
	fun testAcceptsIncludeDirective() {
		assertValidationRule(
			rule = ::DirectiveExistenceRule,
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
	fun testRejectsMultipleUnknownDirectives() {
		assertValidationRule(
			rule = ::DirectiveExistenceRule,
			errors = listOf(
				"""
					Unknown directive '@unknown1'.

					<document>:1:10
					1 | { field @unknown1 @unknown2 }
					  |          ^
				""",
				"""
					Unknown directive '@unknown2'.

					<document>:1:20
					1 | { field @unknown1 @unknown2 }
					  |                    ^
				""",
			),
			document = """
				|{ field @unknown1 @unknown2 }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	// A FRAGMENT_DEFINITION location. graphql@17.0.2 reports the identical position set for all four below.
	@Test
	fun testRejectsUnknownDirectiveOnFragmentDefinition() {
		assertValidationRule(
			rule = ::DirectiveExistenceRule,
			errors = listOf(
				"""
					Unknown directive '@foo'.

					<document>:1:22
					1 | fragment F on Query @foo { field }
					  |                      ^
					2 | query { ...F }
				""",
			),
			document = """
				|fragment F on Query @foo { field }
				|query { ...F }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	// A VARIABLE_DEFINITION location.
	@Test
	fun testRejectsUnknownDirectiveOnVariableDefinition() {
		assertValidationRule(
			rule = ::DirectiveExistenceRule,
			errors = listOf(
				"""
					Unknown directive '@bar'.

					<document>:1:22
					1 | query Q(${'$'}v: Boolean @bar) { field }
					  |                      ^
				""",
			),
			document = """
				|query Q(${'$'}v: Boolean @bar) { field }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	// A type-system definition in an executable document. This rule runs regardless of the definition not being
	// executable — upstream reports the same, plus its own executable-definitions error from a different rule.
	@Test
	fun testRejectsUnknownDirectiveOnTypeSystemDefinition() {
		assertValidationRule(
			rule = ::DirectiveExistenceRule,
			errors = listOf(
				"""
					Unknown directive '@nope'.

					<document>:1:11
					1 | type Foo @nope { a: String }
					  |           ^
				""",
			),
			document = """
				|type Foo @nope { a: String }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}
}
