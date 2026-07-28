package io.fluidsonic.graphql

/**
 * The shared base of every rule this library ships.
 *
 * It exists only to spare the built-in rules from repeating the `context` property; a rule contributed from outside
 * extends [GValidationVisitor] directly and holds the context however it likes.
 */
internal abstract class ValidationRule(protected val context: GValidationContext) : GValidationVisitor()
