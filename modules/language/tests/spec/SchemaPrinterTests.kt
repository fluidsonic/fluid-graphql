package testing

import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.printSchema
import io.fluidsonic.graphql.printType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertTrue

/**
 * Pins [printSchema] and [printType] against graphql@17.0.2, whose `printSchema()` and `printType()`
 * produced every expectation in this file verbatim. Parity is the specification here, so an expectation
 * may only be changed by re-running upstream.
 */
class SchemaPrinterTests {

	@Test
	fun printSchema_matchesReferenceImplementation() {
		assertEquals(
			actual = printSchema(schemaOf(kitchenSinkSource)),
			expected = kitchenSinkExpectation,
		)
	}

	@Test
	fun printSchema_omitsSchemaBlockForDefaultRootTypeNames() {
		assertEquals(
			actual = printSchema(
				schemaOf(
					"""
					type Query { a: String }
					type Mutation { b: String }
					type Subscription { c: String }
					""",
				),
			),
			expected = """
				type Query {
				  a: String
				}

				type Mutation {
				  b: String
				}

				type Subscription {
				  c: String
				}
			""".trimIndent(),
		)
	}

	@Test
	fun printSchema_printsSchemaBlockForCustomRootTypeName() {
		assertEquals(
			actual = printSchema(
				schemaOf(
					"""
					schema { query: Root }
					type Root { a: String }
					""",
				),
			),
			expected = """
				schema {
				  query: Root
				}

				type Root {
				  a: String
				}
			""".trimIndent(),
		)
	}

	// A description written on the schema survives printing, which is §3.2's "descriptions … are preserved".
	// https://spec.graphql.org/draft/#sec-Type-System-Descriptions
	@Test
	fun printSchema_printsSchemaBlockForSchemaDescription() {
		assertEquals(
			actual = printSchema(
				schemaOf(
					"""
					"The whole schema."
					schema { query: Query }
					type Query { a: String }
					""",
				),
			),
			expected = """
				${tripleQuote}The whole schema.$tripleQuote
				schema {
				  query: Query
				}

				type Query {
				  a: String
				}
			""".trimIndent(),
		)
	}

	// "When representing a GraphQL schema using the type system definition language, all built-in scalars must be
	// omitted for brevity."
	// https://spec.graphql.org/draft/#sec-Scalars.Built-in-Scalars
	@Test
	fun printSchema_omitsBuiltinScalarsByName() {
		val schema = schemaOf("type Query { text: String, count: Int, id: ID! }")
		val otherSchema = schemaOf("type Query { text: String }")

		// Step 27 gave every schema its own built-in scalar instances, so nothing can be filtered by identity.
		assertNotSame(
			actual = schema.resolveType("String"),
			illegal = otherSchema.resolveType("String"),
		)

		assertEquals(
			actual = printSchema(schema),
			expected = """
				type Query {
				  text: String
				  count: Int
				  id: ID!
				}
			""".trimIndent(),
		)
	}

	@Test
	fun printSchema_omitsIntrospectionTypesAndSpecifiedDirectiveDefinitions() {
		val schema = schemaOf("type Query { a: String }")
		val printed = printSchema(schema)

		assertTrue(schema.types.any { it.name == "__Schema" }, "the schema under test must contain the introspection types")
		assertTrue(schema.directiveDefinitions.any { it.name == "skip" }, "the schema under test must contain the specified directives")
		assertFalse(printed.contains("__"), "must not print an introspection type:\n$printed")
		assertFalse(printed.contains("directive @"), "must not print a specified directive definition:\n$printed")

		assertEquals(
			actual = printed,
			expected = """
				type Query {
				  a: String
				}
			""".trimIndent(),
		)
	}

	// A deliberate divergence from graphql-js, pinned so it cannot drift silently. fluid asks whether *any* named type
	// uses a default root type name; graphql-js counts only object types, so `type Query { a: Int } scalar Mutation`
	// omits the block upstream and keeps it here. Upstream's omission provably fails to round-trip: re-parsing the
	// printed SDL would read `scalar Mutation` as the mutation root and report it as a non-object root type. The
	// section's letter says "any other type", not "any other object type", so the narrowing is not ported. Verified for
	// scalar, interface, input, enum and union, and for a default-named `Subscription` as well as `Mutation`.
	// https://spec.graphql.org/draft/#sec-Root-Operation-Types.Default-Root-Operation-Type-Names
	@Test
	fun printSchema_keepsSchemaBlockWhenANonObjectTypeUsesADefaultRootTypeName() {
		assertEquals(
			actual = printSchema(schemaOf("type Query { a: Int } scalar Mutation")),
			expected = """
				schema {
				  query: Query
				}

				type Query {
				  a: Int
				}

				scalar Mutation
			""".trimIndent(),
		)

		assertEquals(
			actual = printSchema(schemaOf("type Query { a: Int } scalar Subscription")),
			expected = """
				schema {
				  query: Query
				}

				type Query {
				  a: Int
				}

				scalar Subscription
			""".trimIndent(),
		)

		// Every other non-object kind blocks omission the same way.
		for (definition in listOf("interface Mutation { a: Int }", "input Mutation { a: Int }", "enum Mutation { A }", "union Mutation = Query")) {
			assertTrue(
				printSchema(schemaOf("type Query { a: Int } $definition")).startsWith("schema {"),
				"expected `$definition` to block omission of the schema definition",
			)
		}
	}

