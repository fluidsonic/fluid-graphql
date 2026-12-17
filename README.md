# fluid-graphql

[![Maven Central](https://img.shields.io/maven-central/v/io.fluidsonic.graphql/fluid-graphql?label=Maven%20Central)](https://search.maven.org/artifact/io.fluidsonic.graphql/fluid-graphql)
[![Tests](https://github.com/fluidsonic/fluid-graphql/workflows/Tests/badge.svg)](https://github.com/fluidsonic/fluid-graphql/actions?workflow=Tests)
[![Kotlin](https://img.shields.io/badge/Kotlin-2.4.10%20(JVM)-blue.svg)](https://github.com/JetBrains/kotlin/releases/v2.4.10)
[![#fluid-libraries Slack Channel](https://img.shields.io/badge/slack-%23fluid--libraries-543951.svg?label=Slack)](https://kotlinlang.slack.com/messages/C7UDFSVT2/)

A Kotlin/JVM GraphQL library for building schemas, executing queries, and parsing GraphQL documents.

## Installation

Add the umbrella artifact (includes all modules) to your Gradle build:

```kotlin
// build.gradle.kts
dependencies {
    implementation("io.fluidsonic.graphql:fluid-graphql:0.20.0")
}
```

Or depend on individual modules:

```kotlin
dependencies {
    // Core type system, parser, printer, AST
    implementation("io.fluidsonic.graphql:fluid-graphql-language:0.20.0")

    // Kotlin DSL for building schemas and documents
    implementation("io.fluidsonic.graphql:fluid-graphql-dsl:0.20.0")

    // Query execution engine and validation
    implementation("io.fluidsonic.graphql:fluid-graphql-execution:0.20.0")
}
```

## Quick Start

```kotlin
import io.fluidsonic.graphql.*
import kotlinx.coroutines.runBlocking

fun main() = runBlocking {
    val schema = GraphQL.schema {
        Query {
            field("hello" of !String) {
                resolve { "Hello, world!" }
            }
        }
    }

    val executor = GExecutor.default(schema = schema)
    val result = executor.execute("{ hello }")
    println(executor.serializeResult(result))
    // {data={hello=Hello, world!}}
}
```

## Schema Definition

Schemas are built with `GraphQL.schema { }`. The DSL provides type-safe builders for every GraphQL type.

### Object Types and Fields

```kotlin
val schema = GraphQL.schema {
    Query {
        field("user" of type("User")) {
            argument("id" of !String)
            resolve {
                val id = arguments["id"] as String
                User(id = id, name = "Alice")
            }
        }
    }

    Object(type("User")) {
        field("id" of !String)
        field("name" of !String)
    }
}
```

### Non-null and List Types

Use `!` to make a type non-null, and `List(...)` to wrap a type in a list:

```kotlin
Object(type("Post")) {
    field("id" of !String)          // String! — non-null
    field("tags" of List(!String))  // [String!] — list of non-null strings
    field("comments" of !List(!type("Comment")))  // [Comment!]! — non-null list of non-null
}
```

Built-in scalar type references available inside the DSL: `String`, `Int`, `Float`, `Boolean`, `ID`.

### Arguments with Default Values

```kotlin
Query {
    field("posts" of List(type("Post"))) {
        argument("limit" of Int) {
            default(value(10))
        }
        argument("status" of type("Status")) {
            default(enum("PUBLISHED"))
        }
    }
}
```

### Enums

```kotlin
val Status by type

Enum(Status) {
    value("DRAFT")
    value("PUBLISHED")
    value("ARCHIVED") {
        deprecated("Use DRAFT instead")
    }
}
```

### Interfaces

```kotlin
val Node by type
val Post by type
val Comment by type

Interface(Node) {
    field("id" of !ID)
}

Object(Post implements Node) {
    field("id" of !ID)
    field("title" of !String)
}

Object(Comment implements Node) {
    field("id" of !ID)
    field("body" of !String)
}
```

An object implementing multiple interfaces:

```kotlin
Object(type("BlogPost") implements type("Node") and type("Timestamped")) {
    field("id" of !ID)
    field("createdAt" of !String)
    field("title" of !String)
}
```

### Unions

```kotlin
val SearchResult by type
val Post by type
val User by type

Union(SearchResult with Post or User)
```

### Input Objects

```kotlin
val CreatePostInput by type

InputObject(CreatePostInput) {
    argument("title" of !String)
    argument("body" of !String)
    argument("tags" of List(!String))
}

Mutation {
    field("createPost" of !type("Post")) {
        argument("input" of !CreatePostInput)
    }
}
```

### Custom Scalars

```kotlin
val Date by type

Scalar(Date) {
    description("An ISO-8601 date string (e.g. 2024-01-15)")
}
```

See [Custom Scalar Coercion](#custom-scalar-coercion) for attaching coercers.

### Directives

```kotlin
Directive("auth") {
    description("Requires the caller to be authenticated")
    argument("role" of String) {
        default(value("USER"))
    }
    on(FIELD_DEFINITION or OBJECT)
}
```

### The `by type` delegation pattern

Use `val MyType by type` to derive a `GNamedTypeRef` from the property name. This avoids repeating string literals:

```kotlin
val schema = GraphQL.schema {
    val User by type
    val Post by type

    Query {
        field("user" of User) {
            argument("id" of !ID)
        }
        field("posts" of List(Post))
    }

    Object(User) {
        field("id" of !ID)
        field("name" of !String)
    }

    Object(Post) {
        field("id" of !ID)
        field("title" of !String)
    }
}
```

### Descriptions and Deprecation

```kotlin
Object(type("User")) {
    description("A registered user of the system")

    field("id" of !ID) {
        description("Unique identifier")
    }
    field("legacyId" of String) {
        deprecated("Use `id` instead")
    }
}
```

## Field Resolution

### Inline `resolve {}` blocks

The simplest way to attach a resolver is the `resolve { }` block on a field definition. The lambda receives the parent object as its argument:

```kotlin
Object(type("User")) {
    field("id" of !String) {
        resolve { parent: Any -> (parent as User).id }
    }
}
```

### Typed `Object<KotlinType>` with type-safe resolvers

Use the typed `Object<KotlinType>` overload for compile-time safety. The resolver lambda receives the correctly-typed parent:

```kotlin
data class User(val id: String, val name: String)

val schema = GraphQL.schema {
    val User by type

    Query {
        field("me" of User) {
            resolve { currentUser() }
        }
    }

    Object<User>(User) {
        field("id" of !String) {
            resolve { it.id }
        }
        field("name" of !String) {
            resolve { it.name }
        }
    }
}
```

### Accessing arguments in resolvers

The `GFieldResolverContext` receiver exposes `arguments` (a `Map<String, Any?>`), `fieldDefinition`, `parentType`, `path`, and the full `execution` context:

```kotlin
field("greeting" of !String) {
    argument("name" of !String)
    resolve {
        val name = arguments["name"] as String
        "Hello, $name!"
    }
}
```

### Accessing executor context extensions in resolvers

Per-request data (such as the current user) can be passed via `GExecutorContextExtensionSet` and read inside any resolver:

```kotlin
object CurrentUserKey : GExecutorContextExtensionKey<User>

field("me" of type("User")) {
    resolve {
        execution.extensions[CurrentUserKey]
    }
}
```

### Fallback field resolver

Provide a `fieldResolver` to `GExecutor.default` to handle fields that have no inline resolver — useful for property-based default resolution or middleware:

```kotlin
val executor = GExecutor.default(
    schema = schema,
    fieldResolver = GFieldResolver { parent ->
        // called for every field without an explicit resolver
        next()
    }
)
```

## Custom Scalar Coercion

Coercion belongs to the scalar type. `GScalarType` declares the four members a scalar's coercion is made of, mirroring `GraphQLScalarType` in graphql-js:

| Member | Signature | Called when |
| --- | --- | --- |
| `coerceOutputValue` | `(value: Any) -> Any` | a resolver returned a value of this scalar type |
| `coerceInputValue` | `(value: Any) -> Any?` | a value arrives as a variable |
| `coerceInputLiteral` | `((value: GValue) -> Any?)?` | a value is written inline in the document |
| `valueToLiteral` | `(value: Any?) -> GValue?` | a Kotlin value has to be turned back into a literal |

None of them ever receives `null`: nullability is resolved before coercion is reached. `coerceInputLiteral` is a nullable *property* rather than an overridable function, because "defines no literal coercion" and "coerces a literal to `null`" are different answers — when it is absent, the caller unwraps the literal generically and passes the result to `coerceInputValue` instead.

The five built-in scalars override what each of them needs, and a custom scalar inherits the defaults: identity for the two value directions, `null` for the two literal ones. So a custom scalar with no coercion attached accepts and passes through anything.

`GScalarType` is `sealed` and `GCustomScalarType` is `final`, so these four members are the contract a *caller* reads, not an extension point. You customise a scalar by **attaching a coercer**.

### Attaching a coercer with the DSL

Three functions are available inside a `Scalar { }` block, one per channel:

```kotlin
import io.fluidsonic.graphql.*
import java.time.LocalDate

val schema = GraphQL.schema {
    val Date by type

    Query {
        field("today" of !Date) {
            resolve { LocalDate.of(2024, 1, 15) }
        }
        field("isLeapYear" of !Boolean) {
            argument("date" of !Date)
            resolve { (arguments["date"] as LocalDate).isLeapYear }
        }
    }

    Scalar(Date) {
        description("An ISO-8601 date, for example 2024-01-15.")

        // A value written inline in the document.
        coerceInputLiteral { literal ->
            when (literal) {
                is GStringValue -> LocalDate.parse(literal.value)
                else -> GError("Date must be written as a string.").throwException()
            }
        }

        // A value supplied as a variable, already parsed from JSON.
        coerceInputValue { value ->
            when (value) {
                is String -> LocalDate.parse(value)
                else -> GError("Date must be supplied as a string.").throwException()
            }
        }

        // A value returned by a resolver.
        coerceOutputValue { value -> value.toString() }
    }
}
```

Four rules govern what an attached coercer may assume:

- **Each channel is attached separately.** Registering one leaves the other two on the scalar's own coercion, which is a common source of asymmetry — a scalar that coerces literals but not variables behaves differently depending on how the client sends the value. Registering the same channel twice throws while the schema is being built.
- **An attached coercer replaces the type's coercion — precedence, not composition.** If one is attached, the type's own coercion never runs. There is nothing to delegate back to and no `next()`.
- **A coercer is a plain single-argument function.** No receiver, no context object. Report a rejection by throwing a `GErrorException` with a bare message — `GError("…").throwException()` — and add no path or location: the converter that called you supplies the field, argument or variable, which is context a coercer cannot know.
- **The built-in scalars are out of reach.** The schema factory refuses any type definition named `Boolean`, `Float`, `ID`, `Int` or `String`, so `Boolean`/`Float`/`ID`/`Int`/`String` cannot be given a custom coercer. Define a distinctly named scalar instead.

### Attaching a coercer to a hand-built node

The DSL functions are sugar over node extensions. Six accessors expose them, one per node kind and channel:

| Accessor | Node type | Coercer type |
| --- | --- | --- |
| `inputLiteralCoercer` | `GLeafType` (scalar or enum) | `GInputLiteralCoercer<GValue>` |
| `inputValueCoercer` | `GLeafType` | `GInputValueCoercer<Any>` |
| `outputValueCoercer` | `GLeafType` | `GOutputValueCoercer<Any>` |
| `inputLiteralCoercer` | `GInputObjectType` | `GInputLiteralCoercer<Map<String, Any?>>` |
| `inputValueCoercer` | `GInputObjectType` | `GInputValueCoercer<Map<String, Any?>>` |
| `outputValueCoercer` | `GObjectType` | `GOutputValueCoercer<Map<String, Any?>>` |

Each name exists twice: as a read-only `val` on the node type for reading a coercer back, and as a `var` on `GNodeExtensionSet.Builder` for attaching one.

```kotlin
val dateType = GCustomScalarType(
    name = "Date",
    extensions = GNodeExtensionSet {
        inputLiteralCoercer = GInputLiteralCoercer { literal ->
            when (literal) {
                is GStringValue -> LocalDate.parse(literal.value)
                else -> GError("Date must be written as a string.").throwException()
            }
        }
        outputValueCoercer = GOutputValueCoercer { value -> value.toString() }
    },
)

val attached: GInputLiteralCoercer<GValue>? = dateType.inputLiteralCoercer
```

A coercer on an input object or an object type is invoked with the `Map<String, Any?>` of *already coerced* members — never with the raw `GObjectValue`. That is what the `Map` type arguments in the table above mean.

### Where a coercion failure surfaces

- A **literal** a coercer rejects is a *validation* error when the request goes through one of the `execute(documentSource = …)` overloads, so it aborts the request before execution begins. Through `execute(document = …)`, which does not validate, the same literal fails during execution and becomes an execution error instead.
- A **variable** a coercer rejects is a request error: `serializeResult` omits the `"data"` key, and the error carries no `path`, because a variable is not a response field.
- An **output** value a coercer rejects is an execution error at that field's path, and nullifies the nearest nullable ancestor.
- A `GErrorException` from a coercer is never handed to a `GExceptionHandler` — it is already a GraphQL error, and the executor only fills in its `path` if the origin has one. A `CancellationException` is not either; it unwinds. Every other exception goes to the handler, and `GExceptionOrigin` tells it which channel threw.

## Executing Queries

```kotlin
val executor = GExecutor.default(schema = schema)

// Execute from a query string (suspend function)
val result: GResult<Map<String, Any?>> = executor.execute("{ hello }")

// With operation name and variables
val result = executor.execute(
    documentSource = "query GetUser(\$id: ID!) { user(id: \$id) { name } }",
    operationName = "GetUser",
    variableValues = mapOf("id" to "42")
)

// Convert result to a plain map for JSON serialization
val response: Map<String, Any?> = executor.serializeResult(result)
// { "errors": [...], "data": { ... } }
```

### Passing per-request context

Use `GExecutorContextExtensionSet` to attach request-scoped data (auth context, request ID, etc.):

```kotlin
object CurrentUserKey : GExecutorContextExtensionKey<User>

val extensions = GExecutorContextExtensionSet {
    set(CurrentUserKey, authenticatedUser)
}

val result = executor.execute(
    documentSource = "{ me { name } }",
    extensions = extensions
)
```

### Providing a root value

By default, the root value passed to top-level field resolvers is `Unit`. Use `GRootResolver` to provide a meaningful root object:

```kotlin
val executor = GExecutor.default(
    schema = schema,
    rootResolver = GRootResolver.constant(myRootObject)
)
```

## Validation

### Validating a document

Validate a parsed document against a schema before executing it. Requires the `fluid-graphql-execution` module.

```kotlin
val document = GDocument.parse("{ user { id name } }").valueOrThrow()
val errors: List<GError> = document.validate(schema)

if (errors.isEmpty()) {
    println("Document is valid")
} else {
    errors.forEach { println(it.describe()) }
}
```

31 rules run in a single traversal. Thirty of them are what the specification requires, covering field and argument existence, argument and value types, operation kinds the schema declares a root type for, fragment cycles and type conditions, variable definition and usage, directive locations and uniqueness, leaf and composite selections, field selection merging, and the `@oneOf` constraints. It is not the whole of the specification's *Validation* section — see [Deliberate divergences from graphql-js](#deliberate-divergences-from-graphql-js) for what is deliberately absent.

The thirty-first, `MaxIntrospectionDepthRule`, is not a specification rule; it is in the default set because graphql-js puts it in `specifiedRules` too. `__Type.fields`, `interfaces`, `possibleTypes` and `inputFields` each lead back to `__Type`, so nesting any combination of them three deep beneath `__schema` or `__type` is rejected with `Maximum introspection depth exceeded` — one error per introspection root field. `ofType` and `args` are exempt at any depth, which is why the canonical `getIntrospectionQuery()` document — whose `TypeRef` fragment nests `ofType` nine deep — still validates with zero errors.

Errors come back in document order. Validation stops after 100 errors and appends a final `Too many validation errors, error limit reached. Validation aborted.`, so the list is at most 101 long. The `validate(schema, rules, maxErrors)` overload moves that cap: `maxErrors = 5` yields at most six errors, `maxErrors = 0` yields the terminal error alone, and a negative value is an `IllegalArgumentException`.

You usually do not need to call this yourself: the two `execute(documentSource = …)` overloads parse, validate and only then execute. `execute(document = …)` deliberately skips validation, so it is the overload to use when you have already validated.

### Adding your own document rules

The rule set is a seam. `GValidationRule` is a public functional interface producing a `GValidationVisitor`, `GValidationRule.specified` is the default set, and `document.validate(schema, rules)` runs exactly the rules passed to it — so you can add rules, or drop some.

One opt-in rule ships with the library: `GValidationRule.noSchemaIntrospection`, a port of graphql-js' `NoSchemaIntrospectionCustomRule`. It is deliberately outside `specified`, as it is upstream.

```kotlin
val errors = document.validate(
    schema = schema,
    rules = GValidationRule.specified + GValidationRule.noSchemaIntrospection,
)

// "{ __schema { types { name } } }" now reports two errors — one per field whose type is an
// introspection type — while "{ __typename }" still validates.
```

It reports rather than blocks: `GExecutor` validates with `GValidationRule.specified` alone, `execute(document = …)` skips validation entirely, and the executor resolves `__schema` and `__type` by name in either case. A deployment that must actually refuse introspection has to run this rule itself and reject the request before executing.

### Validating a schema

A schema that parses is not necessarily a legal schema. `GSchema.validate()` reports the specification violations it can find as data, and `GSchema.assertValid()` throws instead:

```kotlin
val schema = GSchema.parse(
    """
        type Query {
            pet: Pet
        }

        interface Named {
            name: String!
        }

        type Pet implements Named {
            id: ID!
        }
    """.trimIndent()
).valueOrThrow()

val errors: List<GError> = schema.validate()
// [Interface field Named.name expected but Pet does not provide it.]

schema.assertValid()  // throws GErrorException carrying exactly those errors
```

The rules that ship: a missing query root operation type, a root operation type that does not name an object type or that serves as more than one root; the same non-repeatable directive applied more than once to the schema or to a type, counting what their extensions apply; a directive definition with no location or a repeated argument name; a type that defines no member at all; a member or argument declared twice, counting what extensions declare; a name beginning with `__`, which introspection reserves; a field typed with an input type, or an argument or input field typed with an output type; `@deprecated` on a required argument or required input field; a default value its own type does not accept; a union member that is not an object type or appears twice; a repeated, non-interface or self-referencing interface declaration; a type that does not provide a field of an interface it declares or fails to declare an interface implied by one it does; an implementing field typed incompatibly with the interface field or disagreeing with it about arguments or deprecation; the two `@oneOf` input-field rules; and an input object no finite value can satisfy because its required fields — or their default values — form a cycle. A `GSchema` is immutable, so the answer is computed once and every later call returns the same list.

Every rule `validateSchema()` checks in graphql-js is checked. The KDoc of `GSchema.validate()` enumerates the full set.

Structural problems never reach either function — a duplicate or reserved type name makes schema construction throw, so no such schema exists to be validated.

## Parsing and Printing

### Parsing

```kotlin
// Parse a query document
val result: GResult<GDocument> = GDocument.parse("{ hello }")
val document = result.valueOrThrow()

// Parse a schema SDL
val schemaResult: GResult<GDocument> = GDocument.parse("""
    type Query {
        hello: String
    }
""".trimIndent())
```

### Building a schema from SDL

`GSchema.parse` parses SDL and resolves it into a schema in one step:

```kotlin
val schema: GSchema = GSchema.parse(
    """
        type Query {
            hello: String!
        }
    """.trimIndent()
).valueOrThrow()
```

Only *parse* errors travel in the `GResult`. A document that parses but cannot become a schema throws a `GErrorException`, because it is a programming error rather than something a client caused. Two things trigger that:

- two type definitions sharing a name, and
- a type definition carrying a reserved name — one of the five built-in scalars, or any name beginning with `__`.

`GLanguage.isReservedTypeName(name)` answers the second question ahead of time, which is what you want when building a schema from names you do not control:

```kotlin
GLanguage.isReservedTypeName("Int")     // true — built-in scalar
GLanguage.isReservedTypeName("__Type")  // true — reserved for introspection
GLanguage.isReservedTypeName("User")    // false
```

#### Type system extensions

`extend type`, `extend interface`, `extend union`, `extend enum`, `extend input`, `extend scalar` and `extend schema` are merged into the schema:

```kotlin
val schema = GSchema.parse(
    """
        type Query {
            hello: String!
        }

        extend type Query {
            goodbye: String!
        }
    """.trimIndent()
).valueOrThrow()

println(printSchema(schema))
// type Query {
//   hello: String!
//   goodbye: String!
// }
```

Members accumulate in document order, two extensions of the same target both apply, and a member that collides with an existing one replaces it in place — so an extended definition keeps its original member order and genuinely new members append. An extension whose target the document does not define, or which targets a built-in scalar, or whose kind does not match the target's, is silently ignored rather than reported.

`GSchema.document` keeps the unmerged definitions *and* the extension nodes, so it is not the place to read the merged result from — print the schema instead.

### Printing a document

Every `GNode` can be serialized back to a GraphQL string via `GNode.print(node)` or simply `toString()`. This printer is lossless: it prints the node as written.

```kotlin
val document = GDocument.parse("query { hello }").valueOrThrow()
println(document.toString())
// query {
//   hello
// }

// Custom indentation
println(GNode.print(document, indent = "    "))
```

### Printing a schema

`printSchema(schema)` and `printType(type)` print a resolved `GSchema`, byte for byte what graphql-js's `printSchema()` and `printType()` produce for the same schema:

```kotlin
val schema = GraphQL.schema {
    Query {
        field("hello" of !String)
    }
}

println(printSchema(schema))
// type Query {
//   hello: String!
// }

println(printType(schema.queryType!!))
// type Query {
//   hello: String!
// }
```

This is the schema's *public shape*, not a copy of the document it was built from, and the difference is deliberate. `printSchema` merges type extensions, omits the built-in scalars, the introspection types and the five specified directive definitions, and drops every applied directive except `@deprecated`, `@oneOf` and `@specifiedBy` — a custom `@auth` on a type simply does not appear. It emits directive definitions before types regardless of document order, prints every description as a block string, and writes a `schema { … }` block only when the schema carries a description or a root operation type is named something other than `Query`, `Mutation` or `Subscription`. The result has no trailing line break.

`GSchema.toString()` routes to `printSchema`, so it filters in exactly those ways — but it passes `indent = "\t"`, so its output is tab-indented rather than the two spaces `printSchema(schema)` and upstream emit. Use `printSchema(schema)` when the exact bytes matter. `printType` is the exception that prints whatever it is handed, built-in scalars and introspection types included.

## Error Handling

### `GResult<Value>`

Operations that can fail return a `GResult<Value>` — a sealed class with `Success` and `Failure` variants. A `Success` may still carry non-fatal errors alongside its value.

```kotlin
val result: GResult<GDocument> = GDocument.parse(source)

// Pattern match
when (result) {
    is GResult.Success -> println("Parsed: ${result.value}")
    is GResult.Failure -> println("Errors: ${result.errors}")
}

// Convenient extractors
val document = result.valueOrNull()          // null on failure
val document = result.valueOrThrow()         // throws GErrorException on failure
val document = result.valueWithoutErrorsOrNull()  // null if any errors present

// Transform
val names = result.mapValue { doc -> doc.definitions.map { it } }

// Chain
val validated = result.flatMapValue { doc ->
    val errors = doc.validate(schema)
    if (errors.isEmpty()) GResult.success(doc) else GResult.failure(errors)
}

// Early exit pattern
fun process(result: GResult<GDocument>): GResult<String> {
    val doc = result.ifErrors { errors -> return GResult.failure(errors) }
    return GResult.success(doc.toString())
}
```

### `GError`

`GError` is the standard error type, following the GraphQL response format:

```kotlin
val error = GError(
    message = "Not found",
    path = GPath.ofName("user"),
    extensions = mapOf("code" to "NOT_FOUND")
)

// Throw as an exception (caught by executor and turned into a response error)
error.throwException()

// Describe with source location context
println(error.describe())
```

### `GErrorException`

`GErrorException` bridges between the error-result model and Kotlin exceptions. It is thrown by `valueOrThrow()` and by `GError.throwException()`. Inside resolvers, throwing a `GErrorException` causes the executor to include its errors in the GraphQL response rather than propagating the exception.

```kotlin
throw GErrorException(GError("Something went wrong"))
// or equivalently:
GError("Something went wrong").throwException()
```

## Exception Handling

By default, exceptions thrown inside resolvers or coercers propagate out of `GExecutor.execute`. Provide a `GExceptionHandler` to translate them into GraphQL errors instead:

```kotlin
val executor = GExecutor.default(
    schema = schema,
    exceptionHandler = GExceptionHandler { exception ->
        when (exception) {
            is NotFoundException -> GError(
                message = exception.message ?: "Not found",
                extensions = mapOf("code" to "NOT_FOUND")
            )
            else -> GError("Internal server error")
        }
    }
)
```

The handler receives the exception via its `GExceptionHandlerContext` receiver, which also provides the `GExceptionOrigin` saying where it came from. `GExceptionOrigin` is a sealed interface with five implementations — one per place that runs caller-supplied code, so the two input channels are distinguished:

| Origin | The exception came from |
| --- | --- |
| `GExceptionOrigin.FieldResolver` | a `GFieldResolver` — including a list value it handed back that fails while being iterated, such as a `Sequence` whose body throws part-way |
| `GExceptionOrigin.RootResolver` | a `GRootResolver` |
| `GExceptionOrigin.InputLiteralCoercer` | a `GInputLiteralCoercer` — a value written inline in the document |
| `GExceptionOrigin.InputValueCoercer` | a `GInputValueCoercer` — a value supplied as a variable |
| `GExceptionOrigin.OutputValueCoercer` | a `GOutputValueCoercer` — a value returned by a resolver |

Each carries the `context` that was active and the offending `resolver` or `coercer`. `origin.path` is *not* always a response path: `InputValueCoercer` names the variable there, because a variable failure has no response field to point at. For a list value that fails while being iterated it is the position being completed, so it may end in a list index rather than the field's own name.

A `GError` the handler returns is completed rather than replaced: if it carries no `path`, the response position it failed at is stamped on, and if it carries neither `nodes` nor `origins`, the field selection it failed at is — so the response reports `locations` as the specification asks. Set either yourself to point somewhere else.

Note: `GErrorException` (thrown via `GError.throwException()`) is never passed to the exception handler — it is always treated as a GraphQL error automatically.

## Node Extensions

`GNodeExtensionSet` provides a typed key-value map for attaching arbitrary metadata to any `GNode` without modifying the AST. This is the mechanism fluid-graphql itself uses to attach resolvers and coercers to schema nodes.

### Defining a key

```kotlin
data class AuthRequirement(val role: String)

object AuthRequirementKey : GNodeExtensionKey<AuthRequirement>
```

### Attaching metadata during schema construction

```kotlin
val schema = GraphQL.schema {
    Query {
        field("adminData" of !String) {
            extension(AuthRequirementKey, AuthRequirement(role = "ADMIN"))
            resolve { "secret" }
        }
    }
}
```

### Reading metadata from AST nodes

```kotlin
val fieldDef: GFieldDefinition = schema.queryType!!.fieldDefinition("adminData")!!
val auth: AuthRequirement? = fieldDef.extensions[AuthRequirementKey]
```

## Executor Context Extensions

`GExecutorContextExtensionKey` is the per-request equivalent of `GNodeExtensionKey`. Use it to pass request-scoped values (current user, trace context, etc.) into resolvers without threading parameters through every call.

### Defining a key

```kotlin
data class RequestContext(val userId: String, val isAdmin: Boolean)

object RequestContextKey : GExecutorContextExtensionKey<RequestContext>
```

### Passing extensions on each request

```kotlin
val extensions = GExecutorContextExtensionSet {
    set(RequestContextKey, RequestContext(userId = "42", isAdmin = false))
}

val result = executor.execute(
    documentSource = "{ me { name } }",
    extensions = extensions
)
```

### Reading extensions inside resolvers

```kotlin
Object<User>(type("User")) {
    field("isAdmin" of !Boolean) {
        resolve {
            val ctx = execution.extensions[RequestContextKey]
            ctx?.isAdmin ?: false
        }
    }
}
```

## Building Query Documents Programmatically

Use `GraphQL.document { }` to build a `GDocument` without writing a query string:

```kotlin
val document = GraphQL.document {
    query("GetUser") {
        "user" {
            argument("id", value("42"))
            "id"()
            "name"()
            "email"()
        }
    }
}

// Equivalent to:
// query GetUser {
//   user(id: "42") {
//     id
//     name
//     email
//   }
// }
```

### Mutations and subscriptions

```kotlin
val doc = GraphQL.document {
    mutation("CreatePost") {
        "createPost" {
            "id"()
            "title"()
        }
    }
}
```

> **Subscriptions cannot be executed.** The builder and the parser accept a subscription operation, and validation checks it, but `GExecutor` answers one with the request error `Subscription operations are not yet supported.` and executes nothing. The document below is therefore only useful for building, printing or validating — never for executing. Subscription support is [deferred beyond 1.0](#deferred-beyond-10) on purpose.

```kotlin
GraphQL.document {
    subscription("OnMessage") {
        "messageAdded" {
            "id"()
            "body"()
        }
    }
}
```

### Fragment spreads and inline fragments

```kotlin
val doc = GraphQL.document {
    query {
        "search" {
            on("Post") {
                "title"()
            }
            on("User") {
                "name"()
            }
            fragment("CommonFields")
        }
    }

    fragment("CommonFields") {
        // on a particular type — set via the fragment builder
        "id"()
        "createdAt"()
    }
}
```

### Field aliases

```kotlin
GraphQL.document {
    query {
        "user"(alias = "currentUser") {
            "id"()
        }
    }
}
```

## Module Structure

```
io.fluidsonic.graphql

  fluid-graphql-language
    - GNode, GDocument, GSchema (AST model)
    - GDocument.parse(), GSchema.parse(), GNode.print()
    - printSchema(), printType()
    - GSchema.validate(), GSchema.assertValid()
    - GScalarType and its four coercion members
    - GLanguage (name predicates, built-in directives)
    - GResult, GError, GErrorException
    - GNodeExtensionKey, GNodeExtensionSet
    - Visitor, NodeWalker (AST traversal; @InternalGraphqlApi)

        ^
        |

  fluid-graphql-dsl
    - GraphQL.schema { } (GSchemaBuilder)
    - GraphQL.document { } (GraphQLDocumentBuilder)

        ^
        |

  fluid-graphql-execution
    - GExecutor.default()
    - GDocument.validate()
    - the document rule seam: GValidationRule (with .specified and
      .noSchemaIntrospection, plus a named handle per rule) and
      GValidationVisitor — see "Adding your own document rules"
    - GFieldResolver, GRootResolver
    - GInputLiteralCoercer, GInputValueCoercer, GOutputValueCoercer
    - inputLiteralCoercer / inputValueCoercer / outputValueCoercer accessors
    - GExceptionHandler, GExceptionOrigin
    - GExecutorContextExtensionKey, GExecutorContextExtensionSet
    - resolve { }, coerceInputLiteral { }, coerceInputValue { },
      coerceOutputValue { } and typed Object<T> — DSL extensions,
      so they additionally need fluid-graphql-dsl on the compile path
```

`fluid-graphql-execution` depends on `fluid-graphql-dsl` as an `implementation` dependency, not an `api` one: everything except the DSL bridge listed above works on `GSchema` and the AST alone, so a consumer that only parses, validates and executes never sees the DSL. Depend on both modules, or on the umbrella `fluid-graphql` artifact, if you want the DSL bridge.

## Target Specification Revision

fluid-graphql implements the GraphQL specification **Working Draft** at <https://spec.graphql.org/draft/>, and every citation in the sources and tests uses that base.

The nearest ratified release the implemented feature set corresponds to is [September 2025](https://spec.graphql.org/September2025/) — the first one containing `@oneOf` and `__Type.isOneOf`, both of which fluid implements. October 2021 does not have them.

Wherever the specification leaves a decision open, **graphql-js 17.0.2** is the tiebreaker, and every behavioural claim about it in this repository has been established by executing it rather than by reading it. fluid-graphql is an intentional close port: a divergence is treated as a defect to fix unless it is listed below.

## Deliberate Divergences from graphql-js

Each of these is a decision, not an oversight. Differences that are *not* decisions are listed separately under [Known differences not yet reconciled](#known-differences-not-yet-reconciled); anything differing from graphql-js 17.0.2 that appears in neither place is a bug worth reporting.

| Divergence | Why |
| --- | --- |
| **No type parameters on `GScalarType`.** Upstream has `GraphQLScalarType<TInternal = unknown, TExternal = TInternal>`. | Forced. Kotlin has no default type arguments ([KT-4188](https://youtrack.jetbrains.com/issue/KT-4188)), so porting the signature would make every mention of `GScalarType` spell out both arguments. Coercion is typed `Any`/`Any?` instead. |
| **Built-in scalars are per-schema instances, compared by name and runtime class.** Upstream's are process-wide singletons compared by reference. | A coercer attaches to a *node* through its `GNodeExtensionSet`, so one shared `GIntType` would carry one schema's coercer into every other schema in the process. Reference identity is therefore not stable, and `equals` cannot use it. |
| **A reserved or duplicate type name throws while the schema is being constructed.** Upstream accepts `ID` and `__Foo` as type names and reports the latter from `validateSchema()`. Four further structural problems throw from the same place and are **not** divergences: a type reference naming no definition, an `extend` naming a type nothing defines or one of a different kind, two directive definitions of the same name, and more than one `schema { … }` definition. graphql-js's `buildSchema` refuses all of them identically, with the same messages — down to `Must provide only one schema definition.` | A schema that redefines a built-in scalar or shadows an introspection type has no correct interpretation, and before 0.19.0 a `scalar Int` was accepted and then silently discarded. Failing at construction makes it impossible to hold such a schema at all. `GLanguage.isReservedTypeName` exists so a caller can ask instead of catching. A dangling reference has no escape hatch upstream either — `assumeValid: true` only changes the message to `Unknown type: "Missing".` — while an orphan `extend` is one it *does* silently drop; fluid ships no such option, so it always reports. All five checks report **every** occurrence into one list and throw together, in the order the document writes them — so `type Foo { a: Int } type Foo { b: Missing }` reports the duplicate name and then the dangling reference inside that very definition, exactly as upstream's single `validateSDL` traversal does. |
| **Unknown directives, invalid directive locations, repeated non-repeatable directives and unknown directive arguments are checked while validating a *document*, not while building a schema.** Upstream checks all four in `validateSDL`, which is `buildSchema`'s first step, so `GSchema` construction here accepts SDL that `buildSchema` rejects: `type Query @skip { a: String }` builds. Such a problem surfaces when a document is validated or executed against the schema instead — including when the SDL document itself is validated, which `document.validate(schema)` does. One exception: a non-repeatable directive repeated across a *definition and its extensions* — `type Foo @m { … } extend type Foo @m`, or the same across `schema` and `extend schema` — is checked by `GSchema.validate()`, because only the merged node shows the repeat at all; `DirectiveExclusivityRule` sees each node separately and so catches only `type Foo @m @m`. | Layering. All four rules exist — `DirectiveExistenceRule`, `DirectiveLocationValidityRule`, `DirectiveExclusivityRule`, `ArgumentExistenceRule` — but they live in the `execution` module, which depends on `language`, where the `GSchema` factory lives. Calling them from the factory would invert the module dependency. They also carry fluid's established single-quote wording (`Unknown directive '@onObject'.` against upstream's `Unknown directive "@onObject".`), which hundreds of fixtures pin, so re-homing them would mean re-wording them too. |
| **`extend input Foo @oneOf` is refused, and `@oneOf` is read *after* type extensions are merged.** fluid reports `Directive @oneOf must not be applied to an input object type extension.` and, because the merged type carries the directive, the `@oneOf` field errors alongside it. Upstream's `isOneOf: isOneOf(astNode)` reads the definition node alone: `input Foo { a: Int! b: Int } extend input Foo @oneOf` builds with `isOneOf === false` and `validateSchema` reports **nothing at all**. | §3.10.2 Type Validation says outright that "the `@oneOf` directive must not be provided by an Input Object type extension", so the prohibition is the specification's own rule and upstream simply does not implement it. Reading the merged type is what keeps that prohibition from being cosmetic: it means the forbidden spelling cannot *work*, where upstream silently accepts a `@oneOf` input object with two non-null fields that no value can satisfy. |
| **A required argument or input field is refused for *carrying* `@deprecated`, not for having a non-null `deprecationReason`** — likewise an implementation field deprecating an interface field that is not. Observable only when a document redefines `@deprecated` with a nullable `reason` and writes `@deprecated(reason: null)`: fluid honours the document's own definition and reports the rule, where upstream coerces the directive against the *built-in* `reason: String!` regardless and throws `Argument "@deprecated(reason:)" has invalid value: Expected value of non-null type "String!" not to be null.` while building the schema. For a bare `@deprecated` the two agree, because upstream's built-in `reason` defaults to `"No longer supported"`. | A document that redefines `@deprecated` has redefined it; validating its uses against a definition it replaced is upstream reading a directive it was told not to use. Gating on presence also keeps the rule independent of how `reason` happens to default, so it cannot be silently switched off by a redefinition that makes `reason` nullable. |
| **`ID` refuses an integral `Double` outside `Long`'s range.** Upstream answers `"1e+30"` for `1e30`. | `toLong()` saturates at `Long.MAX_VALUE`, which would silently produce a *different* identifier. Reaching upstream's answer needs a JavaScript number formatter — Kotlin spells the value `"1.0E30"` — and an identifier two systems spell differently is worse than one that is refused. |
| **Out-of-range numeric literals are syntax errors,** so `1e400` and `99999999999999999999` fail at parse time. Upstream keeps a numeric literal's text as a string and decides during coercion: it *rejects* the out-of-range `Int` there, but *accepts* `1e400` as a `Float` and coerces it to `Infinity`. | Structural. `GFloatValue` holds a Kotlin `Double` and checks `isFinite()` in its `init`; `GIntValue` holds an `Int`. Such a value cannot be represented in this AST at all, so it can never reach coercion — and emitting `Infinity` into a JSON response is not a behaviour worth reproducing. |
| **Upstream's `Expected value of type "X", but encountered error "…"; found: …` wrapper is ported in validation but not in execution.** The wrapper's case is a coercer that throws something other than a `GErrorException`: validation reports `Expected value of type "Throwing", but encountered error "coercer blew up"; found: 1.`, while execution hands the throwable to the `GExceptionHandler` and reports whatever `GError` that returns — nothing of the wrapper's shape. A value the coercer *rejects* rather than throws over is execution's own phrasing instead: `String value is not valid for argument 'arg' with type 'Int' (Int cannot represent non-integer value: "nope").` | Validation messages are compared against upstream's suite verbatim, so the wrapper is reproduced there. Execution must not wrap a throwable, or it would take it away from the consumer's handler. Its phrasing for a rejected value names the argument, variable or field the value was written for — which is more useful in a response — and changing it would break every consumer matching on it. |
| **Validation attaches a location to a coercer's error; upstream attaches none.** | Upstream rethrows a `GraphQLError` from a coercer as-is, so whether the client learns where the value was written depends on which kind of error the coercer happened to throw. An error whose location depends on who raised it is worse than one that always has it. Everything else about the error — including its `extensions` — is kept whole. |
| **With no `GExceptionHandler` configured the throwable escapes `execute()`.** fluid ships no default handler — the path is `exceptionHandler ?: throw exception` (`modules/execution/sources/execution/DefaultExecutorContext.kt:46`) — so a resolver, coercer or list-iteration throw propagates out of `GExecutor.execute` instead of becoming an execution error that nulls the position. `ListIterationFailureTests.testThrowingSequenceWithoutAHandlerEscapes` pins it: without a handler, `execute("{ throwingSequence }")` fails with the very exception the sequence threw. Upstream has no handler seam to delegate to and always converts. See [Exception Handling](#exception-handling). | Any default would be a guess at policy fluid cannot make for a caller: converting an arbitrary exception puts whatever its `message` says in front of the client, while converting it to a generic error hides an incident from the server's own reporting. Propagating leaves the choice with the one party that knows which it wants, and `GErrorException` already covers reporting a *deliberate* error with no handler installed at all. |
| **Sibling fields are never cancelled once an execution error has nullified the position enclosing them.** Two shapes, one cause. On a **serial mutation root**, `mutation { a b c }` with `a: String!` failing executes `a`, `b` and `c` where upstream executes only `a` — the response is identical (`{data: null, errors: [… path: ["a"]]}`), so the difference is visible *only in the side effects of `b` and `c`*. In a **list of non-null elements**, `[Obj!]` and `[Obj!]!` whose every element errors report 2 errors against upstream's 1, because upstream stops completing elements once the first has nullified the list; `[Obj]` reports 2 in both. Pinned by `ExecutingOperationsTests.testSerialRootFieldsKeepExecutingAfterANonNullSiblingErrors` and `NullPropagationTests.testNonNullElementErrorNullifiesTheWholeListAndReportsEachSibling`. | Not a specification question: *Errors and Non-Null Types* says the remaining fields "**may** be cancelled to avoid unnecessary work", so both answers conform and the tiebreaker rule does not apply. Completing them is the kinder default for the case that actually matters — a mutation, the one operation whose top-level fields are defined to perform side effects. A caller who wrote `mutation { chargeCard shipOrder }` is better served by both being attempted than by the second being silently skipped because the first's response value happened to be non-null; cancelling would make the side effects depend on a *nullability annotation* rather than on the mutation's own semantics. It also costs nothing in the list case beyond extra errors, which are more informative than fewer. Reversing this is a behavioural change to every list-of-non-null field's error output, so it needs to be a decision rather than a tidy-up. |
| **An unresolvable abstract type names the Kotlin class it could not match.** fluid reports `Cannot resolve abstract type 'Pet' for Kotlin type '<class>': <value>`; upstream reports `Abstract type "Pet" must resolve to an Object type at runtime for field "Wrapper.pet". Either the "Pet" type should provide a "resolveType" function or each possible type should provide an "isTypeOf" function.` The *shape* is identical — a field error at that field's position, nullifying outwards by the field's own nullability — and only the message text differs. Note that upstream's message is its **last resort**, not its primary route: `defaultTypeResolver` first reads a `__typename` property off the resolved value and only then scans `isTypeOf`, so the message appears solely when both have failed (verified against graphql@17.0.2). fluid now has a `__typename` route of its own — see the next row — so the message is likewise a last resort here too, reached only once a resolved `Map` carries no `"__typename"` entry and no possible type's `kotlinType` matches either. | Upstream's message names two hooks fluid does not have, so reproducing it would advise the reader to do something impossible. The Kotlin class that failed to match is the actionable detail on this platform: it is exactly what the caller has to bind to an object type. |
| **The default `__typename` route only reads a `Map`'s `"__typename"` entry, not an arbitrary property off any Kotlin value.** A resolved value that is itself a `Map` with a `"__typename": String` entry names its own concrete object type outright, taking precedence over `kotlinType`-based matching — the same precedence upstream's `defaultTypeResolver` gives its own `__typename` read over its `isTypeOf` fallback. A typed Kotlin object with no such entry — the common case, matched via `kotlinType` today — takes the existing route unchanged. Verified: SDL `interface Pet` with `Dog`/`Cat` implementing it, resolved value `mapOf("__typename" to "Dog", "name" to "Rex")` and no `kotlinType` registered anywhere → `{"pet":{"__typename":"Dog","name":"Rex"}}` with no errors, for both an interface and a union (`AbstractTypeResolutionTests`). | Kotlin has no structural equivalent of a duck-typed JS object's `__typename` property, so the JS behaviour needed a concrete Kotlin shape rather than a direct port. A `Map<String, Any?>` resolved value already stands in for a dynamic, untyped object elsewhere in this codebase's own tests, so reading a `"__typename"` entry off one is an extension of an existing shape rather than new public API surface — unlike the fuller `resolveType`/`isTypeOf` seam, which task #58 explicitly leaves out of scope. The `kotlinType`-based first-match ambiguity noted below is untouched by this and remains open. |
| **A non-null type cannot wrap another non-null type.** `GNonNullType(GNonNullType(stringType))` throws `IllegalArgumentException: Cannot create non-null type wrapping non-null type: String!`, mirroring the guard `GNonNullTypeRef` has always had. Upstream accepts `new GraphQLNonNull(new GraphQLNonNull(GraphQLString))` and prints `String!!`. | §3.12.3 Type Validation says "A Non-Null type must not wrap another Non-Null type", and the grammar already makes `String!!` a syntax error — so the only way to build one was through the public constructor, and a schema holding `String!!` has no correct interpretation downstream. Refusing at construction keeps the model and the grammar in agreement. This is an API behaviour break for any caller that was constructing one deliberately. |
| **`__DirectiveLocation` reports the twenty locations the specification lists.** graphql@17.0.2 reports twenty-one, adding `FRAGMENT_VARIABLE_DEFINITION` after `VARIABLE_DEFINITION`. | The Working Draft's Appendix D does not list it, and `GDirectiveLocation` has no such member either, so reporting it would advertise a location no directive could be applied at. This is the one place fluid deliberately follows the specification over upstream, so `AppendixDReferenceSchemaTests` asserts both the set and its size of 20 — a later pass "fixing" it toward upstream fails that test. |
| **A subscription operation is answered with a request error rather than executed.** | See [Deferred beyond 1.0](#deferred-beyond-10). |
| **Input-object fields are modelled as `GArgument`/`GArgumentDefinition`.** The specification and upstream call them fields. | Historical, and load-bearing across the AST, DSL and validation rules. Error messages still say "field", so the naming is visible only in the API. |
| **The parser always accepts fragment variable definitions** — `fragment f($a: Int) on Query { … }` — which no ratified specification has. Upstream parses them only behind `experimentalFragmentArguments: true` and rejects them by default. | A fragment is a variable-defining scope for the two rules that constrain a *declaration* — `VariableDefinitionNameExclusivityRule` and `VariableDefinitionTypeValidityRule` both read a fragment's own definitions — so there is nothing to gate at the parser: rejecting the syntax would mean removing support rather than hiding it behind a flag. The two *usage* rules do not yet honour those definitions; that gap is recorded under [Known differences not yet reconciled](#known-differences-not-yet-reconciled). |
| **A `Map` returned for a list field is refused rather than iterated.** fluid reports `Expected Iterable, but did not find one for field "Query.mapForList".` and nulls the field. Upstream iterates a JavaScript `Map` into its `[key, value]` entries and fails per entry instead — `String cannot represent value: ["a", "b"]` at path `['mapForList', 0]`, leaving the list as `[null]`. | A Kotlin `Map` is not an `Iterable`, and inventing a list of two-element entries from one would mean guessing at something no Kotlin resolver could sensibly have meant. Every other iterable shape — `Iterable`, `Sequence` and every array type, signed and unsigned — is recognised as a list, so the refusal is narrow. |
| **An abandoned traversal restores its `VisitorContext`,** on both the single-visitor and the parallel path: every node entered is left again when a visitor aborts or an exception unwinds the traversal. Upstream never unwinds its `TypeInfo` — returning `BREAK` two levels deep from `visitWithTypeInfo` leaves it reporting `parentType=Inner` after `visit()` has returned, permanently. | A `VisitorContext` here is genuinely reused: one validation context spans a whole document validation across every rule, and `contextualize(context)` hands a traversal a context the caller owns. Leaving it advanced would silently corrupt every later read of it, so the restore is the coordinator's job — `afterChildren` blocks are still dropped on abandonment, which keeps that contract and this one on separate channels. Upstream gets away with it because a `TypeInfo` is conventionally single-use per visit. |
| **Every validation walk that follows a fragment spread runs off an explicit work list, so a long fragment chain is validated instead of overflowing the stack.** Seven such functions used to recurse — in `MaxIntrospectionDepthRule`, `FragmentCycleDetectionRule`, `FragmentDefinitionUsageRule`, `SubscriptionRootFieldExclusivityRule`, `collectVariableRefs` (which backs both variable rules) and twice in `SelectionUnambiguityRule`. Upstream keeps the recursion and gives out earlier: measured against graphql@17.0.2, a 2,000-fragment chain of 73,811 characters makes `MaxIntrospectionDepthRule` on its own — and the whole `specifiedRules` set — throw `RangeError: Maximum call stack size exceeded`, where a 1,000-fragment chain still validates. This is fluid being safer than upstream rather than laxer. | A chain of N fragments each spreading the next has a *parse* nesting of 1, so `GDocument.parse` accepts it however long it is and the recursion was bounded by the thread stack rather than by anything the parser enforces. A `StackOverflowError` is an `Error`, so it escaped `GDocument.validate` past `collectingErrors` and past any `catch (e: Exception)` a server had wrapped the call in — a function documented to *return* violations instead killed the request. `ValidatorFragmentChainDepthTest` now drives these walks over chains up to 20,000 fragments long. Not all recursion is gone, deliberately: `SelectionUnambiguityRule`'s field-map comparison recurses per selection-set *level*, which the parser does bound, and input-object cycle reporting (`modules/language/sources/model/SchemaValidationInputObjectCycles.kt:139`) stays recursive because graphql-js's `reportCycleRecursive` overflows on the same input at the same order of magnitude — parity there, not a ceiling fluid has on its own. |

### Deliberately not shipped

- **General query depth, complexity, cost and alias limiting.** These are deployment policy, not specification rules — the right ceiling depends on the schema and on the traffic — and upstream does not ship them either. *Introspection* depth is the one exception, because upstream makes it one: `MaxIntrospectionDepthRule` is in the default set (see [Validating a document](#validating-a-document)). For everything else the answer is the public rule seam — implement `GValidationRule` and pass it to `document.validate(schema, rules)`. `GDocument.parse(source, maxTokens = …)` bounds document size; note the executor's `documentSource` overloads never pass `maxTokens`, so requests through `GExecutor` are uncapped, and parsing is recursive: cap untrusted input yourself.
- **`@defer` and `@stream`.** Correctly absent: neither directive is in the ratified specification or the current Working Draft, and upstream excludes both from `specifiedDirectives`. Upstream *does* ship four defer/stream rules in `specifiedRules` (`DeferStreamDirectiveOnRootFieldRule`, `DeferStreamDirectiveOnValidOperationsRule`, `DeferStreamDirectiveLabelRule`, `StreamDirectiveOnListFieldRule`); those have nothing to validate here.

### Known differences not yet reconciled

Measured against graphql-js 17.0.2 and not defended as decisions — these are open, and none is a behavioural difference a document's *validity* turns on. Reported here so the register above can be read as exhaustive.

- **`kotlinType`-based abstract type resolution takes the *first* accepting possible type rather than the most-derived one, silently.** fluid's `getPossibleTypes(...).firstOrNull { it.kotlinType?.isInstance(objectValue) }` (now tried after the `__typename`-on-`Map` route described in the divergences table above) stops at the first possible type whose `kotlinType` the value is an instance of, so with `open class Hound`/`class Pup : Hound` bound to `Dog`/`Puppy` a `Pup` resolves to whichever object type is declared first — no error either way, and no preference for the more specific binding. A most-derived match, or a refusal on ambiguity, would be better. Part of task #58, left open after its default-resolver half landed; the same task also covers upstream's two post-resolution guards that fluid has no equivalent of yet (`Abstract type "X" was resolved to a type "Y" that does not exist inside the schema.` and `Runtime Object type "Y" is not a possible type for "X".`), which only matter once a broader `resolveType`/`isTypeOf` seam exists for a resolved type name to be wrong in the first place.
- **`FieldSelectionExistenceRule` omits upstream's inline-fragment suggestion and words the error differently.** For `{ firstSearchResult { name } }` against `union SearchResult = Photo | Person`, fluid reports `Cannot select nonexistent field 'name' on type 'SearchResult'.` where upstream reports `Cannot query field "name" on type "SearchResult". Did you mean to use an inline fragment on "Photo" or "Person"?` The violation found is the same and at the same position; the suggestion clause and the verb differ. Belongs to §5.3.1 Field Selections rather than to §3.8 — this workflow only surfaced it through §3.8's Counter Example № 77, which `Sec5_3_1_FieldSelectionsTests.testRejectsFieldOnUnion` now pins.
- **`ArgumentExistenceRule` omits upstream's did-you-mean suggestion clause and words the error differently.** fluid reports `Unknown argument 'arg1' for field 'Query.field'.` where graphql@17.0.2 reports `Unknown argument "arg1" on field "Query.field". Did you mean "arg" or "arg2"?`, and for a directive fluid says `Unknown argument 'unless' for directive 'include'.` against upstream's `Unknown argument "unless" on directive "@include".` — fluid also omits the `@` sigil. The violation found and its position are the same; `Sec5_4_1_ArgumentNamesTests` pins both forms against Counter Examples № 139 and № 140.
- **An unexpected or invalid character is named differently.** fluid writes `Unexpected character ';'.` and, for a non-printable one, a lower-case `\uXXXX` escape — `Unexpected character U+000B.` — where graphql@17.0.2 writes `Unexpected character: ";".` and `Unexpected character: U+000B.`: the colon and the `U+XXXX` notation both differ. Two messages introduced by the `SourceCharacter` reconciliation *do* match upstream verbatim — `Invalid character within String: U+D83D.` for an unpaired surrogate inside a `String` or `BlockString`, and `Invalid character: U+DC00.` for one inside a `Comment` — so the wording gap is confined to the between-tokens position. The verdicts are identical throughout; only the text differs. Pinned by `SourceTextTests` and `PunctuatorTests`, which assert failure rather than message text wherever the wording diverges.
- **`FragmentCycleDetectionRule` reports cycles in a different order.** For a document whose cycles are reached through nested selection sets, fluid reports `FA`/`FA2` before `F1`/`FB` where upstream reports `F1`/`FB` first. The set of cycles found is identical; only the sequence differs.
- **`SubscriptionRootFieldExclusivityRule` merges two upstream errors into one, and attaches every offending field rather than the extra ones.** Where a subscription reaches an introspection field through a fragment, upstream reports two separate violations — `must select only one top level field` and `must not select an introspection top level field` — and fluid reports one message carrying both. The node sets differ the same way: for `subscription sub { newMessage newComment nm2: newComment }` fluid attaches locations 1:20, 1:31 and 1:42 where graphql@17.0.2 attaches only 1:31 and 1:42, because it lists the fields *beyond* the first rather than all of them. Counter Example № 119 shows the same split — fluid 2:50 and 2:77, upstream 2:77 alone. The violation found and its message are otherwise the same.
- **A uniqueness or exclusivity violation is one error listing every occurrence; upstream reports one error per occurrence after the first.** `query q { id } query q { id } query q { id }` draws one `The document must not contain multiple operations with the same name 'q'.` carrying 1:7, 2:7 and 3:7, where graphql@17.0.2's `UniqueOperationNamesRule` reports two `There can be only one operation named "q".` errors carrying (1:7, 2:7) and (1:7, 3:7). `AnonymousOperationExclusivityRule` differs the same way — one error with both locations against upstream's two. Every `…ExclusivityRule` in the tree follows this shape deliberately and consistently (see `docs/scout/execution/validation-rule-authoring.md`), so reconciling it is a change to the whole family rather than to one rule; the set of violations found is identical either way.
- **Validating a long fragment chain is far slower than upstream.** Measured at a 3,000-fragment chain under the default rule set: fluid ≈22.8 s against graphql-js ≈0.53 s. The cost is `SelectionUnambiguityRule`'s quadratic pair memoisation, which is upstream's algorithm too — fluid's constant factor is simply much worse. Validation completes rather than overflowing, which the work-list conversion above is what secured, so this is throughput and not a limit.
- **A fragment's own variable definitions are ignored by the two variable *usage* rules.** `query Q { ...f } fragment f($x: String) on Query { field(arg: $x) }` is invalid in fluid — `AllVariableUsesDefinedRule` reports `Variable '$x' is not defined.` — where graphql@17.0.2 with `experimentalFragmentArguments` reports nothing under its full rule set. `AllVariablesUsedRule` mirrors the gap from the other side: it never reports a fragment variable that nothing uses. Both rules enumerate an *operation's* definitions only (`collectVariableRefs` at `modules/execution/sources/validation/rules/VariableRefCollector.kt`), so the syntax the parser deliberately accepts cannot actually be used. This one **does** turn a document's validity around, unlike the rest of this list, which is why it is called out first: closing it means giving a fragment its own variable scope in both rules, the way upstream's experimental implementation does.
- **`AllVariableUsesDefinedRule` neither names the operation nor attaches it.** fluid reports `Variable '$x' is not defined.` carrying the `GVariableRef` alone, where graphql@17.0.2 reports `Variable "$x" is not defined by operation "Q".` carrying both the `Variable` and the `OperationDefinition`. `AllVariablesUsedRule` differs the same way — `Variable '$x' is defined but never used.` against upstream's `Variable "$x" is never used in operation "Q".` — and it attaches the variable definition's *name* node where upstream attaches the whole definition, so the caret sits one column to the right. The violation found and the operation it belongs to are identical in every case; only the message and node set differ.
- **A custom scalar of the same name resolved from two *different* schemas is its own subtype; upstream's is not.** `GType.isSubtypeOf` answers `true` because `GScalarType.equals` compares runtime class and name and every custom scalar is one `GCustomScalarType` class, whereas graphql-js's `isTypeSubTypeOf` answers `false` — its custom scalars are per-schema objects, so reference identity fails and the final abstract-type test rejects. Built-in scalars agree at `true` on both sides, for the unrelated reason recorded in the per-schema-instances row above. Unreachable from all three library call sites — interface-field validation, field completion and `VariablesInAllowedPositionRule` each resolve both operands from one schema — so only a caller reaching `GType.isSubtypeOf` directly across two schemas can observe it. Narrowing name equality to the five built-in scalar classes would match upstream exactly, but `equals`/`hashCode` are public and used as map and set keys throughout, so that is an API-semantics decision rather than a mechanical fix.

### Deferred beyond 1.0

Present upstream, intentionally not in 1.0:

- **Subscriptions.** The specification's *Subscribe* algorithm terminates at a source-stream abstraction that has to be carried over a transport, and choosing that transport is not a decision this library should own. 1.0 says so rather than implying support; the executor answers a subscription operation with the request error `Subscription operations are not yet supported.`
- **`getIntrospectionQuery`, `introspectionFromSchema`, `buildClientSchema`.** Introspection itself is fully implemented and executable — what is missing is the client-side round trip from an introspection *result* back to a `GSchema`.
- **A public `astFromValue`.** `GScalarType.valueToLiteral` covers the per-scalar step, but nothing public walks a wrapped type to turn an arbitrary Kotlin value into a literal.
- **`separateOperations`, `lexicographicSortSchema`, `stripIgnoredCharacters`, `findBreakingChanges`.** Tooling utilities with no bearing on serving a request.

## License

Apache License 2.0 — see [LICENSE](LICENSE) for details.
