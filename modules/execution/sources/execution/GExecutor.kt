package io.fluidsonic.graphql

/**
 * Executes GraphQL operations against a schema.
 *
 * Use [GExecutor.default] to create an instance configured with a schema, resolvers, and coercers.
 * Call one of the [execute] overloads to run a query or a mutation.
 * Use [serializeResult] to convert the result into a plain map suitable for JSON serialization.
 *
 * **No serialization format is chosen here.** [serializeResult] answers a `Map<String, Any?>` and the caller
 * supplies the encoder, so the response can be written as JSON or as anything else that can represent a map, a
 * list, a string, a boolean, an integer, a floating-point number and null. This library ships no encoder of its
 * own.
 *
 * **Subscriptions are not supported.** A subscription operation is answered with the request error
 * "Subscription operations are not yet supported." and nothing is executed. Only `query` and `mutation`
 * operations run. The specification's *Subscribe* algorithm ends at a source stream that has to be carried
 * over a transport, and choosing that transport is not this library's decision to make; supporting
 * subscriptions therefore waits for an API that lets the caller supply it. Consequently no [execute] overload
 * returns a *response stream*: every one of them answers a single result, and a subscription operation makes
 * that result a request error.
 *
 * The overloads differ in whether they validate:
 *
 * - The two `documentSource` overloads parse, **validate** and then execute — the complete request
 *   pipeline, equivalent to `graphql()` in `graphql-js`. Use these unless you have a reason not to.
 * - [execute] taking a parsed [GDocument] **skips validation** entirely, equivalent to `execute()` in
 *   `graphql-js`. It assumes the document is already known to be valid.
 *
 * Only failures a client can actually cause — request errors and execution errors — are reported in the
 * returned [GResult]. A failure that means the schema is broken or that an API was misused, such as a
 * field without a resolver or a declared type the schema does not define, throws instead: it needs to
 * fail loudly during development rather than answer a client with an internal detail.
 *
 * The `execute` overload taking a parsed [GDocument] is the specification's memoization allowance for
 * *Validating Requests*: a document already known to be valid for this schema need not be validated again,
 * so a caller that caches validated documents skips straight to execution.
 *
 * Two of the specification's request inputs are supplied through fluid's own types rather than as
 * parameters named after the specification:
 *
 * - the request's `initialValue` is supplied by the `rootResolver` passed to [GExecutor.default], which
 *   produces the root value every top-level field resolver receives as its parent;
 * - the request's `extensions` map — the entry the specification reserves for implementation-specific
 *   inputs — is supplied as the typed [GExecutorContextExtensionSet] parameter of every [execute] overload,
 *   and reaches resolvers and coercers through [GExecutorContext.extensions].
 *
 * @see <a href="https://spec.graphql.org/draft/#sec-Execution">GraphQL specification: Execution</a>
 * @see <a href="https://spec.graphql.org/draft/#sec-Executing-Requests">GraphQL specification: Executing Requests</a>
 * @see <a href="https://spec.graphql.org/draft/#sec-Validating-Requests">GraphQL specification: Validating Requests</a>
 * @see <a href="https://spec.graphql.org/draft/#sec-Subscription">GraphQL specification: Subscription</a>
 * @see <a href="https://spec.graphql.org/draft/#sec-Response-Format.Response-Stream">GraphQL specification: Response Stream</a>
 * @see <a href="https://spec.graphql.org/draft/#sec-Serialization-Format">GraphQL specification: Serialization Format</a>
 */
public interface GExecutor {

	/**
	 * Parses [documentSource] as a GraphQL document, validates it against the schema and executes it.
	 *
	 * Returns a [GResult] containing the response data map on success, or errors on failure.
	 *
	 * The document is not executed if parsing or validation fails. All errors reported in that case are
	 * request errors (see [GError.isRequestError]), so [serializeResult] omits the `"data"` key entirely.
	 *
	 * @see <a href="https://spec.graphql.org/draft/#sec-Validation">GraphQL specification: Validation</a>
	 */
	public suspend fun execute(
		documentSource: String,
		operationName: String? = null,
		variableValues: Map<String, Any?> = emptyMap(),
		extensions: GExecutorContextExtensionSet = GExecutorContextExtensionSet.empty(),
	): GResult<Map<String, Any?>>

