package io.fluidsonic.graphql

/**
 * Reports every problem with what [type] names in its `implements` clause, and then, for each interface it
 * legitimately declares, the ancestors it must also declare and the fields it must provide.
 *
 * A declaration that is not an interface, that names [type] itself, or that repeats one already seen is reported
 * and then examined no further — so the fields such a declaration would have obliged are never demanded on top
 * of the problem with the declaration itself. Later declarations are still examined.
 *
 * A reference that does not resolve is skipped: that is a different problem — and one the [GSchema] factory
 * already refuses — so reporting it here would double up on it.
 */
// https://spec.graphql.org/draft/#sec-Interfaces.Type-Validation
// https://spec.graphql.org/draft/#sec-Interfaces.Interfaces-Implementing-Interfaces
// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
internal fun <TypeT> validateInterfaces(
	schema: GSchema,
	type: TypeT,
	errors: MutableList<GError>,
) where TypeT : GNamedType, TypeT : GNode.WithFieldDefinitions, TypeT : GNode.WithInterfaces {
	val declaredInterfaceNames = type.interfaces.mapTo(hashSetOf()) { it.name }
	val acceptedInterfaceNames = hashSetOf<String>()

	for (interfaceRef in type.interfaces) {
		// A reference that does not resolve yields no message and no further examination.
		val declaredType = schema.resolveType(interfaceRef)

		val message = when {
			declaredType === null -> null

			declaredType !is GInterfaceType ->
				"Type ${type.name} must only implement Interface types, it cannot implement ${declaredType.name}."

			// Only an *interface* can implement itself: an object naming itself has named a non-interface, which
			// the branch above reports instead.
			declaredType.name == type.name ->
				"Type ${type.name} cannot implement itself because it would create a circular reference."

			!acceptedInterfaceNames.add(declaredType.name) ->
				"Type ${type.name} can only implement ${declaredType.name} once."

			else -> null
		}

		when {
			message !== null -> errors += GError(message = message, nodes = listOf(interfaceRef))

			declaredType is GInterfaceType -> validateDeclaredInterface(
				schema = schema,
				type = type,
				interfaceRef = interfaceRef,
				interfaceType = declaredType,
				declaredInterfaceNames = declaredInterfaceNames,
				errors = errors,
			)
		}
	}
}

/**
 * Reports the interfaces [type] must also declare because [interfaceType] implements them, then every field of
 * [interfaceType] that [type] does not provide or provides incompatibly.
 *
 * An interface that [interfaceType] implements and that *is* [type] cannot be declared at all — doing so would
 * close a loop — so that case gets its own message rather than a demand [type] could not satisfy.
 *
 * [type] is an object type *or an interface type*: an interface implementing an interface owes the same transitive
 * declarations and the same field set, and this is where both obligations are checked for either kind.
 *
 * Because [type] is the merged type, an obligation a base definition leaves to one of its extensions counts as met,
 * and an interface a base and an extension both declare is seen twice and reported by [validateInterfaces].
 */
// https://spec.graphql.org/draft/#sec-Interfaces.Type-Validation
// https://spec.graphql.org/draft/#sec-Interfaces.Interfaces-Implementing-Interfaces
// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
// https://spec.graphql.org/draft/#IsValidImplementation()
private fun <TypeT> validateDeclaredInterface(
	schema: GSchema,
	type: TypeT,
	interfaceRef: GNamedTypeRef,
	interfaceType: GInterfaceType,
	declaredInterfaceNames: Set<String>,
	errors: MutableList<GError>,
) where TypeT : GNamedType, TypeT : GNode.WithFieldDefinitions, TypeT : GNode.WithInterfaces {
	for (ancestorRef in interfaceType.interfaces) {
		if (ancestorRef.name in declaredInterfaceNames) {
			continue
		}

		val message = when (ancestorRef.name) {
			type.name -> "Type ${type.name} cannot implement ${interfaceType.name} because it would create a circular reference."
			else -> "Type ${type.name} must implement ${ancestorRef.name} because it is implemented by ${interfaceType.name}."
		}

		errors += GError(message = message, nodes = listOf(interfaceRef, type.nameNode))
	}

	// Both sides are read through `lastOfEachName`/`lastNamed` rather than through `fieldDefinition`: a field either
	// type declares twice survives only in its later declaration, and the *first* is what the public accessor
	// answers — so an obligation would be demanded twice and a violation carried by the later one would be missed.
	for (interfaceField in interfaceType.fieldDefinitions.lastOfEachName()) {
		val field = type.fieldDefinitions.lastNamed(interfaceField.name)
		if (field === null) {
			errors += GError(
				message = "Interface field ${interfaceType.name}.${interfaceField.name} expected but ${type.name} does not provide it.",
				nodes = listOf(interfaceField.nameNode, type.nameNode),
			)

			continue
		}

		validateImplementingField(
			schema = schema,
			type = type,
			field = field,
			interfaceType = interfaceType,
			interfaceField = interfaceField,
			errors = errors,
		)
	}
}

/**
 * Reports [field] of [type] if its type is not a subtype of [interfaceField]'s, then reports every problem with
 * its arguments, and finally reports it if it is marked `@deprecated` while [interfaceField] is not.
 *
 * A field's type may be narrowed but never widened — an implementation may promise more than the interface
 * does. Its arguments are invariant instead, which [validateImplementingFieldArguments] enforces. Deprecation
 * only travels the other way: an interface may deprecate a field its implementations still offer, but an
 * implementation may not deprecate one the interface still presents as current.
 *
 * A type reference that does not resolve is skipped: that is a different problem, and reporting it here would
 * double up on it.
 */
