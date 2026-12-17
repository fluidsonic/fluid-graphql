package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GSchemaDefinition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

// GraphQL Spec — Schema
// https://spec.graphql.org/draft/#sec-Schema
class SchemaDefinitionTests {

	// https://spec.graphql.org/draft/#sec-Root-Operation-Types.Default-Root-Operation-Type-Names
	@Test
	fun testSchemaWithQueryTypeOnly() {
		val schema = GSchema.parse("type Query { field: String }").valueOrThrow()
		assertNotNull(schema.queryType)
		assertEquals("Query", schema.queryType.name)
	}

	// https://spec.graphql.org/draft/#sec-Root-Operation-Types.Default-Root-Operation-Type-Names
	@Test
	fun testSchemaWithMutationType() {
		val schema = GSchema.parse(
			"""
			type Query { field: String }
			type Mutation { doSomething: String }
			""".trimIndent(),
		).valueOrThrow()
		assertNotNull(schema.mutationType)
		assertEquals("Mutation", schema.mutationType.name)
	}

	// https://spec.graphql.org/draft/#sec-Root-Operation-Types.Default-Root-Operation-Type-Names
	@Test
	fun testSchemaWithSubscriptionType() {
		val schema = GSchema.parse(
			"""
			type Query { field: String }
			type Subscription { onEvent: String }
			""".trimIndent(),
		).valueOrThrow()
		assertNotNull(schema.subscriptionType)
		assertEquals("Subscription", schema.subscriptionType.name)
	}

	@Test
	fun testSchemaWithoutMutationType() {
		val schema = GSchema.parse("type Query { field: String }").valueOrThrow()
		assertNull(schema.mutationType)
	}

	@Test
	fun testExplicitSchemaDefinition() {
		val schema = GSchema.parse(
			"""
			schema { query: MyQuery }
			type MyQuery { field: String }
			""".trimIndent(),
		).valueOrThrow()
		assertNotNull(schema.queryType)
		assertEquals("MyQuery", schema.queryType.name)
	}

	@Test
	fun testSchemaTypesContainUserType() {
		val schema = GSchema.parse(
			"""
			type Query { field: String }
			type Person { name: String }
			""".trimIndent(),
		).valueOrThrow()
		val personType = schema.resolveType("Person")
		assertNotNull(personType)
		assertEquals("Person", personType.name)
	}

	@Test
	fun testSchemaTypesContainBuiltinScalars() {
		val schema = GSchema.parse("type Query { b: Boolean, f: Float, i: ID, n: Int, s: String }").valueOrThrow()
		assertNotNull(schema.resolveType("Boolean"))
		assertNotNull(schema.resolveType("Int"))
		assertNotNull(schema.resolveType("String"))
		assertNotNull(schema.resolveType("Float"))
		assertNotNull(schema.resolveType("ID"))
	}

	// Normative in `sec-Scalars.Built-in-Scalars`: "if a built-in scalar type is not referenced anywhere in a schema …
	// then it must not be included". `String` is referred to here by the field, `Boolean` by the built-in
	// `@skip`/`@include` directives. Verified against graphql@17.0.2, whose type map for this document is exactly
	// `Query`, `String` and `Boolean` besides the introspection types.
	// https://spec.graphql.org/draft/#sec-Scalars.Built-in-Scalars
	@Test
	fun testSchemaTypesOmitUnreferencedBuiltinScalars() {
		val schema = GSchema.parse("type Query { field: String }").valueOrThrow()
		assertNotNull(schema.resolveType("Boolean"))
		assertNotNull(schema.resolveType("String"))
		assertNull(schema.resolveType("Float"))
		assertNull(schema.resolveType("ID"))
		assertNull(schema.resolveType("Int"))
	}

