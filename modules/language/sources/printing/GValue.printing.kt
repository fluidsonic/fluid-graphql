package io.fluidsonic.graphql

/**
 * Returns [this] as a GraphQL literal on a single line, the encoding introspection's `__InputValue.defaultValue`
 * reports — `{ x: 1, y: 2 }` rather than the multi-line block form [Printer] writes into a document.
 *
 * Exists because [SdlTextPrinter] is internal to this module while the resolver that needs it lives in the
 * execution module.
 */
// https://spec.graphql.org/draft/#sec-The-__InputValue-Type
@InternalGraphqlApi
public fun GValue.printAsSingleLineLiteral(): String = SdlTextPrinter.printValue(this)
