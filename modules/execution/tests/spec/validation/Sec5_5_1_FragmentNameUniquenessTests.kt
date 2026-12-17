package testing

import io.fluidsonic.graphql.FragmentDefinitionNameExclusivityRule
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.schema
import kotlin.test.Test

// GraphQL Spec — Fragment Name Uniqueness
// https://spec.graphql.org/draft/#sec-Fragment-Name-Uniqueness
// https://spec.graphql.org/draft/#sec-Fragment-Name-Uniqueness.Formal-Specification
// https://spec.graphql.org/draft/#sec-Fragment-Name-Uniqueness.Explanatory-Text
class Sec5_5_1_FragmentNameUniquenessTests {

	// Example № 147.
	@Test
	fun testAcceptsUniqueFragments() {
		assertValidationRule(
			rule = ::FragmentDefinitionNameExclusivityRule,
			errors = emptyList(),
			document = """
				|{ dog { ...fragmentOne ...fragmentTwo } }
				|fragment fragmentOne on Dog { name }
				|fragment fragmentTwo on Dog { owner { name } }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String owner: Human }
				|type Human { name: String }
			""",
		)
	}

	// Counter Example № 148.
	@Test
	fun testRejectsDuplicateFragmentNames() {
		assertValidationRule(
			rule = ::FragmentDefinitionNameExclusivityRule,
			errors = listOf(
				"""
					The document must not contain multiple fragments with the same name 'fragmentOne'.

					<document>:2:10
					1 | { dog { ...fragmentOne } }
					2 | fragment fragmentOne on Dog { name }
					  |          ^
					3 | fragment fragmentOne on Dog { owner { name } }

					<document>:3:10
					2 | fragment fragmentOne on Dog { name }
					3 | fragment fragmentOne on Dog { owner { name } }
					  |          ^
				""",
			),
			document = """
				|{ dog { ...fragmentOne } }
				|fragment fragmentOne on Dog { name }
				|fragment fragmentOne on Dog { owner { name } }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String owner: Human }
				|type Human { name: String }
			""",
		)
	}

	// "Inline fragments are not considered fragment definitions, and are unaffected by this validation rule."
	@Test
	fun testIgnoresInlineFragments() {
		assertValidationRule(
			rule = ::FragmentDefinitionNameExclusivityRule,
			errors = emptyList(),
			document = """
				|{ dog { ... on Dog { name } ... on Dog { name } } }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	// DIVERGENCE from graphql-js, deliberately pinned: upstream's `UniqueFragmentNamesRule` compares each definition
	// against the ones before it and so emits TWO errors for a triple. Grouping by name evaluates the specification's
	// per-definition loop once per name instead, which is why a single error carries all three colliding name nodes.
	// Cross-referenced by pending task #42.
	@Test
	fun testRejectsThreeFragmentsWithTheSameName() {
		assertValidationRule(
			rule = ::FragmentDefinitionNameExclusivityRule,
			errors = listOf(
				"""
					The document must not contain multiple fragments with the same name 'frag'.

					<document>:2:10
					1 | { dog { ...frag } }
					2 | fragment frag on Dog { name }
					  |          ^
					3 | fragment frag on Dog { name }

					<document>:3:10
					2 | fragment frag on Dog { name }
					3 | fragment frag on Dog { name }
					  |          ^
					4 | fragment frag on Dog { name }

					<document>:4:10
					3 | fragment frag on Dog { name }
					4 | fragment frag on Dog { name }
					  |          ^
				""",
			),
			document = """
				|{ dog { ...frag } }
				|fragment frag on Dog { name }
				|fragment frag on Dog { name }
				|fragment frag on Dog { name }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	@Test
	fun testRejectsThreeFragmentsWithTwoSameNames() {
		assertValidationRule(
			rule = ::FragmentDefinitionNameExclusivityRule,
			errors = listOf(
				"""
				The document must not contain multiple fragments with the same name 'frag'.

				<document>:2:10
				1 | { dog { ...frag ...other } }
				2 | fragment frag on Dog { name }
				  |          ^
				3 | fragment other on Dog { name }

				<document>:4:10
				3 | fragment other on Dog { name }
				4 | fragment frag on Dog { name }
				  |          ^
			""",
			),
			document = """
				|{ dog { ...frag ...other } }
				|fragment frag on Dog { name }
				|fragment other on Dog { name }
				|fragment frag on Dog { name }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}
}
