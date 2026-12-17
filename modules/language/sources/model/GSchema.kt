package io.fluidsonic.graphql

/**
 * A resolved GraphQL schema, containing all type definitions, directive definitions,
 * and root operation types derived from a [GDocument].
 *
 * Use [GSchema.parse] to create a schema from a GraphQL SDL string, or call the
 * [GSchema] factory function to build one from an already-parsed [GDocument].
 *
 * The standard directives (`@deprecated`, `@include`, `@oneOf`, `@skip`, `@specifiedBy`) are added
 * automatically, as are the built-in scalar types (`Boolean`, `Float`, `ID`, `Int`, `String`) that
 * something refers to — see [types].
 *
 * @see GSchema.parse
 */
// https://spec.graphql.org/draft/#sec-Schema
public class GSchema internal constructor(
	public val directiveDefinitions: List<GDirectiveDefinition>,
	public val document: GDocument,
	queryType: GNamedTypeRef? = null,
	mutationType: GNamedTypeRef? = null,
	subscriptionType: GNamedTypeRef? = null,
	types: List<GNamedType>,
) {

	/**
	 * Every named type of this schema, in the order the document defines them, followed by the built-in
	 * scalar types this schema refers to and the eight introspection types.
	 *
	 * A type the document *defines* is always listed, whether or not anything refers to it. A built-in
	 * scalar is listed only when a type or directive definition refers to it, so a schema that never
	 * mentions `Float` does not list `Float`. `Boolean` and `String` are therefore always listed: the
	 * built-in directives take arguments of those types, as do the introspection types.
	 *
	 * The introspection types (`__Schema`, `__Type`, …) are always listed. They are ordinary members of the
	 * type map, so `__type(name: "__Type")` and a fragment on `__Type` resolve through the same lookup as
	 * any user type — there is one type-identity domain, not one per schema plus one for introspection.
	 *
	 * Every name occurs at most once. A definition that shares a built-in scalar's or an introspection
	 * type's name is dropped in favour of the library's — the public [GSchema] factory rejects such a
	 * definition outright, so only a schema built through the internal factory can carry one.
	 */
	public val types: List<GNamedType> = run {
		@OptIn(InternalGraphqlApi::class)
		val introspectionTypes = GIntrospection.types()
		val referencedNames = referencedTypeNames(types = types + introspectionTypes, directiveDefinitions = directiveDefinitions)

		types.filterNot { it.name in builtinScalarTypeNames || it.name in introspectionTypeNames } +
			// A referenced built-in scalar must be included and an unreferenced one must not.
			// https://spec.graphql.org/draft/#sec-Scalars.Built-in-Scalars
			GType.defaultTypes().filter { it.name in referencedNames } +
			introspectionTypes
	}

	/**
	 * The description written on this schema's `schema { … }` definition, or `null` if it has none.
	 *
	 * Read from the document rather than stored, because a schema definition is optional: a document that
	 * relies on the conventional root type names has no node to carry a description.
	 *
	 * The *first* schema definition is read, which is the only one a document the [GSchema] factory accepts can carry
	 * — a second one is refused — and is the very definition the factory reads the root operation types from.
	 */
	public val description: String? = mergeSchemaExtensions(
		schemaDefinition = document.definitions.filterIsInstance<GSchemaDefinition>().firstOrNull(),
		schemaExtensions = document.definitions.filterIsInstance<GSchemaExtension>(),
	)?.description

	private val typesByName: Map<String, GNamedType> = this.types.associateByTo(hashMapOf()) { it.name }

	/**
	 * The root type for `query` operations, or `null` if none is declared or the declared one is not an object type
	 * defined by this schema. Both cases are invalid — a schema must have a query root — and a [GSchema] can hold
	 * them because it is built before it is validated.
	 */
	public val queryType: GObjectType? = queryType?.let { typesByName[it.name] as? GObjectType }

	/**
	 * The root type for `mutation` operations, or `null` if none is declared — which is legal — or the declared one is
	 * not an object type defined by this schema, which is not.
	 */
	public val mutationType: GObjectType? = mutationType?.let { typesByName[it.name] as? GObjectType }

	/**
	 * The root type for `subscription` operations, or `null` if none is declared — which is legal — or the declared
	 * one is not an object type defined by this schema, which is not.
	 */
	public val subscriptionType: GObjectType? = subscriptionType?.let { typesByName[it.name] as? GObjectType }

	/**
	 * The type reference declared for each root operation type, whatever it resolves to.
	 *
	 * Kept alongside the resolved [queryType], [mutationType] and [subscriptionType] so that schema
	 * validation can tell "no root type declared" from "the declared root type is not an object type" — the
	 * resolved properties are `null` for both.
	 */
	internal val rootTypeRefs: Map<GOperationType, GNamedTypeRef> = buildMap {
		mutationType?.let { put(GOperationType.mutation, it) }
		queryType?.let { put(GOperationType.query, it) }
		subscriptionType?.let { put(GOperationType.subscription, it) }
	}

	/** The memoized backing of [validate]; computed once because a [GSchema] never changes. */
	internal val validationErrors: List<GError> by lazy { validateSchema(this) }

	private val possibleTypesByType: Map<String, List<GObjectType>> =
		types
			.filterIsInstance<GObjectType>()
			.filter { it.interfaces.isNotEmpty() }
			.flatMap { type -> type.interfaces.map { it.name to type } }
			.groupBy(keySelector = { it.first }, valueTransform = { it.second }) +
			types
				.filterIsInstance<GUnionType>()
				.associate { union -> union.name to union.possibleTypes.mapNotNull { typesByName[it.name] as? GObjectType } }

	/** Returns the directive definition with the given [name], or `null` if not found. */
	public fun directiveDefinition(name: String): GDirectiveDefinition? = directiveDefinitions.firstOrNull { it.name == name }

	/**
	 * Returns the concrete object types that are possible for [type].
	 *
	 * For a [GObjectType], returns a list containing only that type itself.
	 * For a [GInterfaceType] or [GUnionType], returns the object types that implement or belong to it.
	 *
	 * https://spec.graphql.org/draft/#GetPossibleTypes()
	 */
	public fun getPossibleTypes(type: GCompositeType): List<GObjectType> = if (type is GObjectType) {
		listOf(type)
	} else {
		possibleTypesByType[type.name].orEmpty()
	}

	/**
	 * Resolves a type reference to a [GType], following list and non-null wrappers.
	 *
	 * Returns `null` if the underlying named type is not defined in this schema.
	 */
	public fun resolveType(ref: GTypeRef): GType? = when (ref) {
		is GListTypeRef -> resolveType(ref.elementType)?.let { GListType(elementType = it) }
		is GNamedTypeRef -> resolveType(ref)
		is GNonNullTypeRef -> resolveType(ref.nullableRef)?.let { GNonNullType(nullableType = it) }
	}

	/** Resolves a named type reference to a [GNamedType], or `null` if not found. */
	public fun resolveType(ref: GNamedTypeRef): GNamedType? = resolveType(ref.name)

	/** Resolves a type by name, or `null` if not found. */
	public fun resolveType(name: String): GNamedType? = typesByName[name]

	/** Returns the root object type for the given [operationType] (query, mutation, or subscription). */
	public fun rootTypeForOperationType(operationType: GOperationType): GObjectType? = when (operationType) {
		GOperationType.mutation -> mutationType
		GOperationType.query -> queryType
		GOperationType.subscription -> subscriptionType
	}

	/**
	 * Returns this schema as SDL, exactly as [printSchema] does but indented with tabs to match
	 * [GNode.toString].
	 */
	override fun toString(): String = printSchema(schema = this, indent = "\t")

	/**
	 * Validates that [value] is a legal GraphQL value for [type].
	 *
	 * Returns a list of [GError]s describing any violations; an empty list means the value is valid.
	 * [GVariableRef] values (`$var`) are not validated and are silently skipped.
	 *
	 * A scalar literal is checked by coercing it with the coercion the scalar defines itself. An executor
	 * that lets a coercion be attached to a type must use [validateValueForExecution] instead, or it accepts
	 * literals that execution then rejects.
	 */
	public fun validateValue(value: GValue, type: GType): List<GError> =
		collectValueErrors(value = value, typeRef = null, type = type, scalarLiteralCoercionOverride = noScalarLiteralCoercionOverride).orEmpty()

	/**
	 * Validates that [value] is a legal GraphQL value for the type identified by [typeRef].
	 *
	 * A scalar literal is checked by coercing it with the coercion the scalar defines itself. An executor
	 * that lets a coercion be attached to a type must use [validateValueForExecution] instead, or it accepts
	 * literals that execution then rejects.
	 */
	public fun validateValue(value: GValue, typeRef: GTypeRef): List<GError> =
		collectValueErrors(value = value, typeRef = typeRef, type = null, scalarLiteralCoercionOverride = noScalarLiteralCoercionOverride).orEmpty()

	/**
	 * Validates that [value] is a legal GraphQL value for [type], or for the type [typeRef] identifies when
	 * no [type] is given, checking every scalar literal with the coercion the executor will apply to it.
	 *
	 * Behaves like [validateValue] in every other respect. Give either [type] or [typeRef]; the value is
	 * accepted unchecked when neither resolves to a type.
	 *
	 * @param scalarLiteralCoercionOverride Returns the coercion that takes precedence over the one the given
	 *   scalar defines itself, or `null` to use the scalar's own. Must answer exactly what the caller's
	 *   execution path applies, or validation and execution disagree about which literals are legal.
	 */
	@InternalGraphqlApi
	public fun validateValueForExecution(
		value: GValue,
		type: GType?,
		typeRef: GTypeRef?,
		scalarLiteralCoercionOverride: (type: GScalarType) -> ((value: GValue) -> Any?)?,
	): List<GError> = collectValueErrors(value = value, typeRef = typeRef, type = type, scalarLiteralCoercionOverride = scalarLiteralCoercionOverride).orEmpty()

	public companion object {

		/**
		 * Parses a GraphQL SDL document from [source] and builds a [GSchema].
		 *
		 * Returns a [GResult.Success] with the schema, or a [GResult.Failure] with parse errors. Only
		 * *parse* errors travel in the result: a document that parses but cannot be turned into a schema
		 * throws, exactly as the [GSchema] factory does. A schema that merely violates a specification rule
		 * is returned successfully — call [validate] or [assertValid] on it.
		 *
		 * @throws GErrorException for every structural problem the [GSchema] factory refuses, listed there.
		 */
		public fun parse(source: GDocumentSource.Parsable): GResult<GSchema> = GDocument.parse(source).mapValue(::GSchema)

		/**
		 * Parses a GraphQL SDL string and builds a [GSchema].
		 *
		 * Behaves exactly like the [parse] overload taking a [GDocumentSource.Parsable], including its
		 * throwing behaviour.
		 *
		 * @throws GErrorException for every structural problem the [GSchema] factory refuses, listed there.
		 */
		public fun parse(content: String, name: String = "<document>"): GResult<GSchema> = parse(GDocumentSource.of(content = content, name = name))
	}
}

