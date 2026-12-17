package testing

import io.fluidsonic.graphql.SelectionUnambiguityRule
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.schema
import kotlin.test.Test

// GraphQL Spec — Field Selection Merging
// https://spec.graphql.org/draft/#sec-Field-Selection-Merging
// https://spec.graphql.org/draft/#sec-Field-Selection-Merging.Explanatory-Text
// https://spec.graphql.org/draft/#SameResponseShape()
//
// Expected errors live in `FieldSelectionMergingErrors.kt`. Each message line there is hand-written from the upstream
// (graphql-js) catalogue; only the `<document>:line:column` blocks are taken from the test harness.
//
// §5.3.2's own worked examples are in `Sec5_3_2_FieldSelectionMergingSpecExampleTests`.
class Sec5_3_2_FieldSelectionMergingTests {

	@Test
	fun testAcceptsIdenticalFields() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = emptyList(),
			document = """
				|{ foo foo }
			""",
			schema = """
				|type Query { foo: String }
			""",
		)
	}

	@Test
	fun testAcceptsIdenticalAliasedFields() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = emptyList(),
			document = """
				|{ x: foo x: foo }
			""",
			schema = """
				|type Query { foo: String }
			""",
		)
	}

	@Test
	fun testAcceptsSameAliasOnFragments() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = emptyList(),
			document = """
				|{
				|  ...frag1
				|  ...frag2
				|}
				|fragment frag1 on Query { foo }
				|fragment frag2 on Query { foo }
			""",
			schema = """
				|type Query { foo: String }
			""",
		)
	}

	@Test
	fun testAcceptsIdenticalFieldArgs() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = emptyList(),
			document = """
				|{ foo(a: 1) foo(a: 1) }
			""",
			schema = """
				|type Query { foo(a: Int): String }
			""",
		)
	}

	// The fixture has different return types (ID vs Int) as well, but the differing field names are checked first.
	@Test
	fun testRejectsDifferentReturnTypeSameAlias() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = differentReturnTypeSameAliasErrors,
			document = """
				|{ id id: foo }
			""",
			schema = """
				|type Query { id: ID, foo: Int }
			""",
		)
	}

	@Test
	fun testRejectsConflictingArgsSameAlias() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = conflictingArgsSameAliasErrors,
			document = """
				|{ x: foo(a: 1) x: foo(a: 2) }
			""",
			schema = """
				|type Query { foo(a: Int): String }
			""",
		)
	}

	// One error per conflicting pair, so n conflicting selections yield n * (n - 1) / 2 errors.
	@Test
	fun testRejectsTwoConflictingSelectionsWithOneError() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = twoConflictingSelectionsErrors,
			document = """
				|{ foo(bar: 1) foo(bar: 2) }
			""",
			schema = """
				|type Query { foo(bar: Int): String }
			""",
		)
	}

	@Test
	fun testRejectsThreeConflictingSelectionsWithThreeErrors() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = threeConflictingSelectionsErrors,
			document = """
				|{ foo(bar: 1) foo(bar: 2) foo(bar: 3) }
			""",
			schema = """
				|type Query { foo(bar: Int): String }
			""",
		)
	}

	@Test
	fun testRejectsFourConflictingSelectionsWithSixErrors() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = fourConflictingSelectionsErrors,
			document = """
				|{ foo(bar: 1) foo(bar: 2) foo(bar: 3) foo(bar: 4) }
			""",
			schema = """
				|type Query { foo(bar: Int): String }
			""",
		)
	}

	// The next three pin how the per-selection-set checks and the pairwise sub-selection recursion add up. They
	// overlap without duplicating: a conflict inside one field's sub-selection is reported once by that selection
	// set, and once more per pair of enclosing fields that must merge.
	@Test
	fun testReportsANestedConflictOnceWhenTheEnclosingFieldIsSelectedOnce() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = nestedConflictUnderSingleFieldErrors,
			document = """
				|{ o { k: a k: b } }
			""",
			schema = """
				|type Query { o: O }
				|type O { a: String, b: Int }
			""",
		)
	}

	@Test
	fun testReportsThreeErrorsWhenBothTheEnclosingFieldsAndTheirSubfieldsConflict() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = enclosingAndSubfieldConflictErrors,
			document = """
				|{ o { k: a k: b } o { k: a k: b } }
			""",
			schema = """
				|type Query { o: O }
				|type O { a: String, b: Int }
			""",
		)
	}

	@Test
	fun testReportsTwoErrorsWhenOnlyOneSubSelectionConflictsInternally() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = oneSubSelectionConflictErrors,
			document = """
				|{ o { k: a k: b } o { k: b } }
			""",
			schema = """
				|type Query { o: O }
				|type O { a: String, b: Int }
			""",
		)
	}

	@Test
	fun testReportsDifferentFieldNamesAsReason() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = differentFieldNamesReasonErrors,
			document = """
				|{ x: foo x: bar }
			""",
			schema = """
				|type Query { foo: String, bar: String }
			""",
		)
	}

	@Test
	fun testReportsDifferingArgumentsAsReason() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = differingArgumentsReasonErrors,
			document = """
				|{ foo(a: 1) foo(a: 2) }
			""",
			schema = """
				|type Query { foo(a: Int): String }
			""",
		)
	}

	// Fields of two distinct object types can never be part of the same response, so their names and arguments
	// are not compared — but their return types still have to be mergeable.
	@Test
	fun testReportsConflictingTypesAsReason() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = conflictingTypesReasonErrors,
			document = """
				|fragment f on Pet {
				|   ... on Dog { name }
				|   ... on Cat { name }
				|}
			""",
			schema = """
				|interface Pet { id: ID }
				|type Dog implements Pet { id: ID, name: String }
				|type Cat implements Pet { id: ID, name: String! }
				|type Query { pet: Pet }
			""",
		)
	}

	@Test
	fun testReportsConflictingListTypesAsReason() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = conflictingListTypesReasonErrors,
			document = """
				|fragment f on Pet {
				|   ... on Dog { tags }
				|   ... on Cat { tags }
				|}
			""",
			schema = """
				|interface Pet { id: ID }
				|type Dog implements Pet { id: ID, tags: [String] }
				|type Cat implements Pet { id: ID, tags: [[String]] }
				|type Query { pet: Pet }
			""",
		)
	}

	@Test
	fun testReportsNestedSubfieldConflictAsReason() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = nestedSubfieldReasonErrors,
			document = """
				|{ o { o { k: a } } o { o { k: b } } }
			""",
			schema = """
				|type Query { o: O }
				|type O { o: O, k: String, a: String, b: String }
			""",
		)
	}

	// Several conflicts below the same pair of fields are joined with " and ".
	@Test
	fun testReportsSeveralNestedSubfieldConflictsAsReason() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = severalNestedSubfieldReasonsErrors,
			document = """
				|{ o { p { k: m j: m } } o { p { k: n j: n } } }
			""",
			schema = """
				|type Query { o: O }
				|type O { o: O, p: P }
				|type P { k: String, j: String, m: String, n: String }
			""",
		)
	}

	// `SameResponseShape()` descends sub-selections even where `FieldsInSetCanMerge()` skipped the name and argument
	// checks because the two parents are mutually exclusive object types.
	// https://spec.graphql.org/draft/#sec-Field-Selection-Merging.Formal-Specification
	@Test
	fun testRejectsSameResponseShapeConflictBelowMutuallyExclusiveParents() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = sameResponseShapeBelowExclusiveParentsErrors,
			document = """
				|fragment f on Pet { ... on Dog { fr: friend { v: name } } ... on Cat { fr: friend { v: meowVolume } } }
			""",
			schema = FRIEND_SCHEMA,
		)
	}

	// The `or if either is not an Object Type` branch of the exclusivity test: `Pet` is an interface, so the pair is
	// *not* mutually exclusive and the differing field names are compared after all.
	// https://spec.graphql.org/draft/#sec-Field-Selection-Merging.Formal-Specification
	@Test
	fun testRejectsDifferentFieldNamesWhenOneParentIsNotAnObjectType() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = differentFieldNamesAcrossInterfaceAndObjectErrors,
			document = """
				|fragment f on Pet { v: name ... on Dog { v: nickname } }
			""",
			schema = FRIEND_SCHEMA,
		)
	}

	// "identical sets of arguments" — a *set*, so the order the arguments appear in does not matter.
	// https://spec.graphql.org/draft/#sec-Field-Selection-Merging.Formal-Specification
	@Test
	fun testAcceptsIdenticalArgumentsInDifferentOrder() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = emptyList(),
			document = """
				|{ foo(a: 1, b: 2) foo(b: 2, a: 1) }
			""",
			schema = """
				|type Query { foo(a: Int, b: Int): String }
			""",
		)
	}

	// Argument *nodes* are compared, not coerced values, so omitting an argument that has a default value is a
	// conflict with giving it that value explicitly. graphql@17.0.2 reports the same conflict at the same positions.
	// https://spec.graphql.org/draft/#sec-Field-Selection-Merging.Formal-Specification
	@Test
	fun testRejectsOmittedArgumentThatHasADefaultValue() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = omittedArgumentWithDefaultErrors,
			document = """
				|{ foo(a: 1, b: 1) foo(a: 1) }
			""",
			schema = """
				|type Query { foo(a: Int, b: Int = 1): String }
			""",
		)
	}

	// `@skip` and `@include` are ignored: their arguments may be variables, so two selections that could never both be
	// present at runtime must still be mergeable statically. Upstream ignores them too.
	@Test
	fun testIgnoresSkipAndIncludeWhenDecidingExclusivity() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = skipAndIncludeIgnoredErrors,
			document = """
				|{ x: a @skip(if: true) x: b @include(if: true) }
			""",
			schema = """
				|type Query { a: String b: Int }
			""",
		)
	}

	// An introspection meta-field has no field definition on its parent type, so its return type is unknown and the
	// pair is never shape-checked. Upstream's `getFieldDef` finds no definition either and likewise reports nothing.
	@Test
	fun testDoesNotShapeCheckMetaFields() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = emptyList(),
			document = """
				|fragment f on Pet { ... on Dog { v: __typename } ... on Cat { v: meowVolume } }
			""",
			schema = FRIEND_SCHEMA,
		)
	}

	private companion object {

		// `friend` is what lets a fixture put a conflicting sub-selection below a mutually exclusive pair.
		const val FRIEND_SCHEMA = """
			|interface Pet { name: String nickname: String }
			|type Dog implements Pet { name: String nickname: String friend: Dog }
			|type Cat implements Pet { name: String nickname: String meowVolume: Int friend: Cat }
			|type Query { pet: Pet }
		"""
	}

	// `SameResponseShape()` on its own. The two parents are mutually exclusive object types, so `FieldsInSetCanMerge()`
	// skips its name/argument comparison and only the response-shape check can be the reporter. graphql@17.0.2 reports
	// the identical message for each rejecting case below.
	@Test
	fun testRejectsNullableAgainstNonNullReturnTypeBelowExclusiveParents() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = listOf(
				"""
					Fields "f" conflict because they return conflicting types "String" and "String!". Use different aliases on the fields to fetch both if this was intentional.

					<document>:1:31
					1 | { i { ... on ScalarNullable { f } ... on ScalarNonNull { f } } }
					  |                               ^

					<document>:1:58
					1 | { i { ... on ScalarNullable { f } ... on ScalarNonNull { f } } }
					  |                                                          ^
				""",
			),
			document = """
				|{ i { ... on ScalarNullable { f } ... on ScalarNonNull { f } } }
			""",
			schema = sameResponseShapeSchema,
		)
	}

	// The only case that pins step 3's item-unwrap loop: both types are lists, so the algorithm has to recurse into
	// the item types rather than compare the wrappers.
	@Test
	fun testRejectsDifferingListDepthBelowExclusiveParents() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = listOf(
				"""
					Fields "f" conflict because they return conflicting types "[String]" and "[[String]]". Use different aliases on the fields to fetch both if this was intentional.

					<document>:1:29
					1 | { i { ... on ListNullable { f } ... on ListDeep { f } } }
					  |                             ^

					<document>:1:51
					1 | { i { ... on ListNullable { f } ... on ListDeep { f } } }
					  |                                                   ^
				""",
			),
			document = """
				|{ i { ... on ListNullable { f } ... on ListDeep { f } } }
			""",
			schema = sameResponseShapeSchema,
		)
	}

	// Pins that the Non-Null wrappers are unwrapped and compared rather than treated as a conflict in themselves.
	@Test
	fun testAcceptsIdenticalNonNullReturnTypesBelowExclusiveParents() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = emptyList(),
			document = """
				|{ i { ... on ScalarNonNull { f } ... on ScalarNonNull2 { f } } }
			""",
			schema = sameResponseShapeSchema,
		)
	}
}

private const val sameResponseShapeSchema = """
	|interface I { id: ID }
	|type ScalarNullable implements I { id: ID f: String }
	|type ScalarNonNull implements I { id: ID f: String! }
	|type ScalarNonNull2 implements I { id: ID f: String! }
	|type ListNullable implements I { id: ID f: [String] }
	|type ListDeep implements I { id: ID f: [[String]] }
	|type Query { i: I }
"""
