package testing

import io.fluidsonic.graphql.ArgumentUniquenessRule
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.schema
import kotlin.test.Test

// GraphQL Spec — Argument Uniqueness
// https://spec.graphql.org/draft/#sec-Argument-Uniqueness
class Sec5_4_2_ArgumentUniquenessTests {

	@Test
	fun testAcceptsUniqueArgs() {
		assertValidationRule(
			rule = ::ArgumentUniquenessRule,
			errors = emptyList(),
			document = """
				|{ field(a: 1, b: 2) }
			""",
			schema = """
				|type Query { field(a: Int, b: Int): String }
			""",
		)
	}

	@Test
	fun testRejectsDuplicateArgs() {
		assertValidationRule(
			rule = ::ArgumentUniquenessRule,
			errors = listOf(
				"""
				Argument 'a' must not occur multiple times.

				<document>:1:9
				1 | { field(a: 1, a: 2) }
				  |         ^

				<document>:1:15
				1 | { field(a: 1, a: 2) }
				  |               ^
			""",
			),
			document = """
				|{ field(a: 1, a: 2) }
			""",
			schema = """
				|type Query { field(a: Int): String }
			""",
		)
	}

	// "Fields *and directives* treat arguments as a mapping" — the same check on a directive's argument set, which no
	// other test reaches. graphql@17.0.2 reports one error carrying both positions too.
	@Test
	fun testRejectsDuplicateArgsOnDirective() {
		assertValidationRule(
			rule = ::ArgumentUniquenessRule,
			errors = duplicateArgsOnBuiltinDirectiveErrors,
			document = """
				|{ field @skip(if: true, if: false) }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	// The same for a schema-defined directive — this is what makes §5.4's "in both cases" claim complete.
	// https://spec.graphql.org/draft/#sec-Validation.Arguments
	@Test
	fun testRejectsDuplicateDirectiveArgs() {
		assertValidationRule(
			rule = ::ArgumentUniquenessRule,
			errors = duplicateArgsOnCustomDirectiveErrors,
			document = """
				|{ field @d(a: 1, a: 2) }
			""",
			schema = """
				|type Query { field: String }
				|directive @d(a: Int) on FIELD
			""",
		)
	}

	// The set-cardinality clause beyond the pair case: three occurrences are still *one* violation of "arguments must
	// be the set containing only argument", so one error carries all three positions. graphql@17.0.2 agrees — count 1,
	// three locations.
	// https://spec.graphql.org/draft/#sec-Argument-Uniqueness.Formal-Specification
	@Test
	fun testRejectsThreeOccurrencesAsOneError() {
		assertValidationRule(
			rule = ::ArgumentUniquenessRule,
			errors = threeOccurrencesErrors,
			document = """
				|{ field(a: 1, a: 2, a: 3) }
			""",
			schema = """
				|type Query { field(a: Int): String }
			""",
		)
	}

	// "all Arguments named argumentName in the Argument Set which contains argument" — each name is its own violation
	// and the positions never leak between groups.
	// https://spec.graphql.org/draft/#sec-Argument-Uniqueness.Formal-Specification
	@Test
	fun testScopesUniquenessToOneArgumentSet() {
		assertValidationRule(
			rule = ::ArgumentUniquenessRule,
			errors = twoArgumentGroupsErrors,
			document = """
				|{ field(a: 1, a: 2, b: 3, b: 4) }
			""",
			schema = """
				|type Query { field(a: Int, b: Int): String }
			""",
		)
	}

	// … and the scope is the Argument Set rather than the document: a second selection reusing the same argument name
	// legally contributes nothing.
	// https://spec.graphql.org/draft/#sec-Argument-Uniqueness.Formal-Specification
	@Test
	fun testDoesNotLeakAcrossArgumentSets() {
		assertValidationRule(
			rule = ::ArgumentUniquenessRule,
			errors = oneOfTwoArgumentSetsErrors,
			document = """
				|{ one(a: 1, a: 2) two(a: 1) }
			""",
			schema = """
				|type Query { one(a: Int): String two(a: Int): String }
			""",
		)
	}

	// §5.6.3 / `ObjectFieldNameExclusivityRule` owns an input object's field names, which look like an Argument Set in
	// the AST but are a different requirement. graphql@17.0.2's `UniqueArgumentNamesRule` likewise reports 0.
	@Test
	fun testIgnoresDuplicateInputObjectFields() {
		assertValidationRule(
			rule = ::ArgumentUniquenessRule,
			errors = emptyList(),
			document = """
				|{ obj(i: { a: 1, a: 2 }) }
			""",
			schema = """
				|type Query { obj(i: Inp): String }
				|input Inp { a: Int }
			""",
		)
	}
}

private val duplicateArgsOnBuiltinDirectiveErrors = listOf(
	"""
	Argument 'if' must not occur multiple times.

	<document>:1:15
	1 | { field @skip(if: true, if: false) }
	  |               ^

	<document>:1:25
	1 | { field @skip(if: true, if: false) }
	  |                         ^
""",
)

private val duplicateArgsOnCustomDirectiveErrors = listOf(
	"""
	Argument 'a' must not occur multiple times.

	<document>:1:12
	1 | { field @d(a: 1, a: 2) }
	  |            ^

	<document>:1:18
	1 | { field @d(a: 1, a: 2) }
	  |                  ^
""",
)

private val threeOccurrencesErrors = listOf(
	"""
	Argument 'a' must not occur multiple times.

	<document>:1:9
	1 | { field(a: 1, a: 2, a: 3) }
	  |         ^

	<document>:1:15
	1 | { field(a: 1, a: 2, a: 3) }
	  |               ^

	<document>:1:21
	1 | { field(a: 1, a: 2, a: 3) }
	  |                     ^
""",
)

private val twoArgumentGroupsErrors = listOf(
	"""
	Argument 'a' must not occur multiple times.

	<document>:1:9
	1 | { field(a: 1, a: 2, b: 3, b: 4) }
	  |         ^

	<document>:1:15
	1 | { field(a: 1, a: 2, b: 3, b: 4) }
	  |               ^
""",
	"""
	Argument 'b' must not occur multiple times.

	<document>:1:21
	1 | { field(a: 1, a: 2, b: 3, b: 4) }
	  |                     ^

	<document>:1:27
	1 | { field(a: 1, a: 2, b: 3, b: 4) }
	  |                           ^
""",
)

private val oneOfTwoArgumentSetsErrors = listOf(
	"""
	Argument 'a' must not occur multiple times.

	<document>:1:7
	1 | { one(a: 1, a: 2) two(a: 1) }
	  |       ^

	<document>:1:13
	1 | { one(a: 1, a: 2) two(a: 1) }
	  |             ^
""",
)