/** Leaves every scalar literal to the coercion the scalar defines itself. */
private val noScalarLiteralCoercionOverride: (type: GScalarType) -> ((value: GValue) -> Any?)? = { null }

/** The names the specification reserves for the introspection types. */
@OptIn(InternalGraphqlApi::class)
private val introspectionTypeNames = GIntrospection.typeNames.toSet()

/**
 * Collects the names of all types [types] and [directiveDefinitions] refer to.
 *
 * A name is referred to when it is the underlying named type of a type reference written anywhere in those
 * definitions — a field's type, an argument's type, an input field's type, an implemented interface, a union
 * member. Defining a type of that name is not a reference to it.
 */
private fun referencedTypeNames(types: List<GNamedType>, directiveDefinitions: List<GDirectiveDefinition>): Set<String> {
	val names = hashSetOf<String>()

	// Deliberately recursive, unlike the AST traversals: it walks type and directive definitions only, whose nesting is
	// bounded by how deeply a type reference can wrap (`[[[Int]]]`) and therefore by the recursive-descent parser that
	// produced them. It is not a visitor, and graphql-js's `collectReferencedTypes` recurses over the type graph too.
	fun collect(node: GNode) {
		if (node is GTypeRef) {
			names += node.underlyingName
		}

		node.children().forEach(::collect)
	}

	types.forEach(::collect)
	directiveDefinitions.forEach(::collect)

	return names
}

/**
 * Builds a [GSchema] from an already-parsed [GDocument].
 *
 * Extracts type and directive definitions, resolves root operation types (from an explicit
 * `schema { ... }` definition or by convention: `Query`, `Mutation`, `Subscription`), and
 * adds the standard built-in directives if they are not already defined in the document.
 *
 * Type system extensions (`extend type Foo { … }`, `extend schema { … }`, …) are merged into the
 * definitions they extend; see [mergeTypeExtensions]. An operation type declared by a schema extension
 * overrides the one declared by the `schema { … }` definition, or the conventional root type name when
 * there is none.
 *
 * @throws GErrorException if the document defines two types of the same name; defines a type whose name is
 *   reserved — one of the built-in scalars (`Boolean`, `Float`, `ID`, `Int`, `String`) or any name that begins
 *   with `__`; defines two directives of the same name; carries more than one `schema { … }` definition; writes a
 *   type reference naming no definition; or extends a type nothing defines, or one of a different kind than the
 *   extension's. Every such problem of the document is carried by the one exception, in document order.
 */
// https://spec.graphql.org/draft/#sec-Schema
public fun GSchema(document: GDocument): GSchema = GSchema(document = document, allowsReservedTypeNames = false)