// https://spec.graphql.org/draft/#sec-Objects.Type-Validation
// https://spec.graphql.org/draft/#IsValidImplementation()
// The `!actualType.isSubtypeOf(expectedType)` test below is the call site of both of these — `GType.isSubtypeOf` is
// `IsSubType()`, and applying it to a field type is exactly what `IsValidImplementationFieldType()` specifies.
// https://spec.graphql.org/draft/#IsValidImplementationFieldType()
// https://spec.graphql.org/draft/#IsSubType()
private fun validateImplementingField(
	schema: GSchema,
	type: GNamedType,
	field: GFieldDefinition,
	interfaceType: GInterfaceType,
	interfaceField: GFieldDefinition,
	errors: MutableList<GError>,
) {
	val expectedType = schema.resolveType(interfaceField.type)
	val actualType = schema.resolveType(field.type)

	if (expectedType !== null && actualType !== null && !actualType.isSubtypeOf(expectedType)) {
		errors += GError(
			message = "Interface field ${interfaceType.name}.${interfaceField.name} expects type ${expectedType.name} " +
				"but ${type.name}.${field.name} is type ${actualType.name}.",
			nodes = listOf(interfaceField.type, field.type),
		)
	}

	validateImplementingFieldArguments(
		schema = schema,
		type = type,
		field = field,
		interfaceType = interfaceType,
		interfaceField = interfaceField,
		errors = errors,
	)

	// Deliberately the *presence* of `@deprecated` rather than `deprecationReason`, which graphql-js gates on. For a
	// bare `@deprecated` the two agree: `deprecationReason` is `null` here, but upstream coerces the directive's
	// arguments against the built-in definition, whose `reason` defaults to "No longer supported", so it reports the
	// field too. They part only when the document *redefines* `@deprecated` with a nullable `reason` and writes
	// `@deprecated(reason: null)`: upstream coerces that against the built-in `reason: String!` regardless of the
	// document's own definition and throws while building the schema, where fluid honours the document and reports
	// this rule. Recorded in README.md's divergence register.
	if (field.deprecation !== null && interfaceField.deprecation === null) {
		errors += GError(
			message = "Interface field ${interfaceType.name}.${interfaceField.name} is not deprecated, so " +
				"implementation field ${type.name}.${field.name} must not be deprecated.",
			nodes = listOf(field.nameNode, interfaceField.nameNode),
		)
	}
}

/**
 * Reports every argument [interfaceField] declares that [field] omits or declares with a different type, then
 * reports the required arguments [field] adds on top.
 *
 * An argument type is invariant, unlike the field type: a client writes one query against the interface and it
 * must remain valid for every implementation, so narrowing an argument to non-null is a violation just as
 * widening it to nullable is.
 *
 * A type reference that does not resolve is skipped, as in [validateImplementingField].
 */
// https://spec.graphql.org/draft/#sec-Objects.Type-Validation
// https://spec.graphql.org/draft/#IsValidImplementation()
private fun validateImplementingFieldArguments(
	schema: GSchema,
	type: GNamedType,
	field: GFieldDefinition,
	interfaceType: GInterfaceType,
	interfaceField: GFieldDefinition,
	errors: MutableList<GError>,
) {
	for (interfaceArgument in interfaceField.argumentDefinitions.lastOfEachName()) {
		val argument = field.argumentDefinitions.lastNamed(interfaceArgument.name)

		if (argument === null) {
			errors += GError(
				message = "Interface field argument ${interfaceType.name}.${interfaceField.name}(${interfaceArgument.name}:) " +
					"expected but ${type.name}.${field.name} does not provide it.",
				nodes = listOf(interfaceArgument.nameNode, field.nameNode),
			)
		} else if (argument.type != interfaceArgument.type) {
			val expectedType = schema.resolveType(interfaceArgument.type)
			val actualType = schema.resolveType(argument.type)

			if (expectedType !== null && actualType !== null) {
				errors += GError(
					message = "Interface field argument ${interfaceType.name}.${interfaceField.name}(${interfaceArgument.name}:) " +
						"expects type ${expectedType.name} but ${type.name}.${field.name}(${argument.name}:) is type ${actualType.name}.",
					nodes = listOf(interfaceArgument.type, argument.type),
				)
			}
		}
	}

	validateAdditionalFieldArguments(
		schema = schema,
		type = type,
		field = field,
		interfaceType = interfaceType,
		interfaceField = interfaceField,
		errors = errors,
	)
}

/**
 * Reports every argument [field] declares that [interfaceField] does not, and that a query would have to
 * supply.
 *
 * An additional argument is allowed only while a query written against the interface may keep omitting it, so a
 * non-null argument without a default value is refused and a non-null one carrying a default is not.
 *
 * A type reference that does not resolve is skipped, as in [validateImplementingField].
 */
// https://spec.graphql.org/draft/#sec-Objects.Type-Validation
// https://spec.graphql.org/draft/#IsValidImplementation()
private fun validateAdditionalFieldArguments(
	schema: GSchema,
	type: GNamedType,
	field: GFieldDefinition,
	interfaceType: GInterfaceType,
	interfaceField: GFieldDefinition,
	errors: MutableList<GError>,
) {
	for (argument in field.argumentDefinitions.lastOfEachName()) {
		if (!argument.isRequired() || interfaceField.argumentDefinitions.lastNamed(argument.name) !== null) {
			continue
		}

		val argumentType = schema.resolveType(argument.type)

		if (argumentType !== null) {
			errors += GError(
				message = "Argument \"${type.name}.${field.name}(${argument.name}:)\" must not be required type \"${argumentType.name}\" " +
					"if not provided by the Interface field \"${interfaceType.name}.${interfaceField.name}\".",
				nodes = listOf(argument.nameNode, interfaceField.nameNode),
			)
		}
	}
}
