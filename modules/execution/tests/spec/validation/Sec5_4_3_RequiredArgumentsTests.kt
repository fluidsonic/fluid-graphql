package testing

import io.fluidsonic.graphql.ArgumentRequirementRule
import io.fluidsonic.graphql.ValueValidityRule
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.schema
import kotlin.test.Test

// GraphQL Spec — Required Arguments
// https://spec.graphql.org/draft/#sec-Required-Arguments
// https://spec.graphql.org/draft/#sec-Required-Arguments.Explanatory-Text
class Sec5_4_3_RequiredArgumentsTests {

	@Test
	fun testAcceptsAllRequiredArgsProvided() {
		assertValidationRule(
			rule = ::ArgumentRequirementRule,
			errors = emptyList(),
			document = """
				|{ field(arg: "value") }
			""",
			schema = """
				|type Query { field(arg: String!): String }
			""",
		)
	}

	@Test
	fun testAcceptsOptionalArgOmitted() {
		assertValidationRule(
			rule = ::ArgumentRequirementRule,
			errors = emptyList(),
			document = """
				|{ field }
			""",
			schema = """
				|type Query { field(arg: String): String }
			""",
		)
	}

	@Test
	fun testRejectsMissingRequiredArg() {
		assertValidationRule(
			rule = ::ArgumentRequirementRule,
			errors = listOf(
				"""
				Selection of field 'field' is missing required argument 'arg'.

				<document>:1:3
				1 | { field }
				  |   ^

				<document>:1:20
				1 | type Query { field(arg: String!): String }
				  |                    ^
			""",
			),
			document = """
				|{ field }
			""",
			schema = """
				|type Query { field(arg: String!): String }
			""",
		)
	}

	// The section applies "For each Field or Directive in the document", and the rule has a separate directive branch
	// with its own message that no other test in this file reaches.
	@Test
	fun testRejectsMissingRequiredDirectiveArg() {
		assertValidationRule(
			rule = ::ArgumentRequirementRule,
			errors = listOf(
				"""
				Directive '@d' is missing required argument 'arg'.

				<document>:1:10
				1 | { field @d }
				  |          ^

				<document>:1:14
				1 | directive @d(arg: String!) on FIELD
				  |              ^
				2 | type Query { field: String }
			""",
			),
			document = """
				|{ field @d }
			""",
			schema = """
				|directive @d(arg: String!) on FIELD
				|type Query { field: String }
			""",
		)
	}

	@Test
	fun testAcceptsOptionalDirectiveArgOmitted() {
		assertValidationRule(
			rule = ::ArgumentRequirementRule,
			errors = emptyList(),
			document = """
				|{ field @d }
			""",
			schema = """
				|directive @d(arg: String) on FIELD
				|type Query { field: String }
			""",
		)
	}

	@Test
	fun testAcceptsArgWithDefaultValueOmitted() {
		assertValidationRule(
			rule = ::ArgumentRequirementRule,
			errors = emptyList(),
			document = """
				|{ field }
			""",
			schema = """
				|type Query { field(arg: String! = "default"): String }
			""",
		)
	}

	// Example № 143.
	@Test
	fun testAcceptsSpecExample143() {
		assertValidationRule(
			rule = ::ArgumentRequirementRule,
			errors = emptyList(),
			document = """
				|fragment goodBooleanArg on Arguments { booleanArgField(booleanArg: true) }
				|fragment goodNonNullArg on Arguments { nonNullBooleanArgField(nonNullBooleanArg: true) }
				|{ arguments { ...goodBooleanArg ...goodNonNullArg } }
			""",
			schema = DOG_SCHEMA,
		)
	}

	// Example № 144 — the argument is optional, so omitting it entirely is valid.
	@Test
	fun testAcceptsSpecExample144() {
		assertValidationRule(
			rule = ::ArgumentRequirementRule,
			errors = emptyList(),
			document = """
				|fragment goodBooleanArgDefault on Arguments { booleanArgField }
				|{ arguments { ...goodBooleanArgDefault } }
			""",
			schema = DOG_SCHEMA,
		)
	}

