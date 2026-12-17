package io.fluidsonic.graphql

/** The three kinds of GraphQL operations: query, mutation, and subscription. */
// https://spec.graphql.org/draft/#OperationType
public enum class GOperationType {

	query,
	mutation,
	subscription,
	;

	/** The conventional root type name for this operation (`Query`, `Mutation`, or `Subscription`). */
	// https://spec.graphql.org/draft/#sec-Root-Operation-Types.Default-Root-Operation-Type-Names
	public val defaultObjectTypeName: String
		get() = when (this) {
			query -> GLanguage.defaultQueryTypeName
			mutation -> GLanguage.defaultMutationTypeName
			subscription -> GLanguage.defaultSubscriptionTypeName
		}
}
