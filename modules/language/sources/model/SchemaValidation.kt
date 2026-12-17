package io.fluidsonic.graphql

/**
 * Throws unless this schema satisfies every specification rule [validate] checks.
 *
 * @throws GErrorException carrying exactly the errors [validate] reports, in the same order.
 *   `assertValidSchema()` in graphql-js flattens them into one plain error instead, but only because its
 *   `Error` cannot carry a list; [GErrorException] can, and flattening would discard the nodes that give
 *   each error its source excerpt and caret — which is what makes the thrown message worth reading.
 */
public fun GSchema.assertValid() {
	val errors = validate()
	if (errors.isEmpty()) {
		return
	}

	throw GErrorException(errors)
}

/**
 * Returns every violation of the GraphQL specification this schema commits, or an empty list if it commits
 * none.
 *
 * Structural problems are never reported here — a duplicate type name, a reserved type name, a type reference
 * naming no definition and an `extend` with nothing to extend each make the [GSchema] factory throw, so no such
 * schema exists to be validated. What remains are the type-system rules a schema can violate while still being a
 * well-formed set of resolvable definitions:
 *
 * - a query root operation type is missing, a root operation type does not name an object type, or one object
 *   type serves as more than one root operation type,
 * - the schema, or a type, applies the same non-repeatable directive more than once, counting what the schema's or
 *   the type's extensions apply: `type Foo @m` plus `extend type Foo @m` applies `@m` twice,
 * - a directive definition declares no location, declares an argument name twice, or its name, or the name, type
 *   or deprecation of one of its arguments, breaks one of the rules below,
 * - a type defines no member at all — no field, no input field, no union member type, no enum value,
 * - a type declares a field, input field, enum value or field argument twice, counting what its extensions
 *   declare: `extend type Foo { seven: Int }` over a base `seven: String` declares `seven` twice,
 * - a field, argument, input field or enum value has a name beginning with `__`, which introspection reserves,
 * - a field is typed with an input type, or an argument or input field is typed with an output type,
 * - a required argument or a required input field is marked `@deprecated`,
 * - a union includes a type that is not an object type, or includes the same type twice,
 * - a type declares the same interface twice, declares something that is not an interface, or an interface
 *   declares itself, directly or through the interfaces it implements,
 * - a type does not provide a field of an interface it declares, or fails to declare an interface that one of
 *   its declared interfaces implements,
 * - a field implementing an interface field is typed incompatibly with it, omits an argument it declares,
 *   declares one of its arguments with a different type, adds a required argument it does not declare, or is
 *   marked `@deprecated` where the interface field is not,
 * - a field of a `@oneOf` input object is non-null or carries a default value,
 * - an input object no finite value can satisfy because its required fields form a cycle, or whose field default
 *   values form one,
 * - an argument, input field or directive argument carries a default value its own type does not accept.
 *
 * Every rule `validateSchema()` checks in graphql-js is checked — here, or by the [GSchema] factory for the
 * structural problems above.
 *
 * A [GSchema] is immutable, so the answer is computed on the first call and that exact list — the same
 * instance — is returned by every later call. There is no cache to invalidate: what is true once stays true.
 */
public fun GSchema.validate(): List<GError> = validationErrors

/**
 * Reports every specification violation of [schema] that fluid checks: first every member and argument the
 * *document* declares twice, in document order, and then the rules read off the built schema in the order it defines
 * the offending types — root operation types, directive definitions, each type, and finally the input objects whose
 * required fields form a cycle.
 *
 * The two groups do not interleave, and that is upstream's order rather than an accident: the uniqueness rules are
 * `validateSDL` rules, which graphql-js runs to completion inside `buildSchema` before `validateSchema` sees the
 * schema at all. fluid returns both from one list, so the split has to be reproduced here.
 *
 * Only *spec-rule* violations are reported. A structural problem — a duplicate or reserved type name, two schema
 * definitions, a reference to a type no definition declares, or an `extend` with nothing to extend — never reaches
 * this function because the [GSchema] factory refuses to build such a schema.
 */
