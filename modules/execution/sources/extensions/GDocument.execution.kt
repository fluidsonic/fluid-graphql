package io.fluidsonic.graphql

/**
 * Validates this document against [schema] using the default set of validation rules.
 *
 * Returns a list of [GError]s describing any violations found, or an empty list if the document is valid.
 *
 * Every returned error has [GError.isRequestError] set, because a document that fails validation is never executed.
 */
public fun GDocument.validate(schema: GSchema): List<GError> = Validator.default.validate(this, schema)

/**
 * Validates this document against [schema] using exactly [rules], and returns a list of [GError]s describing any
 * violations found, or an empty list if none were.
 *
 * Only the given rules run, so passing fewer than [GValidationRule.specified] accepts documents the specification
 * rejects. Every returned error has [GError.isRequestError] set, because a document that fails validation is never
 * executed.
 *
 * Reports at most 100 violations plus one terminal error saying the limit was reached. Use the overload taking
 * `maxErrors` to change that.
 */
public fun GDocument.validate(schema: GSchema, rules: List<GValidationRule>): List<GError> = Validator(rules = rules).validate(this, schema)

/**
 * Validates this document against [schema] using exactly [rules], reporting at most [maxErrors] violations, and
 * returns a list of [GError]s describing the violations found, or an empty list if there were none.
 *
 * Once [maxErrors] violations have been reported, validation is abandoned and one terminal error saying so is
 * appended — so a capped result holds `maxErrors + 1` errors, and `maxErrors = 0` yields that terminal error alone.
 * Validation stops rather than truncating, so the errors reported are those the traversal reached first in document
 * order.
 *
 * Only the given rules run, so passing fewer than [GValidationRule.specified] accepts documents the specification
 * rejects. Every returned error has [GError.isRequestError] set, because a document that fails validation is never
 * executed.
 *
 * @throws IllegalArgumentException if [maxErrors] is negative.
 */
public fun GDocument.validate(schema: GSchema, rules: List<GValidationRule>, maxErrors: Int): List<GError> =
	Validator(rules = rules).validate(this, schema, maxErrors = maxErrors)
