package testing

import io.fluidsonic.graphql.FieldSelectionExistenceRule
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.schema
import kotlin.test.Test

// GraphQL Spec — Field Selections
// https://spec.graphql.org/draft/#sec-Field-Selections
// https://spec.graphql.org/draft/#sec-Field-Selections.Explanatory-Text
class Sec5_3_1_FieldSelectionsTests {

	@Test
	fun testAcceptsFieldOnObject() {
		assertValidationRule(
			rule = ::FieldSelectionExistenceRule,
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
	fun testAcceptsFieldOnInterface() {
		assertValidationRule(
			rule = ::FieldSelectionExistenceRule,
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
	fun testAcceptsTypenameOnObject() {
		assertValidationRule(
			rule = ::FieldSelectionExistenceRule,
			errors = emptyList(),
			document = """
				|{ __typename }
			""",
			schema = """
				|type Query { name: String }
			""",
		)
	}

	@Test
	fun testAcceptsTypenameOnInterface() {
		assertValidationRule(
			rule = ::FieldSelectionExistenceRule,
			errors = emptyList(),
			document = """
				|{ pet { __typename } }
			""",
			schema = """
				|type Query { pet: Pet }
				|interface Pet { name: String }
				|type Dog implements Pet { name: String }
			""",
		)
	}

	@Test
	fun testAcceptsTypenameOnUnion() {
		assertValidationRule(
			rule = ::FieldSelectionExistenceRule,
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
	fun testRejectsFieldOnObject() {
		assertValidationRule(
			rule = ::FieldSelectionExistenceRule,
			errors = listOf(
				"""
				Cannot select nonexistent field 'unknownField' on type 'Query'.

				<document>:1:3
				1 | { unknownField }
				  |   ^
			""",
			),
			document = """
				|{ unknownField }
			""",
			schema = """
				|type Query { name: String }
			""",
		)
	}

	@Test
	fun testRejectsFieldOnInterface() {
		assertValidationRule(
			rule = ::FieldSelectionExistenceRule,
			errors = listOf(
				"""
				Cannot select nonexistent field 'unknownField' on type 'Pet'.

				<document>:1:9
				1 | { pet { unknownField } }
				  |         ^
			""",
			),
			document = """
				|{ pet { unknownField } }
			""",
			schema = """
				|type Query { pet: Pet }
				|interface Pet { name: String }
				|type Dog implements Pet { name: String }
			""",
		)
	}

	@Test
	fun testAcceptsInlineFragmentField() {
		assertValidationRule(
			rule = ::FieldSelectionExistenceRule,
			errors = emptyList(),
			document = """
				|{ catOrDog { ... on Dog { name } } }
			""",
			schema = """
				|type Query { catOrDog: CatOrDog }
				|type Cat { name: String }
				|type Dog { name: String }
				|union CatOrDog = Cat | Dog
			""",
		)
	}

	// Counter Example № 77, verbatim — §3.8's only worked counter-example, and it doubles as §5.3.1's Counter Example
	// № 126, which makes the same point about a union. A union defines no field of its own, so neither `name` nor
	// `height` may be selected directly on one even though both members define one of them.
	//
	// graphql@17.0.2 reports the same two violations in the same order, worded
	// `Cannot query field "name" on type "SearchResult". Did you mean to use an inline fragment on "Photo" or
	// "Person"?` — the suggestion clause and the verb are a registered §5.3.1 divergence (see README.md).
	// https://spec.graphql.org/draft/#sec-Unions
	@Test
	fun testRejectsFieldOnUnion() {
		assertValidationRule(
			rule = ::FieldSelectionExistenceRule,
			errors = listOf(
				"""
				Cannot select nonexistent field 'name' on type 'SearchResult'.

				<document>:1:23
				1 | { firstSearchResult { name height } }
				  |                       ^
			""",
				"""
				Cannot select nonexistent field 'height' on type 'SearchResult'.

				<document>:1:28
				1 | { firstSearchResult { name height } }
				  |                            ^
			""",
			),
			document = """
				|{ firstSearchResult { name height } }
			""",
			schema = """
				|type SearchQuery { firstSearchResult: SearchResult }
				|union SearchResult = Photo | Person
				|type Person { name: String age: Int }
				|type Photo { height: Int width: Int }
				|schema { query: SearchQuery }
			""",
		)
	}

	// §5.3.1 scopes the rule to Object, Interface and Union types, so a selection set below a *scalar*-typed field is
	// out of its reach entirely — `ScalarLeavesRule` (§5.3.3) is the rule that reports this document, and it is the
	// only one upstream reports it with either.
	// https://spec.graphql.org/draft/#sec-Field-Selections.Formal-Specification
	@Test
	fun testIgnoresSelectionOnScalarTypedField() {
		assertValidationRule(
			rule = ::FieldSelectionExistenceRule,
			errors = emptyList(),
			document = """
				|{ pet { name { sub } } }
			""",
			schema = """
				|type Query { pet: Pet }
				|interface Pet { name: String }
				|type Dog implements Pet { name: String }
			""",
		)
	}

	// Counter Example № 122, first fragment — the field must be defined on the fragment's own type condition.
	// graphql@17.0.2: `Cannot query field "meowVolume" on type "Dog". Did you mean "barkVolume"?` at 1:35.
	@Test
	fun testRejectsFieldNotDefinedOnFragmentType() {
		assertValidationRule(
			rule = ::FieldSelectionExistenceRule,
			errors = listOf(
				"""
				Cannot select nonexistent field 'meowVolume' on type 'Dog'.

				<document>:1:35
				1 | fragment fieldNotDefined on Dog { meowVolume } query q { dog { ...fieldNotDefined } }
				  |                                   ^
			""",
			),
			document = """
				|fragment fieldNotDefined on Dog { meowVolume } query q { dog { ...fieldNotDefined } }
			""",
			schema = PET_SCHEMA,
		)
	}

	// Counter Example № 122, second fragment. "There are no limitations on alias names" — it is the *target* field
	// name that must exist, so the error names `kawVolume` and not the alias `barkVolume`, and the caret sits on the
	// target. graphql@17.0.2 reports the same field, worded
	// `Cannot query field "kawVolume" on type "Dog". Did you mean "barkVolume"?`, but anchors on the whole field node
	// and so puts its caret on the alias instead.
	@Test
	fun testRejectsAliasedFieldWhoseTargetIsNotDefined() {
		assertValidationRule(
			rule = ::FieldSelectionExistenceRule,
			errors = listOf(
				"""
				Cannot select nonexistent field 'kawVolume' on type 'Dog'.

				<document>:2:15
				1 | fragment aliasedLyingFieldTargetNotDefined on Dog {
				2 |   barkVolume: kawVolume
				  |               ^
				3 | }
			""",
			),
			document = """
				|fragment aliasedLyingFieldTargetNotDefined on Dog {
				|  barkVolume: kawVolume
				|}
				|query q { dog { ...aliasedLyingFieldTargetNotDefined } }
			""",
			schema = PET_SCHEMA,
		)
	}

	// Counter Example № 124, verbatim. The fields of an interface's concrete implementers are irrelevant to an
	// interface-typed selection set: `nickname` exists on `Dog`, not on `Pet`.
	// graphql@17.0.2: `Cannot query field "nickname" on type "Pet". Did you mean to use an inline fragment on "Dog"?`
	@Test
	fun testRejectsFieldDefinedOnImplementersButNotOnInterface() {
		assertValidationRule(
			rule = ::FieldSelectionExistenceRule,
			errors = listOf(
				"""
				Cannot select nonexistent field 'nickname' on type 'Pet'.

				<document>:2:3
				1 | fragment definedOnImplementersButNotInterface on Pet {
				2 |   nickname
				  |   ^
				3 | }
			""",
			),
			document = """
				|fragment definedOnImplementersButNotInterface on Pet {
				|  nickname
				|}
				|query q { pet { ...definedOnImplementersButNotInterface } }
			""",
			schema = PET_SCHEMA,
		)
	}

	@Test
	fun testRejectsInlineFragmentUnknownField() {
		assertValidationRule(
			rule = ::FieldSelectionExistenceRule,
			errors = listOf(
				"""
				Cannot select nonexistent field 'unknown' on type 'Dog'.

				<document>:1:27
				1 | { catOrDog { ... on Dog { unknown } } }
				  |                           ^
			""",
			),
			document = """
				|{ catOrDog { ... on Dog { unknown } } }
			""",
			schema = """
				|type Query { catOrDog: CatOrDog }
				|type Cat { name: String }
				|type Dog { name: String }
				|union CatOrDog = Cat | Dog
			""",
		)
	}

	private companion object {

		// The §5 example schema, cut down to what §5.3.1's counter-examples reach.
		const val PET_SCHEMA = """
			|type Query { dog: Dog pet: Pet }
			|interface Pet { name: String }
			|type Dog implements Pet { name: String nickname: String barkVolume: Int }
			|type Cat implements Pet { name: String meowVolume: Int }
		"""
	}
}
