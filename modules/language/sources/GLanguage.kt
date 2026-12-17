package io.fluidsonic.graphql

/**
 * Constants, built-in directive definitions, and validation utilities for the GraphQL language.
 *
 * The default directive definitions ([defaultDeprecatedDirective], [defaultIncludeDirective],
 * [defaultOneOfDirective], [defaultSkipDirective], [defaultSpecifiedByDirective]) are automatically
 * added to every schema built with the [GSchema] factory.
 *
 * Name validation functions follow the GraphQL October 2021 specification.
 */
// The five `directive @…` declarations below are Appendix D's, transcribed with its argument types, defaults and
// location lists.
// https://spec.graphql.org/draft/
// https://spec.graphql.org/draft/#sec-Appendix-Type-System-Definitions
public object GLanguage {

	// The three names below are the specification's default root operation type names, which a document may rely on
	// instead of writing a schema definition.
	// https://spec.graphql.org/draft/#sec-Root-Operation-Types.Default-Root-Operation-Type-Names
	/** Default conventional root type name for query operations. */
	public const val defaultQueryTypeName: String = "Query"

	/** Default conventional root type name for mutation operations. */
	public const val defaultMutationTypeName: String = "Mutation"

	/** Default conventional root type name for subscription operations. */
	public const val defaultSubscriptionTypeName: String = "Subscription"

	private const val introspectionNamePrefix = "__"
	private val nameRegex = Regex("[_A-Za-z][_0-9A-Za-z]*")

	/** The built-in `@deprecated` directive for marking schema elements as no longer supported. */
	public val defaultDeprecatedDirective: GDirectiveDefinition = GDirectiveDefinition(
		name = "deprecated",
		argumentDefinitions = listOf(
			GDirectiveArgumentDefinition(
				name = "reason",
				type = GStringTypeRef.nonNullableRef,
				description = "Explains why this element was deprecated, usually also including a suggestion for how to access supported similar data. " +
					"Formatted using the Markdown syntax, as specified by [CommonMark](https://commonmark.org/).",
				defaultValue = GStringValue("No longer supported"),
			),
		),
		description = "Marks an element of a GraphQL schema as no longer supported.",
		// https://spec.graphql.org/draft/#sec--deprecated
		// DIRECTIVE_DEFINITION is a real location: the draft's `DirectiveDefinition` production carries a
		// `DirectivesConst` slot and `GDirectiveDefinition` carries the directives, which is what lets
		// `__Directive.isDeprecated` answer. The parser accepts that slot, so `directive @a @deprecated on FIELD`
		// can be written in SDL as well as built from AST nodes.
		locations = setOf(
			GDirectiveLocation.FIELD_DEFINITION,
			GDirectiveLocation.ARGUMENT_DEFINITION,
			GDirectiveLocation.INPUT_FIELD_DEFINITION,
			GDirectiveLocation.ENUM_VALUE,
			GDirectiveLocation.DIRECTIVE_DEFINITION,
		),
	)

	/** The built-in `@include(if: Boolean!)` directive for conditionally including a field or fragment. */
	// https://spec.graphql.org/draft/#sec--include
	public val defaultIncludeDirective: GDirectiveDefinition = GDirectiveDefinition(
		name = "include",
		argumentDefinitions = listOf(
			GDirectiveArgumentDefinition(
				name = "if",
				type = GBooleanTypeRef.nonNullableRef,
				description = "Included when true.",
			),
		),
		description = "Directs the executor to include this field or fragment only when the `if` argument is true.",
		locations = setOf(
			GDirectiveLocation.FIELD,
			GDirectiveLocation.FRAGMENT_SPREAD,
			GDirectiveLocation.INLINE_FRAGMENT,
		),
	)

	/**
	 * The built-in `@oneOf` directive that marks an input object as a OneOf Input Object.
	 *
	 * Exactly one field of such an input object must be specified, and its value must not be `null`.
	 *
	 * @see <a href="https://spec.graphql.org/draft/#sec-OneOf-Input-Objects">GraphQL specification: OneOf Input Objects</a>
	 */
	// https://spec.graphql.org/draft/#sec--oneOf
	public val defaultOneOfDirective: GDirectiveDefinition = GDirectiveDefinition(
		name = "oneOf",
		description = "Indicates exactly one field must be supplied and this field must not be `null`.",
		locations = setOf(
			GDirectiveLocation.INPUT_OBJECT,
		),
	)

	/** The built-in `@skip(if: Boolean!)` directive for conditionally skipping a field or fragment. */
	// https://spec.graphql.org/draft/#sec--skip
	public val defaultSkipDirective: GDirectiveDefinition = GDirectiveDefinition(
		name = "skip",
		argumentDefinitions = listOf(
			GDirectiveArgumentDefinition(
				name = "if",
				type = GBooleanTypeRef.nonNullableRef,
				description = "Skipped when true.",
			),
		),
		description = "Directs the executor to skip this field or fragment when the `if` argument is true.",
		locations = setOf(
			GDirectiveLocation.FIELD,
			GDirectiveLocation.FRAGMENT_SPREAD,
			GDirectiveLocation.INLINE_FRAGMENT,
		),
	)

	/** The built-in `@specifiedBy(url: String!)` directive for linking a custom scalar to its specification. */
	// https://spec.graphql.org/draft/#sec--specifiedBy
	public val defaultSpecifiedByDirective: GDirectiveDefinition = GDirectiveDefinition(
		name = "specifiedBy",
		argumentDefinitions = listOf(
			GDirectiveArgumentDefinition(
				name = "url",
				type = GStringTypeRef.nonNullableRef,
				description = "The URL that specifies the behavior of this scalar.",
			),
		),
		description = "Exposes a URL that specifies the behavior of this scalar.",
		locations = setOf(
			GDirectiveLocation.SCALAR,
		),
	)

