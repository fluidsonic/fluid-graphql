package io.fluidsonic.graphql

/**
 * Reports every input object type extension of [schema] that applies `@oneOf`.
 *
 * §3.10.2's own words: "The `@oneOf` directive must not be provided by an Input Object type extension." A document
 * that wants a OneOf Input Object has to say so on the definition.
 *
 * Reads the *document* rather than the merged types, because merging concatenates the directive lists and a merged
 * type cannot say which of its declarations contributed the directive.
 *
 * graphql@17.0.2 implements neither this prohibition nor the field rules it guards: its `isOneOf` reads the
 * definition node alone, so `extend input Foo @oneOf` is silently ignored there and a `@oneOf` input object with
 * two non-null fields is accepted. fluid honours the directive on the merged type — see [validateInputFields] — and
 * this rule is what keeps that reading from turning a forbidden spelling into a working one.
 */
// https://spec.graphql.org/draft/#sec-Input-Object-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-OneOf-Input-Objects
internal fun validateOneOfOnInputObjectExtensions(schema: GSchema, errors: MutableList<GError>) {
	for (definition in schema.document.definitions) {
		if (definition !is GInputObjectTypeExtension) {
			continue
		}

		for (directive in definition.directives) {
			if (directive.name != GLanguage.defaultOneOfDirective.name) {
				continue
			}

			errors += GError(
				message = "Directive @${GLanguage.defaultOneOfDirective.name} must not be applied to an input object type extension.",
				nodes = listOf(directive.nameNode, definition.nameNode),
			)
		}
	}
}