// https://spec.graphql.org/draft/#sec-Type-System
internal fun validateSchema(schema: GSchema): List<GError> {
	val errors = mutableListOf<GError>()

	validateMemberNameUniqueness(schema = schema, errors = errors)
	validateOneOfOnInputObjectExtensions(schema = schema, errors = errors)
	validateSchemaDirectives(schema = schema, errors = errors)
	validateRootOperationTypes(schema = schema, errors = errors)
	validateDirectiveDefinitions(schema = schema, errors = errors)

	val defaultValueCycleDetector = InputObjectDefaultValueCycleDetector(schema = schema, errors = errors)

	for (type in schema.types) {
		validateTypeHasMembers(type = type, errors = errors)

		// Outside the `when` so that it applies to every type kind — including scalars, whose arm does nothing else.
		// `schema.types` holds the *merged* types, which is what makes one call here cover a definition's own repeat,
		// the definition-plus-extension case and the extension-plus-extension case.
		validateDirectiveApplicationUniqueness(
			schema = schema,
			directives = type.directives,
			subjectLabel = "type ${type.name}",
			subjectNode = type.nameNode,
			errors = errors,
		)

		when (type) {
			is GEnumType -> validateEnumValues(schema = schema, type = type, errors = errors)
			is GUnionType -> validateUnionMembers(schema = schema, type = type, errors = errors)

			is GInputObjectType -> {
				validateInputFields(schema = schema, type = type, errors = errors)
				defaultValueCycleDetector.validate(type)
			}

			is GInterfaceType -> {
				validateFields(schema = schema, type = type, errors = errors)
				validateInterfaces(schema = schema, type = type, errors = errors)
			}

			is GObjectType -> {
				validateFields(schema = schema, type = type, errors = errors)
				validateInterfaces(schema = schema, type = type, errors = errors)
			}

			is GScalarType -> Unit
		}
	}

	validateInputObjectFiniteValues(schema = schema, errors = errors)

	return errors
}

/**
 * Reports the problem with each root operation type [schema] declares, then reports an object type that serves
 * as more than one of them.
 *
 * A mutation and a subscription root type are optional, so a missing one is not a problem; a declared name that
 * does not resolve to an object type always is. Only the ones that *do* resolve to an object type can collide,
 * so a schema naming the same enum for two operations reports two "must be Object type" errors and no
 * collision.
 */
// This is also what enforces §6.2's single requirement — "the schema must provide a query root operation
// type", and a mutation or subscription root operation type respectively for those operations — since §6.2
// restates §3.3.1's rule rather than adding one of its own.
// https://spec.graphql.org/draft/#sec-Root-Operation-Types
// https://spec.graphql.org/draft/#sec-Executing-Operations
private fun validateRootOperationTypes(schema: GSchema, errors: MutableList<GError>) {
	val operationTypesByRootTypeName = linkedMapOf<String, MutableList<GOperationType>>()

	for (operationType in GOperationType.entries) {
		val ref = schema.rootTypeRefs[operationType]
		val type = ref?.let { schema.resolveType(it) }

		if (type is GObjectType) {
			operationTypesByRootTypeName.getOrPut(type.name) { mutableListOf() } += operationType

			continue
		}

		rootOperationTypeError(operationType = operationType, ref = ref, type = type)?.let { errors += it }
	}

	for ((rootTypeName, operationTypes) in operationTypesByRootTypeName) {
		if (operationTypes.size > 1) {
			errors += GError(
				message = "All root types must be different, \"$rootTypeName\" type is used as " +
					"${operationTypes.joinToAndList { it.name }} root types.",
				nodes = operationTypes.mapNotNull { schema.rootTypeRefs[it] },
			)
		}
	}
}

/**
 * Returns the problem with the root operation type declared for [operationType], or `null` if there is none.
 *
 * Called only for a declaration that does not resolve to an object type, so [type] is never a [GObjectType].
 */
// https://spec.graphql.org/draft/#sec-Root-Operation-Types
private fun rootOperationTypeError(operationType: GOperationType, ref: GNamedTypeRef?, type: GType?): GError? {
	val label = operationType.name.replaceFirstChar { it.uppercaseChar() }

	return when {
		type !== null -> GError(
			message = when (operationType) {
				GOperationType.query -> "Query root type must be Object type, it cannot be ${type.name}."
				else -> "$label root type must be Object type if provided, it cannot be ${type.name}."
			},
			nodes = listOfNotNull(ref),
		)

		operationType == GOperationType.query -> GError(message = "Query root type must be provided.")

		else -> null
	}
}

/**
 * Joins this list the way graphql-js's `andList` does: `"a"`, `"a and b"`, `"a, b, and c"`.
 *
 * The serial comma appears only from three items on, which is what makes this worth spelling out rather than
 * inlining a `joinToString`.
 */
private fun <T> List<T>.joinToAndList(transform: (T) -> String): String = when (size) {
	1 -> transform(this[0])
	2 -> "${transform(this[0])} and ${transform(this[1])}"
	else -> dropLast(1).joinToString(", ", transform = transform) + ", and " + transform(last())
}
