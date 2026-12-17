package testing

import io.fluidsonic.graphql.SubscriptionRootFieldExclusivityRule
import kotlin.test.Test

// The single root field of a subscription must not be an introspection field. That is a property of the
// field being selected, so an alias must not hide it.
// https://spec.graphql.org/draft/#sec-Single-Root-Field
class SubscriptionRootFieldExclusivityRuleTest {

	@Test
	fun testRejectsAliasedIntrospectionRootField() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = listOf(
				"""
				Subscription operations must have exactly one root field.

				<document>:1:20
				1 | subscription sub { t: __typename }
				  |                    ^
			""",
			),
			document = """
				|subscription sub { t: __typename }
			""",
			schema = """
				|type Query { id: ID }
				|type Subscription { newMessage: String }
			""",
		)
	}

	// `CollectSubscriptionFields()` states that a selection in a subscription's root selection set "must not provide
	// the @skip directive" and "must not provide the @include directive" — the single-root-field property has to be
	// decidable without runtime variables.
	// https://spec.graphql.org/draft/#CollectSubscriptionFields()
	// https://spec.graphql.org/draft/#sec-Single-Root-Field.Explanatory-Text
	@Test
	fun testRejectsSkipOnRootField() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = listOf(
				"""
				Subscription operations must not provide the '@skip' or '@include' directive on a root selection.

				<document>:1:45
				1 | subscription sub(${'$'}v: Boolean!) { newMessage @skip(if: ${'$'}v) }
				  |                                             ^
			""",
			),
			document = """
				|subscription sub(${'$'}v: Boolean!) { newMessage @skip(if: ${'$'}v) }
			""",
			schema = """
				|type Query { id: ID }
				|type Subscription { newMessage: String }
			""",
		)
	}

	// https://spec.graphql.org/draft/#CollectSubscriptionFields()
	@Test
	fun testRejectsIncludeOnRootField() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = listOf(
				"""
				Subscription operations must not provide the '@skip' or '@include' directive on a root selection.

				<document>:1:45
				1 | subscription sub(${'$'}v: Boolean!) { newMessage @include(if: ${'$'}v) { body } }
				  |                                             ^
			""",
			),
			document = """
				|subscription sub(${'$'}v: Boolean!) { newMessage @include(if: ${'$'}v) { body } }
			""",
			schema = messageSchema,
		)
	}

	// `CollectSubscriptionFields()` recurses through a fragment spread, so the ban reaches the spread itself.
	// https://spec.graphql.org/draft/#CollectSubscriptionFields()
	@Test
	fun testRejectsSkipOnRootFragmentSpread() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = listOf(
				"""
				Subscription operations must not provide the '@skip' or '@include' directive on a root selection.

				<document>:1:47
				1 | subscription sub(${'$'}v: Boolean!) { ...subFields @skip(if: ${'$'}v) }
				  |                                               ^
				2 | fragment subFields on Subscription { newMessage { body } }
			""",
			),
			document = """
				|subscription sub(${'$'}v: Boolean!) { ...subFields @skip(if: ${'$'}v) }
				|fragment subFields on Subscription { newMessage { body } }
			""",
			schema = messageSchema,
		)
	}

	// https://spec.graphql.org/draft/#CollectSubscriptionFields()
	@Test
	fun testRejectsSkipOnRootInlineFragment() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = listOf(
				"""
				Subscription operations must not provide the '@skip' or '@include' directive on a root selection.

				<document>:1:54
				1 | subscription sub(${'$'}v: Boolean!) { ... on Subscription @skip(if: ${'$'}v) { newMessage { body } } }
				  |                                                      ^
			""",
			),
			document = """
				|subscription sub(${'$'}v: Boolean!) { ... on Subscription @skip(if: ${'$'}v) { newMessage { body } } }
			""",
			schema = messageSchema,
		)
	}

	// A fragment's own top-level selections are root selections too — `CollectSubscriptionFields()` applies the ban to
	// each selection of the selection set it recurses into, not only to the operation's literal selection set.
	// https://spec.graphql.org/draft/#CollectSubscriptionFields()
	@Test
	fun testRejectsSkipOnFieldReachedThroughFragment() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = listOf(
				"""
				Subscription operations must not provide the '@skip' or '@include' directive on a root selection.

				<document>:2:49
				1 | subscription sub(${'$'}v: Boolean!) { ...subFields }
				2 | fragment subFields on Subscription { newMessage @skip(if: ${'$'}v) { body } }
				  |                                                 ^
			""",
			),
			document = """
				|subscription sub(${'$'}v: Boolean!) { ...subFields }
				|fragment subFields on Subscription { newMessage @skip(if: ${'$'}v) { body } }
			""",
			schema = messageSchema,
		)
	}

	// The ban stops at the root selection set: `CollectSubscriptionFields()` never descends into a field's own
	// selection set, so a conditional selection below the root leaves the root field count decidable.
	// https://spec.graphql.org/draft/#CollectSubscriptionFields()
	@Test
	fun testAcceptsSkipBelowRootSelectionSet() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = emptyList(),
			document = """
				|subscription sub(${'$'}v: Boolean!) { newMessage { body @skip(if: ${'$'}v) } }
			""",
			schema = messageSchema,
		)
	}

	// Every offending directive of one operation is reported by a single error, and that error replaces the
	// single-root-field one: a runtime-conditional selection makes the root field count unknowable to begin with.
	// https://spec.graphql.org/draft/#sec-Single-Root-Field.Explanatory-Text
	@Test
	fun testReportsEveryOffendingDirectiveInsteadOfRootFieldCount() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = listOf(
				"""
				Subscription operations must not provide the '@skip' or '@include' directive on a root selection.

				<document>:1:45
				1 | subscription sub(${'$'}v: Boolean!) { newMessage @skip(if: ${'$'}v) { body } newComment @include(if: ${'$'}v) { body } }
				  |                                             ^

				<document>:1:79
				1 | subscription sub(${'$'}v: Boolean!) { newMessage @skip(if: ${'$'}v) { body } newComment @include(if: ${'$'}v) { body } }
				  |                                                                               ^
			""",
			),
			document = """
				|subscription sub(${'$'}v: Boolean!) { newMessage @skip(if: ${'$'}v) { body } newComment @include(if: ${'$'}v) { body } }
			""",
			schema = messageSchema,
		)
	}

	@Test
	fun testAcceptsAliasedRegularRootField() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = emptyList(),
			document = """
				|subscription sub { __alias: newMessage }
			""",
			schema = """
				|type Query { id: ID }
				|type Subscription { newMessage: String }
			""",
		)
	}

	// `CollectSubscriptionFields()` applies `DoesFragmentTypeApply()` before collecting anything, so a fragment whose
	// type condition cannot match the subscription root type contributes no root fields at all. graphql@17.0.2 reports
	// nothing for either of the next two documents.
	// https://spec.graphql.org/draft/#sec-Single-Root-Field.Formal-Specification
	@Test
	fun testIgnoresInlineFragmentWhoseTypeConditionDoesNotApply() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = emptyList(),
			document = """
				|subscription sub { ... on Query { id id2 } }
			""",
			schema = twoRootFieldSchema,
		)
	}

	// https://spec.graphql.org/draft/#sec-Single-Root-Field.Formal-Specification
	@Test
	fun testIgnoresFragmentSpreadWhoseTypeConditionDoesNotApply() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = emptyList(),
			document = """
				|subscription sub { ...f }
				|fragment f on Query { id id2 }
			""",
			schema = twoRootFieldSchema,
		)
	}

	// An inline fragment with no type condition always applies, so its selections are root selections.
	@Test
	fun testAcceptsUntypedInlineFragment() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = emptyList(),
			document = """
				|subscription sub { ... { newMessage } }
			""",
			schema = twoRootFieldSchema,
		)
	}

	// `CollectSubscriptionFields()` keys its map by *response name*, so two selections of the same field are one entry.
	@Test
	fun testAcceptsTwoFieldsSharingOneResponseName() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = emptyList(),
			document = """
				|subscription sub { newMessage newMessage }
			""",
			schema = twoRootFieldSchema,
		)
	}

	// The `visitedFragments` clause: a fragment already collected is not collected again, so a self-spreading fragment
	// terminates. This is also where graphql@17.0.2 differs — its `collectFields` throws `RangeError: Maximum call
	// stack size exceeded` on this document rather than answering.
	// https://spec.graphql.org/draft/#sec-Single-Root-Field.Formal-Specification
	@Test
	fun testAcceptsSelfSpreadingFragment() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = emptyList(),
			document = """
				|subscription sub { ...f }
				|fragment f on Subscription { ...f newMessage }
			""",
			schema = twoRootFieldSchema,
		)
	}

	// A root selection set that collects nothing is not "exactly one entry" either, but this rule stays silent: every
	// such document is already rejected by the rule that owns the fragment which produced it — here
	// `FragmentSelectionExistenceRule` — so reporting it again would only add a second, location-less error.
	// graphql@17.0.2 likewise reports nothing.
	// https://spec.graphql.org/draft/#sec-Single-Root-Field.Formal-Specification
	@Test
	fun testIgnoresSubscriptionWhoseOnlySpreadNamesNoFragment() {
		assertValidationRule(
			rule = ::SubscriptionRootFieldExclusivityRule,
			errors = emptyList(),
			document = """
				|subscription sub { ...missing }
			""",
			schema = twoRootFieldSchema,
		)
	}

	private companion object {

		// Two root fields on both the query and the subscription root type, so that a non-applying fragment carrying
		// two fields would trip the count check if it were collected.
		const val twoRootFieldSchema = """
			|type Query { id: ID id2: ID }
			|type Subscription { newMessage: String newComment: String }
		"""

		// A composite root field, so that a fixture can put a selection below the root selection set.
		const val messageSchema = """
			|type Query { id: ID }
			|type Subscription { newMessage: Message newComment: Message }
			|type Message { body: String }
		"""
	}
}
