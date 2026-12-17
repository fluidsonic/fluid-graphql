package io.fluidsonic.graphql

/**
 * The resolvers for the introspection types the language module merges into every schema.
 *
 * The language module owns the shape of `__Schema`, `__Type` and their siblings but cannot resolve them —
 * a resolver needs this module's [GFieldResolverContext]. The shells therefore stay pure data and the
 * resolvers live here instead, looked up by the type and field being resolved.
 *
 * The table is immutable and holds nothing but stateless functions, so it is shared safely by every schema
 * in the process; nothing about a particular schema is recorded in it.
 */
internal object IntrospectionResolvers {

	private val resolversByType: Map<String, Map<String, GFieldResolver<*>>> = mapOf(
		"__Schema" to schemaFieldResolvers(),
		"__Type" to typeFieldResolvers(),
		"__Field" to fieldFieldResolvers(),
		"__InputValue" to inputValueFieldResolvers(),
		"__EnumValue" to enumValueFieldResolvers(),
		"__Directive" to directiveFieldResolvers(),
	)

	/**
	 * Returns the resolver for the field named [fieldName] of the introspection type named [typeName], or
	 * `null` when the pair names no introspection field.
	 */
	fun resolverFor(typeName: String, fieldName: String): GFieldResolver<*>? = resolversByType[typeName]?.get(fieldName)
}

/** Narrows [resolve] to the parent type it expects, so that the table can hold resolvers of mixed parents. */
private fun <Parent : Any> introspectionResolver(resolve: suspend GFieldResolverContext.(parent: Parent) -> Any?): GFieldResolver<Parent> =
	GFieldResolver(resolve)

/**
 * Resolves [ref] against the schema being introspected.
 *
 * @throws IllegalStateException if the schema does not define the referenced type, which no schema built through
 *   the public API can do — the `GSchema` factory refuses a dangling type reference outright.
 */
// The failure branch is unreachable and kept deliberately: it turns a future construction path that skips the
// factory's dangling-reference check into a loud failure rather than a null escaping into an introspection result.
internal fun GFieldResolverContext.resolveIntrospectedType(ref: GTypeRef): GType = checkNotNull(execution.schema.resolveType(ref)) {
	"Introspection cannot resolve type '$ref'. The schema should be validated before execution."
}

/**
 * Answers the deprecation reason a client introspecting the schema must see for [node], or `null` if [node] is not
 * deprecated.
 *
 * §3.13.3 declares the directive as `@deprecated(reason: String! = "No longer supported")`, so a bare `@deprecated`
 * carries that reason rather than none — which the raw AST accessor `GNode.WithDirectives.deprecationReason` cannot
 * know, because the default lives on the `@deprecated` *definition* and only the schema holds that.
 *
 * The default is read from the schema's own definition, so a document that redefines `@deprecated` with a different
 * default is honoured. graphql@17.0.2 instead coerces every `@deprecated` against the *built-in* definition and so
 * answers `"No longer supported"` even for a document declaring `reason: String = "gone away"` — the same registered
 * divergence README.md records for the required-argument deprecation rule.
 *
 * An explicit `@deprecated(reason: null)` stays `null`: the argument is *present*, so no default applies.
 */
// https://spec.graphql.org/draft/#sec--deprecated
// https://spec.graphql.org/draft/#sec-Schema-Introspection.Deprecation
private fun GFieldResolverContext.introspectedDeprecationReason(node: GNode.WithOptionalDeprecation): String? =
	when (val reasonArgument = node.deprecation?.argument("reason")) {
		// Either not deprecated at all, or deprecated without writing `reason` — the definition's default then
		// applies. `deprecation === null` falls in here too and answers `null`, because a schema whose `@deprecated`
		// definition is missing cannot be built and a non-deprecated node reaches `defaultValue` for nothing.
		null -> node.deprecation?.let {
			execution.schema.directiveDefinition(GLanguage.defaultDeprecatedDirective.name)
				?.argumentDefinitions
				?.firstOrNull { argument -> argument.name == "reason" }
				?.defaultValue as? GStringValue
		}?.value

		else -> (reasonArgument.value as? GStringValue)?.value
	}