	/**
	 * Parses [documentSource] as a GraphQL document, validates it against the schema and executes it.
	 *
	 * Returns a [GResult] containing the response data map on success, or errors on failure.
	 *
	 * The document is not executed if parsing or validation fails. All errors reported in that case are
	 * request errors (see [GError.isRequestError]), so [serializeResult] omits the `"data"` key entirely.
	 *
	 * @see <a href="https://spec.graphql.org/draft/#sec-Validation">GraphQL specification: Validation</a>
	 */
	public suspend fun execute(
		documentSource: GDocumentSource.Parsable,
		operationName: String? = null,
		variableValues: Map<String, Any?> = emptyMap(),
		extensions: GExecutorContextExtensionSet = GExecutorContextExtensionSet.empty(),
	): GResult<Map<String, Any?>>

	/**
	 * Executes the already-parsed [document] **without validating it**.
	 *
	 * Returns a [GResult] containing the response data map on success, or errors on failure.
	 *
	 * This mirrors `execute()` in `graphql-js`: the caller guarantees that [document] is valid for the
	 * schema, typically because it was validated earlier (see [GDocument.validate]). Executing an
	 * invalid document is not an error — selections the schema does not define are simply skipped, so
	 * their response keys are absent.
	 *
	 * Use one of the `documentSource` overloads to validate before executing.
	 *
	 * This overload is the seam §5's Type System Evolution paragraph permits: a request already known to be free of
	 * validation errors may be executed without validating it again.
	 *
	 * @see <a href="https://spec.graphql.org/draft/#sec-Validation.Type-System-Evolution">GraphQL specification: Type System Evolution</a>
	 */
	public suspend fun execute(
		document: GDocument,
		operationName: String? = null,
		variableValues: Map<String, Any?> = emptyMap(),
		extensions: GExecutorContextExtensionSet = GExecutorContextExtensionSet.empty(),
	): GResult<Map<String, Any?>>

	/**
	 * Converts an execution result into a plain `Map<String, Any?>` following the GraphQL response format.
	 *
	 * The returned map contains an `"errors"` key whenever [result] carries errors, and that key comes first.
	 *
	 * The `"data"` key is omitted entirely if any of those errors is a request error
	 * (see [GError.isRequestError]). Otherwise the key is always present — set to the response data on
	 * success, or to `null` if an execution error propagated all the way to the root.
	 *
	 * `"errors"` and `"data"` are the only keys ever produced. In particular there is **no top-level
	 * `"extensions"` entry**: the specification reserves that entry for implementers and requires only that its
	 * value be a map when it is set, so a caller who wants one adds it to the returned map itself.
	 *
	 * Every value reachable in the returned map is a `Map`, a `List`, a `String`, a `Boolean`, an `Int`, a
	 * `Double` or `null`, which is what lets the caller hand it to any encoder supporting those primitives. For
	 * JSON that mapping is: `Map` to Object, `List` to Array, `String` to String, `Boolean` to `true`/`false`,
	 * `Int` and `Double` to Number, an enum value to its name as a String — which is what a resolver for an
	 * enum-typed field returns — and `null` to `null`. Maps preserve
	 * insertion order, so response entries appear in the order they were requested.
	 *
	 * @see <a href="https://spec.graphql.org/draft/#sec-Response">GraphQL specification: Response</a>
	 * @see <a href="https://spec.graphql.org/draft/#sec-Response-Format">GraphQL specification: Response Format</a>
	 * @see <a href="https://spec.graphql.org/draft/#sec-Execution-Result">GraphQL specification: Execution Result</a>
	 * @see <a href="https://spec.graphql.org/draft/#sec-Extensions">GraphQL specification: Extensions</a>
	 * @see <a href="https://spec.graphql.org/draft/#sec-Additional-Entries">GraphQL specification: Additional Entries</a>
	 * @see <a href="https://spec.graphql.org/draft/#sec-JSON-Serialization">GraphQL specification: JSON Serialization</a>
	 */
	public fun serializeResult(result: GResult<Map<String, Any?>>): Map<String, Any?>

	public companion object {

		/**
		 * Creates a [GExecutor] with the given [schema] and optional customization.
		 *
		 * @param schema The GraphQL schema to execute against.
		 * @param exceptionHandler Handles exceptions thrown by resolvers and coercers. Defaults to propagating the exception.
		 * @param fieldResolver Fallback resolver used when a field has no resolver attached directly to its definition.
		 * @param rootResolver Provides the root value passed to top-level field resolvers. Defaults to [GRootResolver.unit].
		 */
		public fun default(
			schema: GSchema,
			exceptionHandler: GExceptionHandler? = null,
			fieldResolver: GFieldResolver<Any>? = null,
			rootResolver: GRootResolver = GRootResolver.unit(),
		): GExecutor = DefaultExecutor(
			exceptionHandler = exceptionHandler,
			fieldResolver = fieldResolver,
			schema = schema,
			rootResolver = rootResolver,
		)
	}
}
