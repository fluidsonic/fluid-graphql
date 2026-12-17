package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GValidationRule
import io.fluidsonic.graphql.ScalarLeavesRule
import io.fluidsonic.graphql.validate
import kotlin.test.Test

// GraphQL Spec — Leaf Field Selections
// https://spec.graphql.org/draft/#sec-Leaf-Field-Selections
// https://spec.graphql.org/draft/#sec-Leaf-Field-Selections.Explanatory-Text
class Sec5_3_3_LeafFieldSelectionsTests {

	@Test
	fun testAcceptsScalarLeaf() {
		assertValidationRule(
			rule = ::ScalarLeavesRule,
			errors = emptyList(),
			document = """
				|{ name }
			""",
			schema = """
				|type Query { name: String }
			""",
		)
	}

	@Test
	fun testAcceptsEnumLeaf() {
		assertValidationRule(
			rule = ::ScalarLeavesRule,
			errors = emptyList(),
			document = """
				|{ status }
			""",
			schema = """
				|type Query { status: Status }
				|enum Status { ACTIVE INACTIVE }
			""",
		)
	}

	@Test
	fun testAcceptsObjectWithSelection() {
		assertValidationRule(
			rule = ::ScalarLeavesRule,
			errors = emptyList(),
			document = """
				|{ dog { name } }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	@Test
	fun testAcceptsInterfaceWithSelection() {
		assertValidationRule(
			rule = ::ScalarLeavesRule,
			errors = emptyList(),
			document = """
				|{ pet { name } }
			""",
			schema = """
				|type Query { pet: Pet }
				|interface Pet { name: String }
				|type Dog implements Pet { name: String }
			""",
		)
	}

	@Test
	fun testAcceptsUnionWithSelection() {
		assertValidationRule(
			rule = ::ScalarLeavesRule,
			errors = emptyList(),
			document = """
				|{ catOrDog { __typename } }
			""",
			schema = """
				|type Query { catOrDog: CatOrDog }
				|type Cat { name: String }
				|type Dog { name: String }
				|union CatOrDog = Cat | Dog
			""",
		)
	}

	@Test
	fun testRejectsScalarWithSelection() {
		assertValidationRule(
			rule = ::ScalarLeavesRule,
			errors = listOf(
				"""
					Field "name" must not have a selection since type "String" has no subfields.

					<document>:1:8
					1 | { name { foo } }
					  |        ^
				""",
			),
			document = """
				|{ name { foo } }
			""",
			schema = """
				|type Query { name: String }
			""",
		)
	}

	@Test
	fun testRejectsEnumWithSelection() {
		assertValidationRule(
			rule = ::ScalarLeavesRule,
			errors = listOf(
				"""
					Field "status" must not have a selection since type "Status" has no subfields.

					<document>:1:10
					1 | { status { foo } }
					  |          ^
				""",
			),
			document = """
				|{ status { foo } }
			""",
			schema = """
				|type Query { status: Status }
				|enum Status { ACTIVE INACTIVE }
			""",
		)
	}

	@Test
	fun testRejectsObjectWithoutSelection() {
		assertValidationRule(
			rule = ::ScalarLeavesRule,
			errors = listOf(
				"""
					Field "dog" of type "Dog" must have a selection of subfields. Did you mean "dog { ... }"?

					<document>:1:3
					1 | { dog }
					  |   ^
				""",
			),
			document = """
				|{ dog }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	// Counter Example № 136, second operation. An interface is not a leaf type, so it needs a selection of subfields
	// just as an object does. graphql@17.0.2 words this identically.
	// https://spec.graphql.org/draft/#sec-Leaf-Field-Selections.Formal-Specification
	@Test
	fun testRejectsInterfaceWithoutSelection() {
		assertValidationRule(
			rule = ::ScalarLeavesRule,
			errors = listOf(
				"""
					Field "pet" of type "Pet" must have a selection of subfields. Did you mean "pet { ... }"?

					<document>:1:48
					1 | query directQueryOnInterfaceWithoutSubFields { pet }
					  |                                                ^
				""",
			),
			document = """
				|query directQueryOnInterfaceWithoutSubFields { pet }
			""",
			schema = """
				|type Query { pet: Pet }
				|interface Pet { name: String }
				|type Dog implements Pet { name: String }
			""",
		)
	}

	// Counter Example № 136, third operation.
	// https://spec.graphql.org/draft/#sec-Leaf-Field-Selections.Formal-Specification
	@Test
	fun testRejectsUnionWithoutSelection() {
		assertValidationRule(
			rule = ::ScalarLeavesRule,
			errors = listOf(
				"""
					Field "catOrDog" of type "CatOrDog" must have a selection of subfields. Did you mean "catOrDog { ... }"?

					<document>:1:44
					1 | query directQueryOnUnionWithoutSubFields { catOrDog }
					  |                                            ^
				""",
			),
			document = """
				|query directQueryOnUnionWithoutSubFields { catOrDog }
			""",
			schema = """
				|type Query { catOrDog: CatOrDog }
				|type Cat { name: String }
				|type Dog { name: String }
				|union CatOrDog = Cat | Dog
			""",
		)
	}

	// The companion to `Sec5_3_1_FieldSelectionsTests.testIgnoresSelectionOnScalarTypedField`: this rule owns the
	// document alone, so the *whole* specified rule set must report exactly one error for it — which is what
	// graphql@17.0.2 reports too.
	// https://spec.graphql.org/draft/#sec-Field-Selections.Formal-Specification
	@Test
	fun testTheWholeRuleSetReportsOneErrorForASelectionOnAScalarTypedField() {
		assertErrors(
			expected = listOf(
				"""
					Field "name" must not have a selection since type "String" has no subfields.

					<document>:1:14
					1 | { pet { name { sub } } }
					  |              ^
				""",
			),
			actual = GDocument
				.parse("{ pet { name { sub } } }")
				.valueOrThrow()
				.validate(
					GSchema
						.parse(
							"""
							|type Query { pet: Pet }
							|interface Pet { name: String }
							|type Dog implements Pet { name: String }
							""".trimMargin(),
						)
						.valueOrThrow(),
					rules = GValidationRule.specified,
					maxErrors = Int.MAX_VALUE,
				),
		)
	}
}
