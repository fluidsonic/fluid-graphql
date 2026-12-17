package testing

import io.fluidsonic.graphql.SubscriptionRootFieldExclusivityRule
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.schema
import kotlin.test.Test

// GraphQL Spec — Single Root Field
// https://spec.graphql.org/draft/#sec-Single-Root-Field
class Sec5_2_4_SubscriptionTests {

	@Test
	fun testValidSubscriptionWithSingleField() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = emptyList(),
			document = """
				|subscription sub { newMessage }
			""",
			schema = """
				|type Query { id: ID }
				|type Subscription { newMessage: String }
			""",
		)
	}

	@Test
	fun testValidSubscriptionWithFragment() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = emptyList(),
			document = """
				|subscription sub { ...subFields }
				|fragment subFields on Subscription { newMessage }
			""",
			schema = """
				|type Query { id: ID }
				|type Subscription { newMessage: String }
			""",
		)
	}

	@Test
	fun testInvalidSubscriptionWithMultipleFields() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = listOf(
				"""
				Subscription operations must have exactly one root field.

				<document>:1:20
				1 | subscription sub { newMessage newComment }
				  |                    ^

				<document>:1:31
				1 | subscription sub { newMessage newComment }
				  |                               ^
			""",
			),
			document = """
				|subscription sub { newMessage newComment }
			""",
			schema = """
				|type Query { id: ID }
				|type Subscription { newMessage: String newComment: String }
			""",
		)
	}

	// Counter Example № 119, verbatim — a fragment's own top-level selections are root selections, so spreading one
	// that carries two fields is the same violation as writing them out. graphql@17.0.2 reports the same violation but
	// attaches only the second field's location; fluid attaches both.
	// https://spec.graphql.org/draft/#sec-Single-Root-Field.Explanatory-Text
	@Test
	fun testInvalidSubscriptionWithMultipleFieldsInFragment() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = listOf(
				"""
				Subscription operations must have exactly one root field.

				<document>:2:50
				1 | subscription sub { ...multipleSubscriptions }
				2 | fragment multipleSubscriptions on Subscription { newMessage { body sender } disallowedSecondRootField }
				  |                                                  ^

				<document>:2:77
				1 | subscription sub { ...multipleSubscriptions }
				2 | fragment multipleSubscriptions on Subscription { newMessage { body sender } disallowedSecondRootField }
				  |                                                                             ^
			""",
			),
			document = """
				|subscription sub { ...multipleSubscriptions }
				|fragment multipleSubscriptions on Subscription { newMessage { body sender } disallowedSecondRootField }
			""",
			schema = """
				|type Query { id: ID }
				|type Subscription { newMessage: Message disallowedSecondRootField: String }
				|type Message { body: String sender: String }
			""",
		)
	}

	@Test
	fun testInvalidSubscriptionWithIntrospection() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = listOf(
				"""
				Subscription operations must have exactly one root field.

				<document>:1:20
				1 | subscription sub { __typename }
				  |                    ^
			""",
			),
			document = """
				|subscription sub { __typename }
			""",
			schema = """
				|type Query { id: ID }
				|type Subscription { newMessage: String }
			""",
		)
	}
}
