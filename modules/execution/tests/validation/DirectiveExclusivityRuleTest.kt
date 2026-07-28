package testing

import io.fluidsonic.graphql.DirectiveExclusivityRule
import kotlin.test.Test

class DirectiveExclusivityRuleTest {

	@Test
	fun testAcceptsDirectivesThatOccurOnlyOnceOrThatAreRepeatable() {
		assertValidationRule(
			rule = ::DirectiveExclusivityRule,
			errors = emptyList(),
			document = """
				|query {
				|  field @foo @bar @baz @baz
				|}
			""",
			schema = """
				|type Query { id: ID }
				|
				|directive @foo on FIELD
				|directive @bar on FIELD
				|directive @baz repeatable on FIELD
			""",
		)
	}

	@Test
	fun testRejectsRepeatingDirectivesThatAreNotDefinedToBeRepeatable() {
		assertValidationRule(
			rule = ::DirectiveExclusivityRule,
			errors = listOf(
				"""
					Directive '@foo' must not occur multiple times.

					<document>:2:10
					1 | query {
					2 |   field @foo @foo @bar @bar @bar @baz @baz
					  |          ^
					3 | }

					<document>:2:15
					1 | query {
					2 |   field @foo @foo @bar @bar @bar @baz @baz
					  |               ^
					3 | }
				""",
				"""
					Directive '@bar' must not occur multiple times.

					<document>:2:20
					1 | query {
					2 |   field @foo @foo @bar @bar @bar @baz @baz
					  |                    ^
					3 | }

					<document>:2:25
					1 | query {
					2 |   field @foo @foo @bar @bar @bar @baz @baz
					  |                         ^
					3 | }

					<document>:2:30
					1 | query {
					2 |   field @foo @foo @bar @bar @bar @baz @baz
					  |                              ^
					3 | }
				""",
			),
			document = """
				|query {
				|  field @foo @foo @bar @bar @bar @baz @baz
				|}
			""",
			schema = """
				|type Query { id: ID }
				|
				|directive @foo on FIELD
				|directive @bar on FIELD
				|directive @baz repeatable on FIELD
			""",
		)
	}
}
