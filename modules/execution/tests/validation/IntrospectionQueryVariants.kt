package testing

/**
 * The six boolean options of graphql-js 17.0.2's `getIntrospectionQuery`.
 *
 * No option has a default here even though upstream defaults `descriptions` to `true` and the rest to `false`: the only
 * caller enumerates every combination, and a default would let a new option silently go untested.
 */
internal data class IntrospectionQueryOptions(
	val descriptions: Boolean,
	val directiveIsRepeatable: Boolean,
	val inputValueDeprecation: Boolean,
	val oneOf: Boolean,
	val schemaDescription: Boolean,
	val specifiedByUrl: Boolean,
) {

	override fun toString(): String = listOf(
		"descriptions=$descriptions",
		"directiveIsRepeatable=$directiveIsRepeatable",
		"inputValueDeprecation=$inputValueDeprecation",
		"oneOf=$oneOf",
		"schemaDescription=$schemaDescription",
		"specifiedByUrl=$specifiedByUrl",
	).joinToString(separator = " ")
}

/** All 64 combinations of [IntrospectionQueryOptions]. */
internal val allIntrospectionQueryOptions: List<IntrospectionQueryOptions> = buildList {
	val values = listOf(false, true)
	for (descriptions in values) {
		for (directiveIsRepeatable in values) {
			for (inputValueDeprecation in values) {
				for (oneOf in values) {
					for (schemaDescription in values) {
						for (specifiedByUrl in values) {
							add(
								IntrospectionQueryOptions(
									descriptions = descriptions,
									directiveIsRepeatable = directiveIsRepeatable,
									inputValueDeprecation = inputValueDeprecation,
									oneOf = oneOf,
									schemaDescription = schemaDescription,
									specifiedByUrl = specifiedByUrl,
								),
							)
						}
					}
				}
			}
		}
	}
}

/**
 * Returns the introspection document GraphiQL and codegen tooling sends for [options], byte for byte as graphql-js
 * 17.0.2's `getIntrospectionQuery` renders it — including the leading newline and the two trailing spaces.
 *
 * A port rather than a set of captured fixtures, because 64 captured documents would be 130 KiB of test source. The port
 * is verified against upstream by generating all 64 from both and diffing; regenerating means running that diff again,
 * never editing these templates by hand.
 */
internal fun introspectionQuery(options: IntrospectionQueryOptions): String {
	val slots = Slots(options)

	return listOf(operationPart(slots), fullTypeFragment(slots), inputValueFragment(slots), typeRefFragment)
		.joinToString(separator = "\n\n", prefix = "\n", postfix = "\n  ")
}

/**
 * The strings upstream splices into its template, one per option.
 *
 * [unused] fills the two slots inside the `directives` selection that upstream leaves for options this version does not
 * have. They render as blank-but-indented lines in every combination, which is also why no combination ever asks for
 * `__Directive.isDeprecated`.
 */
private class Slots(options: IntrospectionQueryOptions) {

	val descriptions = if (options.descriptions) "description" else ""
	val directiveIsRepeatable = if (options.directiveIsRepeatable) "isRepeatable" else ""
	val inputDeprecation = if (options.inputValueDeprecation) "(includeDeprecated: true)" else ""
	val inputValueDeprecationReason = if (options.inputValueDeprecation) "deprecationReason" else ""
	val inputValueIsDeprecated = if (options.inputValueDeprecation) "isDeprecated" else ""
	val oneOf = if (options.oneOf) "isOneOf" else ""
	val schemaDescription = if (options.schemaDescription) descriptions else ""
	val specifiedByUrl = if (options.specifiedByUrl) "specifiedByURL" else ""
	val unused = ""
}

private fun operationPart(slots: Slots): String = """
	|    query IntrospectionQuery {
	|      __schema {
	|        ${slots.schemaDescription}
	|        queryType { name kind }
	|        mutationType { name kind }
	|        subscriptionType { name kind }
	|        types {
	|          ...FullType
	|        }
	|        directives {
	|          name
	|          ${slots.descriptions}
	|          ${slots.directiveIsRepeatable}
	|          ${slots.unused}
	|          ${slots.unused}
	|          locations
	|          args${slots.inputDeprecation} {
	|            ...InputValue
	|          }
	|        }
	|      }
	|    }
""".trimMargin()

private fun fullTypeFragment(slots: Slots): String = """
	|    fragment FullType on __Type {
	|      kind
	|      name
	|      ${slots.descriptions}
	|      ${slots.specifiedByUrl}
	|      ${slots.oneOf}
	|      fields(includeDeprecated: true) {
	|        name
	|        ${slots.descriptions}
	|        args${slots.inputDeprecation} {
	|          ...InputValue
	|        }
	|        type {
	|          ...TypeRef
	|        }
	|        isDeprecated
	|        deprecationReason
	|      }
	|      inputFields${slots.inputDeprecation} {
	|        ...InputValue
	|      }
	|      interfaces {
	|        ...TypeRef
	|      }
	|      enumValues(includeDeprecated: true) {
	|        name
	|        ${slots.descriptions}
	|        isDeprecated
	|        deprecationReason
	|      }
	|      possibleTypes {
	|        ...TypeRef
	|      }
	|    }
""".trimMargin()

private fun inputValueFragment(slots: Slots): String = """
	|    fragment InputValue on __InputValue {
	|      name
	|      ${slots.descriptions}
	|      type { ...TypeRef }
	|      defaultValue
	|      ${slots.inputValueIsDeprecated}
	|      ${slots.inputValueDeprecationReason}
	|    }
""".trimMargin()

private val typeRefFragment = """
	|    fragment TypeRef on __Type {
	|      kind
	|      name
	|      ofType {
	|        name
	|        kind
	|        ofType {
	|          name
	|          kind
	|          ofType {
	|            name
	|            kind
	|            ofType {
	|              name
	|              kind
	|              ofType {
	|                name
	|                kind
	|                ofType {
	|                  name
	|                  kind
	|                  ofType {
	|                    name
	|                    kind
	|                    ofType {
	|                      name
	|                      kind
	|                      ofType {
	|                        name
	|                        kind
	|                      }
	|                    }
	|                  }
	|                }
	|              }
	|            }
	|          }
	|        }
	|      }
	|    }
""".trimMargin()
