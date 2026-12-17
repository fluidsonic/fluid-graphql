package testing

import io.fluidsonic.graphql.DirectiveExclusivityRule
import kotlin.test.Test

// GraphQL Spec — Directives Are Unique per Location
// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location
class Sec5_7_3_DirectivesUniquePerLocationTests {

	@Test
	fun testAcceptsSingleDirective() {
		assertValidationRule(
			rule = ::DirectiveExclusivityRule,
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
	fun testAcceptsTwoDifferentDirectives() {
		assertValidationRule(
			rule = ::DirectiveExclusivityRule,
			errors = emptyList(),
			document = """
				|{ field @skip(if: false) @include(if: true) }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	@Test
	fun testRejectsDuplicateNonRepeatableDirective() {
		assertValidationRule(
			rule = ::DirectiveExclusivityRule,
			errors = listOf(
				"""
				Directive '@skip' must not occur multiple times.

				<document>:1:10
				1 | { field @skip(if: false) @skip(if: true) }
				  |          ^

				<document>:1:27
				1 | { field @skip(if: false) @skip(if: true) }
				  |                           ^
			""",
			),
			document = """
				|{ field @skip(if: false) @skip(if: true) }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	@Test
	fun testAcceptsRepeatableDirective() {
		assertValidationRule(
			rule = ::DirectiveExclusivityRule,
			errors = emptyList(),
			document = """
				|{ field @repeatable @repeatable }
			""",
			schema = """
				|type Query { field: String }
				|directive @repeatable repeatable on FIELD
			""",
		)
	}

	// Pins the "for every location … for which Directives can apply" clause at a location other than FIELD.
	@Test
	fun testRejectsDuplicateDirectiveOnVariableDefinition() {
		assertValidationRule(
			rule = ::DirectiveExclusivityRule,
			errors = listOf(
				"""
					Directive '@onField' must not occur multiple times.

					<document>:1:20
					1 | query (${'$'}x: String @onField @onField) { field }
					  |                    ^

					<document>:1:29
					1 | query (${'$'}x: String @onField @onField) { field }
					  |                             ^
				""",
			),
			document = """
				|query (${'$'}x: String @onField @onField) { field }
			""",
			schema = """
				|type Query { field: String }
				|directive @onField on VARIABLE_DEFINITION
			""",
		)
	}

	// Repeatability is unknowable for a directive the schema does not define, so nothing is reported here — the
	// unknown name is §5.7.1's error. The specification is silent; upstream reports nothing either.
	@Test
	fun testIgnoresDuplicateUnknownDirective() {
		assertValidationRule(
			rule = ::DirectiveExclusivityRule,
			errors = emptyList(),
			document = """
				|{ field @nope @nope }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	// Counter Example № 173.
	@Test
	fun testRejectsDuplicateSkipOnField_counterExample173() {
		assertValidationRule(
			rule = ::DirectiveExclusivityRule,
			errors = listOf(
				"""
					Directive '@skip' must not occur multiple times.

					<document>:2:11
					1 | query (${'$'}foo: Boolean = true, ${'$'}bar: Boolean = false) {
					2 |    field @skip(if: ${'$'}foo) @skip(if: ${'$'}bar)
					  |           ^
					3 | }

					<document>:2:27
					1 | query (${'$'}foo: Boolean = true, ${'$'}bar: Boolean = false) {
					2 |    field @skip(if: ${'$'}foo) @skip(if: ${'$'}bar)
					  |                           ^
					3 | }
				""",
			),
			document = """
				|query (${'$'}foo: Boolean = true, ${'$'}bar: Boolean = false) {
				|   field @skip(if: ${'$'}foo) @skip(if: ${'$'}bar)
				|}
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	// Example № 174 — uniqueness is per *location*, not per document. This is the only assertion that would catch
	// a regression collapsing the check to one occurrence per document.
	@Test
	fun testAcceptsSkipOncePerLocation_example174() {
		assertValidationRule(
			rule = ::DirectiveExclusivityRule,
			errors = emptyList(),
			document = """
				|query (${'$'}foo: Boolean = true, ${'$'}bar: Boolean = false) {
				|   field @skip(if: ${'$'}foo) { subfieldA }
				|   field @skip(if: ${'$'}bar) { subfieldB }
				|}
			""",
			schema = """
				|type Query { field: Sub }
				|type Sub { subfieldA: String subfieldB: String }
			""",
		)
	}
}