// https://spec.graphql.org/draft/#sec-The-__Schema-Type
private fun schemaFieldResolvers(): Map<String, GFieldResolver<*>> = mapOf(
	// §3.2's "made available via introspection" is what this resolver and its five siblings — on `__Type`,
	// `__Field`, `__InputValue`, `__EnumValue` and `__Directive` — implement: every describable position's
	// description is readable through `description`.
	// https://spec.graphql.org/draft/#sec-Type-System-Descriptions
	"description" to introspectionResolver<GSchema> { it.description },
	"types" to introspectionResolver<GSchema> { it.types },
	"queryType" to introspectionResolver<GSchema> { it.queryType },
	"mutationType" to introspectionResolver<GSchema> { it.mutationType },
	"subscriptionType" to introspectionResolver<GSchema> { it.subscriptionType },
	"directives" to introspectionResolver<GSchema> { schema ->
		schema.directiveDefinitions.filterDeprecated(includeDeprecated = includeDeprecated()) { it.deprecation }
	},
)

// This one map decides the field set for all eight kinds, so it implements every per-kind subsection's
// "must return null" clauses as well as §4.2.2's own table.
// https://spec.graphql.org/draft/#sec-The-__Type-Type
// https://spec.graphql.org/draft/#sec-The-__Type-Type.Scalar
// https://spec.graphql.org/draft/#sec-The-__Type-Type.Object
// https://spec.graphql.org/draft/#sec-The-__Type-Type.Union
// https://spec.graphql.org/draft/#sec-The-__Type-Type.Interface
// https://spec.graphql.org/draft/#sec-The-__Type-Type.Enum
// https://spec.graphql.org/draft/#sec-The-__Type-Type.List
// https://spec.graphql.org/draft/#sec-The-__Type-Type.Non-Null
private fun typeFieldResolvers(): Map<String, GFieldResolver<*>> = mapOf(
	"kind" to introspectionResolver<GType> { it.kind.name },
	"name" to introspectionResolver<GType> { (it as? GNamedType)?.name },
	"description" to introspectionResolver<GType> { (it as? GNamedType)?.description },
	// Reading only the type's own `@specifiedBy` is also what enforces "the built-in scalar types must not provide a
	// scalar specification URL": none of them carries the directive, so none of them reports a URL. That sentence is
	// §3.13.4's own last clause.
	// https://spec.graphql.org/draft/#sec-Scalars.Custom-Scalars
	// https://spec.graphql.org/draft/#sec--specifiedBy
	"specifiedByURL" to introspectionResolver<GType> { type ->
		(type as? GScalarType)
			?.directive(GLanguage.defaultSpecifiedByDirective.name)
			?.argument("url")
			?.value
			?.let { it as? GStringValue }
			?.value
	},
	// `null` for anything that is not an input object, mirroring graphql-js.
	// https://spec.graphql.org/draft/#sec-The-__Type-Type.Input-Object
	// https://spec.graphql.org/draft/#sec-OneOf-Input-Objects
	"isOneOf" to introspectionResolver<GType> { type ->
		(type as? GInputObjectType)?.let { it.directive(GLanguage.defaultOneOfDirective.name) !== null }
	},
	"fields" to introspectionResolver<GType> { type ->
		when (type) {
			is GNode.WithFieldDefinitions -> type.fieldDefinitions.filterDeprecated(includeDeprecated = includeDeprecated()) { it.deprecation }
			else -> null
		}
	},
	"interfaces" to introspectionResolver<GType> { type ->
		(type as? GNode.WithInterfaces)?.interfaces?.map { resolveIntrospectedType(it) }
	},
	"possibleTypes" to introspectionResolver<GType> { type ->
		(type as? GAbstractType)?.let { execution.schema.getPossibleTypes(it) }
	},
	"enumValues" to introspectionResolver<GType> { type ->
		when (type) {
			is GEnumType -> type.values.filterDeprecated(includeDeprecated = includeDeprecated()) { it.deprecation }
			else -> null
		}
	},
	"inputFields" to introspectionResolver<GType> { type ->
		(type as? GNode.WithArgumentDefinitions)
			?.argumentDefinitions
			?.filterDeprecated(includeDeprecated = includeDeprecated()) { it.deprecation }
	},
	"ofType" to introspectionResolver<GType> { (it as? GWrappingType)?.wrappedType },
)