	// Example № 42's factory half — "the type `Mutation` is not the mutation root operation type" once a schema
	// definition is present and declares no mutation root. graphql@17.0.2 returns `undefined` for `getMutationType()`
	// on this document.
	// https://spec.graphql.org/draft/#sec-Root-Operation-Types.Default-Root-Operation-Type-Names
	@Test
	fun testTypeNamedMutationIsNotTheRootWhenTheSchemaDefinitionIsPresent() {
		val schema = GSchema.parse(
			"""
			schema { query: Query }
			type Query { latestVirus: Virus }
			type Virus { name: String, mutations: [Mutation] }
			type Mutation { name: String }
			""".trimIndent(),
		).valueOrThrow()

		assertEquals(actual = schema.queryType?.name, expected = "Query")
		assertNull(schema.mutationType, "a schema definition that declares no mutation root must not pick up `type Mutation`")
	}

	// The other direction, and the reason the block cannot simply be dropped: without a schema definition the very same
	// `type Mutation` *is* the mutation root. Upstream agrees (`mutationType=Mutation`).
	// https://spec.graphql.org/draft/#sec-Root-Operation-Types.Default-Root-Operation-Type-Names
	@Test
	fun testTypeNamedMutationIsTheRootWhenTheSchemaDefinitionIsOmitted() {
		val schema = GSchema.parse(
			"""
			type Query { latestVirus: Virus }
			type Virus { name: String, mutations: [Mutation] }
			type Mutation { name: String }
			""".trimIndent(),
		).valueOrThrow()

		assertEquals(actual = schema.queryType?.name, expected = "Query")
		assertEquals(actual = schema.mutationType?.name, expected = "Mutation")
	}

	// A deliberate divergence from graphql-js, pinned so it cannot drift silently. With no schema definition present, a
	// schema *extension* that declares a root operation type wins over the default type name: `MyQuery` is the query
	// root here even though a `type Query` exists. `buildASTSchema` applies the default-name assignment last whenever
	// the document has no schema-definition node, so upstream resolves `Query` instead and `printSchema` omits the
	// block. The specification is silent; honouring an explicit declaration over a naming convention is the reading
	// fluid keeps. See the why-comment on `rootTypeRef` in SchemaFactory.kt.
	// https://spec.graphql.org/draft/#sec-Root-Operation-Types.Default-Root-Operation-Type-Names
	@Test
	fun testSchemaExtensionOverridesTheDefaultRootTypeName() {
		val schema = GSchema.parse(
			"""
			extend schema { query: MyQuery }
			type MyQuery { a: Int }
			type Query { b: Int }
			""".trimIndent(),
		).valueOrThrow()

		assertEquals(actual = schema.queryType?.name, expected = "MyQuery")

		val subscriptionSchema = GSchema.parse(
			"""
			extend schema { subscription: Sub }
			type Query { a: Int }
			type Sub { b: Int }
			type Subscription { c: Int }
			""".trimIndent(),
		).valueOrThrow()

		assertEquals(actual = subscriptionSchema.subscriptionType?.name, expected = "Sub")
	}

	// §3's second permission is declined: a document may mix executable and type-system definitions, and fluid builds a
	// schema from it rather than refusing. graphql@17.0.2's `buildSchema`/`validateSDL` accept the same document.
	// https://spec.graphql.org/draft/#sec-Type-System
	@Test
	fun testTypeSystemDocumentContainingAnExecutableDefinitionStillBuilds() {
		val schema = GSchema.parse("type Query { a: Int } query Foo { a }").valueOrThrow()

		assertEquals(actual = schema.queryType?.name, expected = "Query")
	}

	// The `NamedType` on the right of a `RootOperationTypeDefinition` is a plain `Name`, so a type whose name happens to
	// be a type-system keyword is legal there. graphql@17.0.2 accepts the same input.
	// https://spec.graphql.org/draft/#RootOperationTypeDefinition
	@Test
	fun testRootOperationTypeMayNameATypeSpelledLikeAKeyword() {
		val document = GDocument.parse("schema { query: schema }").valueWithoutErrorsOrThrow()
		val definition = document.definitions.single() as GSchemaDefinition

		assertEquals(
			actual = definition.operationTypeDefinitions.map { it.operationType.name to it.type.name },
			expected = listOf("query" to "schema"),
		)
	}
}
