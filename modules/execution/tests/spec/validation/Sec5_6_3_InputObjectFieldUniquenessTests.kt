package testing

import io.fluidsonic.graphql.ObjectFieldNameExclusivityRule
import kotlin.test.Test

// GraphQL Spec — Input Object Field Uniqueness
// https://spec.graphql.org/draft/#sec-Input-Object-Field-Uniqueness
// https://spec.graphql.org/draft/#sec-Input-Object-Field-Uniqueness.Formal-Specification
// https://spec.graphql.org/draft/#sec-Input-Object-Field-Uniqueness.Explanatory-Text
class Sec5_6_3_InputObjectFieldUniquenessTests {

	// Counter Example № 171.
	@Test
	fun testRejectsCounterExample171() {
		assertValidationRule(
			rule = ::ObjectFieldNameExclusivityRule,
			errors = listOf(
				"""
					An input object can only have a single field named 'field'.

					<document>:1:16
					1 | { field(arg: { field: true, field: false }) }
					  |                ^

					<document>:1:29
					1 | { field(arg: { field: true, field: false }) }
					  |                             ^
				""",
			),
			document = """
				|{ field(arg: { field: true, field: false }) }
			""",
			schema = COMPLEX_INPUT_SCHEMA,
		)
	}

	// The check runs per input object value, so a nested value is examined on its own rather than only the outermost one.
	@Test
	fun testRejectsDuplicateInNestedInputObject() {
		assertValidationRule(
			rule = ::ObjectFieldNameExclusivityRule,
			errors = listOf(
				"""
					An input object can only have a single field named 'field'.

					<document>:1:26
					1 | { field(arg: { nested: { field: true, field: false } }) }
					  |                          ^

					<document>:1:39
					1 | { field(arg: { nested: { field: true, field: false } }) }
					  |                                       ^
				""",
			),
			document = """
				|{ field(arg: { nested: { field: true, field: false } }) }
			""",
			schema = COMPLEX_INPUT_SCHEMA,
		)
	}

	@Test
	fun testRejectsDuplicateInsideListElement() {
		assertValidationRule(
			rule = ::ObjectFieldNameExclusivityRule,
			errors = listOf(
				"""
					An input object can only have a single field named 'field'.

					<document>:1:25
					1 | { field(arg: { list: [{ field: true, field: false }] }) }
					  |                         ^

					<document>:1:38
					1 | { field(arg: { list: [{ field: true, field: false }] }) }
					  |                                      ^
				""",
			),
			document = """
				|{ field(arg: { list: [{ field: true, field: false }] }) }
			""",
			schema = COMPLEX_INPUT_SCHEMA,
		)
	}

	// Uniqueness is type-independent: the argument name is unknown, so no expected type can be resolved, yet the
	// duplicate field must still be reported. graphql-js behaves the same way.
	@Test
	fun testRejectsDuplicateWhereExpectedTypeIsUnknown() {
		assertValidationRule(
			rule = ::ObjectFieldNameExclusivityRule,
			errors = listOf(
				"""
					An input object can only have a single field named 'a'.

					<document>:1:17
					1 | { field(nope: { a: 1, a: 2 }) }
					  |                 ^

					<document>:1:23
					1 | { field(nope: { a: 1, a: 2 }) }
					  |                       ^
				""",
			),
			document = """
				|{ field(nope: { a: 1, a: 2 }) }
			""",
			schema = COMPLEX_INPUT_SCHEMA,
		)
	}

	// DIVERGENCE from graphql-js, deliberately pinned: upstream's `UniqueInputFieldNamesRule` compares each field
	// against the ones before it and so emits TWO errors for a triple. Grouping by name yields one error carrying all
	// three colliding name nodes. Cross-referenced by pending task #42.
	@Test
	fun testMergesThreeOccurrencesIntoOneError() {
		assertValidationRule(
			rule = ::ObjectFieldNameExclusivityRule,
			errors = listOf(
				"""
					An input object can only have a single field named 'field'.

					<document>:1:16
					1 | { field(arg: { field: true, field: false, field: true }) }
					  |                ^

					<document>:1:29
					1 | { field(arg: { field: true, field: false, field: true }) }
					  |                             ^

					<document>:1:43
					1 | { field(arg: { field: true, field: false, field: true }) }
					  |                                           ^
				""",
			),
			document = """
				|{ field(arg: { field: true, field: false, field: true }) }
			""",
			schema = COMPLEX_INPUT_SCHEMA,
		)
	}
}

/** §5.6.3's own type system, as Counter Example № 171 declares it. */
private const val COMPLEX_INPUT_SCHEMA = """
	|type Query { field(arg: ComplexInput): String }
	|input ComplexInput { field: Boolean nested: ComplexInput list: [ComplexInput] }
"""