// https://spec.graphql.org/draft/#sec-The-__Field-Type
private fun fieldFieldResolvers(): Map<String, GFieldResolver<*>> = mapOf(
	"name" to introspectionResolver<GFieldDefinition> { it.name },
	"description" to introspectionResolver<GFieldDefinition> { it.description },
	"args" to introspectionResolver<GFieldDefinition> { definition ->
		definition.argumentDefinitions.filterDeprecated(includeDeprecated = includeDeprecated()) { it.deprecation }
	},
	"type" to introspectionResolver<GFieldDefinition> { resolveIntrospectedType(it.type) },
	"isDeprecated" to introspectionResolver<GFieldDefinition> { it.deprecation !== null },
	"deprecationReason" to introspectionResolver<GFieldDefinition> { introspectedDeprecationReason(it) },
)

// https://spec.graphql.org/draft/#sec-The-__InputValue-Type
private fun inputValueFieldResolvers(): Map<String, GFieldResolver<*>> = mapOf(
	"name" to introspectionResolver<GArgumentDefinition> { it.name },
	"description" to introspectionResolver<GArgumentDefinition> { it.description },
	"type" to introspectionResolver<GArgumentDefinition> { resolveIntrospectedType(it.type) },
	// The single-line literal form, not `toString()`: the document printer breaks an object value across lines,
	// which is not what `defaultValue` is "a String encoding (using the GraphQL language) of".
	"defaultValue" to introspectionResolver<GArgumentDefinition> { it.defaultValue?.printAsSingleLineLiteral() },
	"isDeprecated" to introspectionResolver<GArgumentDefinition> { it.deprecation !== null },
	"deprecationReason" to introspectionResolver<GArgumentDefinition> { introspectedDeprecationReason(it) },
)

// https://spec.graphql.org/draft/#sec-The-__EnumValue-Type
private fun enumValueFieldResolvers(): Map<String, GFieldResolver<*>> = mapOf(
	"name" to introspectionResolver<GEnumValueDefinition> { it.name },
	"description" to introspectionResolver<GEnumValueDefinition> { it.description },
	"isDeprecated" to introspectionResolver<GEnumValueDefinition> { it.deprecation !== null },
	"deprecationReason" to introspectionResolver<GEnumValueDefinition> { introspectedDeprecationReason(it) },
)

// https://spec.graphql.org/draft/#sec-The-__Directive-Type
private fun directiveFieldResolvers(): Map<String, GFieldResolver<*>> = mapOf(
	"name" to introspectionResolver<GDirectiveDefinition> { it.name },
	"description" to introspectionResolver<GDirectiveDefinition> { it.description },
	"isRepeatable" to introspectionResolver<GDirectiveDefinition> { it.isRepeatable },
	// Source order, deliberately: `GDirectiveDefinition.locations` is insertion-ordered, and Stable Ordering asks for
	// the order the type system definition document wrote — which is also graphql@17.0.2's answer.
	// https://spec.graphql.org/draft/#sec-Schema-Introspection.Stable-Ordering
	"locations" to introspectionResolver<GDirectiveDefinition> { definition -> definition.locations.map { it.name } },
	"args" to introspectionResolver<GDirectiveDefinition> { definition ->
		definition.argumentDefinitions.filterDeprecated(includeDeprecated = includeDeprecated()) { it.deprecation }
	},
	"isDeprecated" to introspectionResolver<GDirectiveDefinition> { it.deprecation !== null },
	"deprecationReason" to introspectionResolver<GDirectiveDefinition> { introspectedDeprecationReason(it) },
)

/**
 * The value of the `includeDeprecated` argument, which every field that answers a list of possibly deprecated members
 * declares: `__Schema.directives`, `__Type.fields`, `__Type.enumValues`, `__Type.inputFields`, `__Field.args` and
 * `__Directive.args`.
 *
 * The cast cannot fail: the argument is `Boolean!` with a default of `false`, so coercion has either rejected the
 * request or produced a `Boolean`.
 */
private fun GFieldResolverContext.includeDeprecated(): Boolean = arguments["includeDeprecated"] as Boolean

/** Returns [this] unchanged when [includeDeprecated] is `true`, else without the elements [deprecation] marks. */
// https://spec.graphql.org/draft/#sec-Schema-Introspection.Deprecation
private fun <Element> List<Element>.filterDeprecated(includeDeprecated: Boolean, deprecation: (Element) -> GDirective?): List<Element> =
	when (includeDeprecated) {
		true -> this
		false -> filter { deprecation(it) === null }
	}
