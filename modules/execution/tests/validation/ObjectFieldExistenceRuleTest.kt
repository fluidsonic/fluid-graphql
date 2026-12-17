package testing

import io.fluidsonic.graphql.ObjectFieldExistenceRule
import kotlin.test.Test

class ObjectFieldExistenceRuleTest {

	@Test
	fun testAcceptsFieldNamesThatExist() {
		assertValidationRule(
			rule = ::ObjectFieldExistenceRule,
			errors = emptyList(),
			document = """
				|{
				|   id(input: { exists: true })
				|}
			""",
			schema = """
				|type Query {
				|   id(input: Input): ID
				|}
				|
				|input Input {
				|   exists: Boolean
				|}
			""",
		)
	}

	@Test
	fun testIgnoresFieldOnNonInputTypeNestedInInputType() {
		assertValidationRule(
			rule = ::ObjectFieldExistenceRule,
			errors = emptyList(),
			document = """
				|{
				|   id(input: { scalar: { irrelevant: true } })
				|}
			""",
			schema = """
				|type Query {
				|   id(input: Input): ID
				|}
				|
				|input Input {
				|   scalar: Scalar
				|}
				|
				|scalar Scalar
			""",
		)
	}

	// Moved here from `ArgumentExistenceRuleTest` when §5.4.1's rule stopped duplicating §5.6.2: this rule is the one
	// that owns an input object's field names.
	@Test
	fun testAcceptsKnownInputField() {
		assertValidationRule(
			rule = ::ObjectFieldExistenceRule,
			errors = emptyList(),
			document = """
				|{
				|   id(input: { argument: "value" }) @include(if: true)
				|}
			""",
			schema = """
				|input Input { argument: String }
				|type Query {
				|   id(input: Input): ID
				|}
			""",
		)
	}

	@Test
	fun testIgnoresObjectValueFieldsOfScalar() {
		assertValidationRule(
			rule = ::ObjectFieldExistenceRule,
			errors = emptyList(),
			document = """
				|{
				|   id(input: { scalar: { doesNotExist: true } })
				|}
			""",
			schema = """
				|input Input { scalar: Scalar }
				|scalar Scalar
				|type Query {
				|   id(input: Input): ID
				|}
			""",
		)
	}

	// A directive's input object argument is reached the same way a field's is.
	@Test
	fun testRejectsUnknownInputField() {
		assertValidationRule(
			rule = ::ObjectFieldExistenceRule,
			errors = listOf(
				"""
					Unknown field 'noSuchArgument' for input object type 'Input'.

					<document>:2:16
					1 | {
					2 |    id(input: { noSuchArgument: "value" }) @foo(input: { bar: 2 })
					  |                ^
					3 | }

					<document>:2:7
					1 | scalar Scalar
					2 | input Input { scalar: Scalar }
					  |       ^
					3 | type Query {
				""",
				"""
					Unknown field 'bar' for input object type 'Input'.

					<document>:2:57
					1 | {
					2 |    id(input: { noSuchArgument: "value" }) @foo(input: { bar: 2 })
					  |                                                         ^
					3 | }

					<document>:2:7
					1 | scalar Scalar
					2 | input Input { scalar: Scalar }
					  |       ^
					3 | type Query {
				""",
			),
			document = """
				|{
				|   id(input: { noSuchArgument: "value" }) @foo(input: { bar: 2 })
				|}
			""",
			schema = """
				|scalar Scalar
				|input Input { scalar: Scalar }
				|type Query {
				|   id(input: Input): ID
				|}
				|
				|directive @foo(input: Input) on FIELD
			""",
		)
	}

	@Test
	fun testRejectsFieldNamesThatDontExist() {
		assertValidationRule(
			rule = ::ObjectFieldExistenceRule,
			errors = listOf(
				"""
					Unknown field 'doesNotExist' for input object type 'Input'.

					<document>:4:10
					3 |       input: {
					4 |          doesNotExist: true
					  |          ^
					5 |          nested: { doesNotExist: true }

					<document>:5:7
					4 | 
					5 | input Input {
					  |       ^
					6 |    exists: Boolean
				""",
				"""
					Unknown field 'doesNotExist' for input object type 'OtherInput'.

					<document>:5:20
					4 |          doesNotExist: true
					5 |          nested: { doesNotExist: true }
					  |                    ^
					6 |       }

					<document>:10:7
					 9 | 
					10 | input OtherInput {
					   |       ^
					11 |    exists: Boolean
				""",
			),
			document = """
				|{
				|   id(
				|      input: {
				|         doesNotExist: true
				|         nested: { doesNotExist: true }
                |      }
				|   )
				|}
			""",
			schema = """
				|type Query {
				|   id(input: Input): ID
				|}
				|
				|input Input {
				|   exists: Boolean
				|   nested: OtherInput
				|}
				|
				|input OtherInput {
				|   exists: Boolean
				|}
			""",
		)
	}
}
