package io.fluidsonic.graphql

/**
 * Reports [type] if [declaredNames] already holds its name, or if it carries a name the specification reserves,
 * adding its name to [declaredNames] either way.
 *
 * Reserved are the five built-in scalar names and every name beginning with `__`, which covers the eight
 * introspection type names. Directive names are *not* subject to this rule: a user-declared `@deprecated`
 * legitimately replaces the built-in one — see [validateDirectiveName].
 *
 * One error per definition beyond the first, so three definitions of one name yield two errors, the count graphql-js
 * reports. A reserved name is no exception: its three definitions yield the reserved-name error once and a
 * duplicate-name error per repeat, which is what upstream reports across its two pipelines. Reported into a list
 * rather than thrown, so that the [GSchema] factory throws these together with the other structural problems it
 * finds instead of discarding them all but the first.
 */
// https://spec.graphql.org/draft/#sec-Schema
internal fun validateTypeName(type: GNamedType, declaredNames: MutableSet<String>, errors: MutableList<GError>) {
	val message = when {
		// Checked before the two reserved-name branches so that a reserved name declared repeatedly is reported as a
		// repeat rather than as a reserved name over and over: upstream reports the reserved name once, from
		// `validateSchema()` reading the one type its keyed type map ends up holding.
		!declaredNames.add(type.name) ->
			"There can be only one type named \"${type.name}\"."

		// Deliberately stricter than graphql-js, which reports this from `validateSchema()` instead of
		// refusing to build the schema.
		GLanguage.isValidIntrospectionName(type.name) ->
			"Name \"${type.name}\" must not begin with \"__\", which is reserved by GraphQL introspection."

		// This enforces "a service must not include a type called `Int` and use it to represent anything else".
		// https://spec.graphql.org/draft/#sec-Scalars.Built-in-Scalars
		//
		// Deliberately stricter than graphql-js, which discards an SDL redefinition silently and throws
		// programmatically only for the built-ins its introspection types happen to make reachable.
		type.name in builtinScalarTypeNames ->
			"Cannot redefine built-in scalar type \"${type.name}\"."

		else -> return
	}

	errors += GError(message = message, nodes = listOf(type.nameNode))
}