	// Counter Example № 145.
	@Test
	fun testRejectsSpecCounterExample145() {
		assertValidationRule(
			rule = ::ArgumentRequirementRule,
			errors = listOf(
				"""
					Selection of field 'nonNullBooleanArgField' is missing required argument 'nonNullBooleanArg'.

					<document>:1:44
					1 | fragment missingRequiredArg on Arguments { nonNullBooleanArgField }
					  |                                            ^
					2 | { arguments { ...missingRequiredArg } }

					<document>:11:27
					10 |    intArgField(intArg: Int): Int
					11 |    nonNullBooleanArgField(nonNullBooleanArg: Boolean!): Boolean!
					   |                           ^
					12 |    booleanListArgField(booleanListArg: [Boolean]!): [Boolean]
				""",
			),
			document = """
				|fragment missingRequiredArg on Arguments { nonNullBooleanArgField }
				|{ arguments { ...missingRequiredArg } }
			""",
			schema = DOG_SCHEMA,
		)
	}

	// The section's own `optionalNonNullBooleanArgField`: a non-null argument WITH a default is optional, so omitting
	// it is valid.
	@Test
	fun testAcceptsOptionalNonNullArgOmitted() {
		assertValidationRule(
			rule = ::ArgumentRequirementRule,
			errors = emptyList(),
			document = """
				|fragment f on Arguments { optionalNonNullBooleanArgField }
				|{ arguments { ...f } }
			""",
			schema = DOG_SCHEMA,
		)
	}

	// Counter Example № 146, pinning §5.4.3's "value must not be the null literal" clause. The check lives in
	// `ValueValidityRule` rather than in `ArgumentRequirementRule` — §5.6.1 Values of Correct Type is what refuses a
	// `null` literal at a non-null position, exactly as it does in graphql-js.
	@Test
	fun testRejectsExplicitNullForRequiredArg() {
		assertValidationRule(
			rule = ::ValueValidityRule,
			errors = listOf(
				"""
					Type 'Boolean' does not allow value 'null'.

					<document>:1:57
					1 | { arguments { nonNullBooleanArgField(nonNullBooleanArg: null) } }
					  |                                                         ^

					<document>:11:46
					10 |    intArgField(intArg: Int): Int
					11 |    nonNullBooleanArgField(nonNullBooleanArg: Boolean!): Boolean!
					   |                                              ^
					12 |    booleanListArgField(booleanListArg: [Boolean]!): [Boolean]
				""",
			),
			document = """
				|{ arguments { nonNullBooleanArgField(nonNullBooleanArg: null) } }
			""",
			schema = DOG_SCHEMA,
		)
	}

	// DIVERGENCE from graphql-js, deliberately pinned: upstream's `ProvidedRequiredArgumentsRule` emits one error per
	// missing argument, so `multipleRequirements` yields two. This rule merges them into a single error naming both.
	// Registered under pending task #55 (Gate G register); task #42 covers the same merging shape in the exclusivity
	// rules.
	@Test
	fun testMergesMultipleMissingRequiredArgsIntoOneError() {
		assertValidationRule(
			rule = ::ArgumentRequirementRule,
			errors = listOf(
				"""
					Selection of field 'multipleRequirements' is missing required arguments 'x' and 'y'.

					<document>:1:15
					1 | { arguments { multipleRequirements } }
					  |               ^

					<document>:7:25
					6 | type Arguments {
					7 |    multipleRequirements(x: Int!, y: Int!): Int!
					  |                         ^
					8 |    booleanArgField(booleanArg: Boolean): Boolean

					<document>:7:34
					6 | type Arguments {
					7 |    multipleRequirements(x: Int!, y: Int!): Int!
					  |                                  ^
					8 |    booleanArgField(booleanArg: Boolean): Boolean
				""",
			),
			document = """
				|{ arguments { multipleRequirements } }
			""",
			schema = DOG_SCHEMA,
		)
	}
}