	// The schema definition may only be omitted when each root operation type uses its default name *and* no other
	// type uses any default root type name. This is the specification's own Example 42: `Mutation` is an ordinary
	// type here, so dropping the block would make a re-parse presume it to be the mutation root.
	// https://spec.graphql.org/draft/#sec-Root-Operation-Types.Default-Root-Operation-Type-Names
	@Test
	fun printSchema_printsSchemaBlockWhenANonRootTypeUsesADefaultRootTypeName() {
		assertEquals(
			actual = printSchema(
				schemaOf(
					"""
					schema { query: Query }
					type Query { latestVirus: Virus }
					type Virus { name: String, mutations: [Mutation] }
					type Mutation { name: String }
					""",
				),
			),
			expected = """
				schema {
				  query: Query
				}

				type Query {
				  latestVirus: Virus
				}

				type Virus {
				  name: String
				  mutations: [Mutation]
				}

				type Mutation {
				  name: String
				}
			""".trimIndent(),
		)
	}

	@Test
	fun printSchema_printsBareDeprecatedForTheDefaultReason() {
		assertEquals(
			actual = printSchema(schemaOf("""type Query { a: String @deprecated(reason: "No longer supported") }""")),
			expected = """
				type Query {
				  a: String @deprecated
				}
			""".trimIndent(),
		)
	}

	@Test
	fun printSchema_printsMergedTypeExtensions() {
		assertEquals(
			actual = printSchema(
				schemaOf(
					"""
					type Query { a: String }
					extend type Query { b: Int }
					""",
				),
			),
			expected = """
				type Query {
				  a: String
				  b: Int
				}
			""".trimIndent(),
		)
	}

	@Test
	fun printType_printsSingleTypeDefinition() {
		val schema = schemaOf(kitchenSinkSource)

		assertEquals(
			actual = printType(schema.resolveType("Droid")!!),
			expected = """
				type Droid implements Character {
				  id: ID!
				  name: String
				  primaryFunction: String @deprecated(reason: "Droids are people too")
				  model: String @deprecated
				}
			""".trimIndent(),
		)
	}

	@Test
	fun toString_delegatesToPrintSchema() {
		val schema = schemaOf(kitchenSinkSource)

		assertEquals(
			actual = schema.toString(),
			expected = printSchema(schema, indent = "\t"),
		)

		assertTrue(schema.toString().contains("\n\tid: ID!"), "GSchema.toString() must indent with tabs")
	}

	// A directive definition carries a `DirectivesConst?` slot of its own, and `printSchema` filters what it applies
	// exactly as it does everywhere else: `@deprecated` survives, every other applied directive is dropped.
	// https://spec.graphql.org/draft/#DirectiveDefinition
	@Test
	fun printSchema_printsDeprecatedOnDirectiveDefinition() {
		assertEquals(
			actual = printSchema(
				schemaOf(
					"""
					type Query { a: String }
					directive @marker on DIRECTIVE_DEFINITION
					directive @plain @marker on FIELD
					directive @gone @deprecated on FIELD
					directive @goneWithReason(x: Int) @deprecated(reason: "Use @gone") repeatable on FIELD
					""",
				),
			),
			expected = """
				directive @marker on DIRECTIVE_DEFINITION

				directive @plain on FIELD

				directive @gone @deprecated on FIELD

				directive @goneWithReason(x: Int) @deprecated(reason: "Use @gone") repeatable on FIELD

				type Query {
				  a: String
				}
			""".trimIndent(),
		)
	}

	// "When representing a GraphQL schema using the type system definition language, all built-in directives may be
	// omitted for brevity." Asserted directly rather than as a side effect of an unrelated expected-output block, so
	// `SchemaPrinter.specifiedDirectiveNames` is pinned on its own.
	// https://spec.graphql.org/draft/#sec-Type-System.Directives.Built-in-Directives
	@Test
	fun printSchema_omitsEveryBuiltInDirectiveDefinition() {
		val printed = printSchema(schemaOf("type Query { a: String }"))

		for (name in listOf("skip", "include", "deprecated", "specifiedBy", "oneOf")) {
			assertFalse(printed.contains("directive @$name"), "expected `directive @$name` to be omitted, printed:\n$printed")
		}
	}

