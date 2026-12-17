package io.fluidsonic.graphql

/**
 * Returns the elements of [value] if it is a Kotlin shape that stands for a GraphQL list, or `null` if it is not.
 *
 * The Kotlin counterpart of graphql-js's `isIterableObject`, which decides both what a resolver may hand back for a
 * list-typed field and what a variable value may be for a list-typed variable: any *object* carrying a callable
 * `Symbol.iterator`, so arrays, typed arrays, `Set`s, generators and hand-written iterables all qualify, while a
 * primitive string does not even though JavaScript strings are iterable (verified against graphql@17.0.2).
 *
 * `Collection` alone would be too narrow: a [Sequence] (the generator analogue) and the array types implement no
 * collection interface, yet a caller handing one over plainly meant a list. [String] is a `CharSequence` rather than
 * an [Iterable], so it is rejected here exactly as upstream — which is what lets §3.11.2's "if the value passed as
 * an input to a list type is not a list" rule turn a single string into a one-element list.
 *
 * The unsigned array types need no arm of their own: `UIntArray` and its three siblings implement `Collection`, so
 * `is Iterable<*>` already matches them.
 *
 * One predicate serves output completion ([DefaultFieldSelectionExecutor]) and variable input coercion
 * ([VariableInputConverter]) alike, so the two cannot drift apart on what counts as a list.
 */
// https://spec.graphql.org/draft/#CompleteValue()
// https://spec.graphql.org/draft/#sec-List.Input-Coercion
internal fun listElementsOrNull(value: Any): Iterable<*>? = when (value) {
	is Iterable<*> -> value
	is Sequence<*> -> value.asIterable()
	is Array<*> -> value.asList()
	is BooleanArray -> value.asList()
	is ByteArray -> value.asList()
	is CharArray -> value.asList()
	is DoubleArray -> value.asList()
	is FloatArray -> value.asList()
	is IntArray -> value.asList()
	is LongArray -> value.asList()
	is ShortArray -> value.asList()
	else -> null
}
