package testing

import io.fluidsonic.graphql.DirectiveLocationValidityRule
import kotlin.test.Test

/**
 * The `DIRECTIVE_DEFINITION` location, kept apart from [DirectiveLocationValidityRuleTest] because that fixture pins
 * every error's line and column and so cannot absorb a new definition without re-recording all of them.
 */
// https://spec.graphql.org/draft/#sec-Type-System.Directives
class DirectiveDefinitionLocationValidityRuleTest {

	@Test
	fun testAcceptsDirectiveOnDirectiveDefinition() {
		assertValidationRule(
			rule = ::DirectiveLocationValidityRule,
			errors = emptyList(),
			document = """
				|type Query { field: String }
				|
				|directive @marker on DIRECTIVE_DEFINITION
				|directive @subject @marker on FIELD
			""",
		)
	}

	@Test
	fun testRejectsDirectiveNotValidOnDirectiveDefinition() {
		assertValidationRule(
			rule = ::DirectiveLocationValidityRule,
			errors = listOf(
				"""
					Directive '@marker' is not valid on DIRECTIVE_DEFINITION but only on OBJECT.

					<document>:4:21
					3 | directive @marker on OBJECT
					4 | directive @subject @marker on FIELD
					  |                     ^

					<document>:3:22
					2 | 
					3 | directive @marker on OBJECT
					  |                      ^
					4 | directive @subject @marker on FIELD
				""",
			),
			document = """
				|type Query { field: String }
				|
				|directive @marker on OBJECT
				|directive @subject @marker on FIELD
			""",
		)
	}
}