	private fun schemaOf(source: String) = GSchema.parse(source).valueOrThrow()
}

/** Lets the fixtures below contain GraphQL block strings, which a Kotlin raw string cannot spell directly. */
private const val tripleQuote = "\"\"\""

private val kitchenSinkSource = """
	directive @key(fields: String!) repeatable on OBJECT | INTERFACE | FIELD_DEFINITION | SCALAR | ENUM_VALUE | INPUT_OBJECT

	"A custom directive with a description."
	directive @auth(role: Role! = ADMIN) on OBJECT | FIELD_DEFINITION

	"The scalar for dates."
	scalar DateTime @specifiedBy(url: "https://example.com/datetime")

	scalar Plain @key(fields: "nope")

	$tripleQuote
	An episode.

	It spans multiple lines.
	$tripleQuote
	enum Episode {
		"The first one."
		NEWHOPE
		EMPIRE @deprecated
		JEDI @deprecated(reason: "Not canon")
	}

	enum Role {
		ADMIN
		USER @key(fields: "x")
	}

	"A character."
	interface Character @key(fields: "id") {
		id: ID!
		name: String
	}

	type Human implements Character @key(fields: "id") @auth {
		id: ID!
		name: String
		height(unit: Unit = METER): Float
		obsolete: String @deprecated @key(fields: "id")
	}

	type Droid implements Character {
		id: ID!
		name: String
		primaryFunction: String @deprecated(reason: "Droids are people too")
	}

	enum Unit {
		METER
		FOOT
	}

	extend type Droid @key(fields: "id") {
		model: String @deprecated
	}

	union SearchResult = Human | Droid

	"A filter."
	input SearchFilter @oneOf {
		"By name."
		byName: String
		byId: ID @deprecated
	}

	input Paging @key(fields: "first") {
		first: Int = 10
		after: String @deprecated(reason: "Use cursor")
	}

	"The root query."
	type Query @auth {
		hero(
			"Which episode."
			episode: Episode = NEWHOPE
			legacy: Boolean @deprecated
			old: Int @deprecated(reason: "use new")
		): Character
		search(filter: SearchFilter, paging: Paging): [SearchResult!]!
		when: DateTime
		plain: Plain
		legacyField: String @deprecated
		tagged: String @key(fields: "id")
	}
""".trimIndent()

private val kitchenSinkExpectation = """
	directive @key(fields: String!) repeatable on OBJECT | INTERFACE | FIELD_DEFINITION | SCALAR | ENUM_VALUE | INPUT_OBJECT

	${tripleQuote}A custom directive with a description.$tripleQuote
	directive @auth(role: Role! = ADMIN) on OBJECT | FIELD_DEFINITION

	${tripleQuote}The scalar for dates.$tripleQuote
	scalar DateTime @specifiedBy(url: "https://example.com/datetime")

	scalar Plain

	$tripleQuote
	An episode.

	It spans multiple lines.
	$tripleQuote
	enum Episode {
	  ${tripleQuote}The first one.$tripleQuote
	  NEWHOPE
	  EMPIRE @deprecated
	  JEDI @deprecated(reason: "Not canon")
	}

	enum Role {
	  ADMIN
	  USER
	}

	${tripleQuote}A character.$tripleQuote
	interface Character {
	  id: ID!
	  name: String
	}

	type Human implements Character {
	  id: ID!
	  name: String
	  height(unit: Unit = METER): Float
	  obsolete: String @deprecated
	}

	type Droid implements Character {
	  id: ID!
	  name: String
	  primaryFunction: String @deprecated(reason: "Droids are people too")
	  model: String @deprecated
	}

	enum Unit {
	  METER
	  FOOT
	}

	union SearchResult = Human | Droid

	${tripleQuote}A filter.$tripleQuote
	input SearchFilter @oneOf {
	  ${tripleQuote}By name.$tripleQuote
	  byName: String
	  byId: ID @deprecated
	}

	input Paging {
	  first: Int = 10
	  after: String @deprecated(reason: "Use cursor")
	}

	${tripleQuote}The root query.$tripleQuote
	type Query {
	  hero(
	    ${tripleQuote}Which episode.$tripleQuote
	    episode: Episode = NEWHOPE
	    legacy: Boolean @deprecated
	    old: Int @deprecated(reason: "use new")
	  ): Character
	  search(filter: SearchFilter, paging: Paging): [SearchResult!]!
	  when: DateTime
	  plain: Plain
	  legacyField: String @deprecated
	  tagged: String
	}
""".trimIndent()