	/**
	 * Returns `true` if [name] is a valid GraphQL enum value name.
	 *
	 * Enum value names must be valid identifiers, must not start with `__`,
	 * and must not be `true`, `false`, or `null`.
	 */
	// https://spec.graphql.org/draft/#sec-Enum-Value
	// https://spec.graphql.org/draft/#sec-Names.Reserved-Names
	public fun isValidEnumValue(name: String): Boolean = !name.startsWith(introspectionNamePrefix) &&
		name != "true" &&
		name != "false" &&
		name != "null" &&
		isValidName(name)

	/**
	 * Returns `true` if [name] is a valid GraphQL field name.
	 *
	 * Field names must be valid identifiers and must not start with `__`.
	 */
	// https://spec.graphql.org/draft/#sec-Objects
	// https://spec.graphql.org/draft/#sec-Names.Reserved-Names
	public fun isValidFieldName(name: String): Boolean = !name.startsWith(introspectionNamePrefix) &&
		isValidName(name)

	/**
	 * Returns `true` if [name] is a valid GraphQL fragment name.
	 *
	 * Fragment names must be valid identifiers, must not start with `__`, and must not be `on`.
	 *
	 * The `__` prohibition goes beyond the specification, which reserves that prefix only for names *within a
	 * type system* — `FragmentName` is `Name but not "on"`, and graphql-js accepts `fragment __private on Query`
	 * without complaint. Only the dsl builders consult this function, so a parsed or validated document is
	 * unaffected: the restriction stops a fragment name that could never be introspected from being *written*
	 * through the builders, and nothing else.
	 */
	// https://spec.graphql.org/draft/#sec-Language.Fragments
	public fun isValidFragmentName(name: String): Boolean = !name.startsWith(introspectionNamePrefix) &&
		name != "on" &&
		isValidName(name)

	/**
	 * Returns `true` if [name] is a valid GraphQL input value (argument/field) name.
	 *
	 * Input value names must be valid identifiers and must not start with `__`.
	 */
	// https://spec.graphql.org/draft/#InputValueDefinition
	// https://spec.graphql.org/draft/#sec-Names.Reserved-Names
	public fun isValidInputValueName(name: String): Boolean = !name.startsWith(introspectionNamePrefix) &&
		isValidName(name)

	/**
	 * Returns `true` if [name] is reserved and therefore cannot name a type definition.
	 *
	 * Reserved are the five built-in scalar names and every name beginning with `__`, which covers the
	 * introspection types. A definition carrying such a name makes the [GSchema] factory throw, so check this
	 * first when building a schema from names you do not control, rather than catching the exception.
	 *
	 * This says nothing about whether [name] is well-formed — see [isValidTypeName] — nor about whether some
	 * other definition already uses it, which is a property of the whole schema rather than of one name.
	 *
	 * Note graphql-js has no counterpart: it accepts `ID` and `__Foo` as type names, reporting the latter from
	 * `validateSchema()` instead, so there is nothing there to check against.
	 */
	// https://spec.graphql.org/draft/#sec-Schema
	public fun isReservedTypeName(name: String): Boolean = isValidIntrospectionName(name) ||
		name in builtinScalarTypeNames

	/**
	 * Returns `true` if [name] is a valid introspection identifier.
	 *
	 * Introspection names must be valid identifiers and must start with `__`.
	 */
	// https://spec.graphql.org/draft/#Name
	// https://spec.graphql.org/draft/#sec-Names.Reserved-Names
	public fun isValidIntrospectionName(name: String): Boolean = name.startsWith(introspectionNamePrefix) &&
		isValidName(name)

	/**
	 * Returns `true` if [name] matches the GraphQL `Name` production: `[_A-Za-z][_0-9A-Za-z]*`.
	 *
	 * This is the base check used by all the more specific `isValid*` functions.
	 */
	// https://spec.graphql.org/draft/#Name
	// https://spec.graphql.org/draft/#sec-Names
	public fun isValidName(name: String): Boolean = nameRegex matches name

	/**
	 * Returns `true` if [name] is a valid user-defined GraphQL type name.
	 *
	 * Type names must be valid identifiers and must not start with `__` (reserved for introspection).
	 */
	// https://spec.graphql.org/draft/#Name
	// https://spec.graphql.org/draft/#sec-Names.Reserved-Names
	public fun isValidTypeName(name: String): Boolean = !name.startsWith(introspectionNamePrefix) &&
		isValidName(name)
}

/**
 * The names the specification reserves for the built-in scalar types.
 *
 * Single source for [GLanguage.isReservedTypeName] and for the [GSchema] factory's own check, so the
 * predicate a caller consults and the rule the factory enforces cannot drift apart.
 */
// This set is the specification's own enumeration of the built-in scalars.
// https://spec.graphql.org/draft/#sec-Scalars.Built-in-Scalars
internal val builtinScalarTypeNames: Set<String> = setOf("Boolean", "Float", "ID", "Int", "String")

/**
 * The error message reported when a value for the OneOf Input Object type [typeName] does not specify
 * exactly one non-null field.
 *
 * Shared by validation and by both input coercion paths so that all of them report the same message.
 *
 * @see <a href="https://spec.graphql.org/draft/#sec-OneOf-Input-Objects.Input-Coercion">GraphQL specification: OneOf Input Objects</a>
 */
@InternalGraphqlApi
public fun oneOfViolationMessage(typeName: String): String =
	"Within OneOf Input Object type \"$typeName\", exactly one field must be specified, and the value for that field must be non-null."
