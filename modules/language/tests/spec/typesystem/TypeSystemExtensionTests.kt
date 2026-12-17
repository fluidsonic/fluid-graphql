package testing

import io.fluidsonic.graphql.GCustomScalarType
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GEnumType
import io.fluidsonic.graphql.GErrorException
import io.fluidsonic.graphql.GInputObjectType
import io.fluidsonic.graphql.GInterfaceType
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GUnionType
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull

// GraphQL Spec — Type System Extensions
// https://spec.graphql.org/draft/#sec-Type-System-Extensions
// https://spec.graphql.org/draft/#sec-Type-Extensions
class TypeSystemExtensionTests {

	// Example № 64.
	// https://spec.graphql.org/draft/#sec-Object-Extensions
	@Test
	fun testObjectTypeExtensionAddsFields() {
		val schema = GSchema.parse(
			"""
			type Query { a: Int }
			extend type Query { b: String }
			""".trimIndent(),
		).valueOrThrow()
		val queryType = schema.queryType
		assertNotNull(queryType)

		assertEquals(
			actual = queryType.fieldDefinitions.map { it.name },
			expected = listOf("a", "b"),
			message = "An object type extension must append its fields to the extended type.",
		)
	}

	// Example № 65.
	// https://spec.graphql.org/draft/#sec-Object-Extensions
	@Test
	fun testObjectTypeExtensionAddsDirectivesAndKeepsInterfaces() {
		val schema = GSchema.parse(
			"""
			interface One { x: Int }
			interface Two { y: Int }
			type Query implements One { x: Int }
			extend type Query implements Two @onType { y: Int }
			""".trimIndent(),
		).valueOrThrow()
		val queryType = schema.queryType
		assertNotNull(queryType)

		assertEquals(
			actual = queryType.interfaces.map { it.name },
			expected = listOf("One", "Two"),
			message = "An object type extension must add to the interfaces of the extended type without dropping the original ones.",
		)
		assertEquals(
			actual = queryType.directives.map { it.name },
			expected = listOf("onType"),
			message = "An object type extension must contribute its directives to the extended type.",
		)
	}

	@Test
	fun testObjectTypeExtensionAffectsPossibleTypes() {
		val schema = GSchema.parse(
			"""
			interface Animal { name: String }
			type Dog { name: String }
			extend type Dog implements Animal
			type Query { dog: Dog }
			""".trimIndent(),
		).valueOrThrow()
		val animalType = schema.resolveType("Animal")
		assertIs<GInterfaceType>(animalType)

		assertEquals(
			actual = schema.getPossibleTypes(animalType).map { it.name },
			expected = listOf("Dog"),
			message = "Interface membership must be computed from the merged types, not from the unmerged ones.",
		)
	}

	// https://spec.graphql.org/draft/#sec-Interface-Extensions
	@Test
	fun testInterfaceTypeExtensionAddsFieldsAndInterfaces() {
		val schema = GSchema.parse(
			"""
			interface Two { y: Int }
			interface Bar { x: Int }
			extend interface Bar implements Two { y: Int }
			type Query { bar: Bar }
			""".trimIndent(),
		).valueOrThrow()
		val barType = schema.resolveType("Bar")
		assertIs<GInterfaceType>(barType)

		assertEquals(
			actual = barType.fieldDefinitions.map { it.name },
			expected = listOf("x", "y"),
			message = "An interface type extension must append its fields to the extended interface.",
		)
		assertEquals(
			actual = barType.interfaces.map { it.name },
			expected = listOf("Two"),
			message = "An interface type extension must contribute its implemented interfaces to the extended interface.",
		)
	}

	// Example № 74, verbatim: an interface extension "along with the types which implement it". The valid-schema half
	// is the point — it is what makes §3.7.6 clause 4's parenthetical "which may be due to Object type extension"
	// true. graphql@17.0.2 reports no errors for this schema either.
	// https://spec.graphql.org/draft/#sec-Interface-Extensions
	// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
	@Test
	fun testExample74InterfaceExtensionAndItsImplementorExtensions() {
		val schema = GSchema.parse(
			"""
			type Query { e: NamedEntity }
			interface NamedEntity { name: String }
			type Person implements NamedEntity { name: String }
			type Business implements NamedEntity { name: String }
			extend interface NamedEntity { nickname: String }
			extend type Person { nickname: String }
			extend type Business { nickname: String }
			""".trimIndent(),
		).valueOrThrow()

		assertEquals(actual = schema.validate(), expected = emptyList())

		val namedEntity = schema.resolveType("NamedEntity")
		assertIs<GInterfaceType>(namedEntity)

		assertEquals(actual = namedEntity.fieldDefinitions.map { it.name }, expected = listOf("name", "nickname"))
	}

	// https://spec.graphql.org/draft/#sec-Union-Extensions
	@Test
	fun testUnionTypeExtensionAddsPossibleTypes() {
		val schema = GSchema.parse(
			"""
			type Story { id: ID }
			type Photo { id: ID }
			union Feed = Story
			extend union Feed @onUnion = Photo
			type Query { feed: Feed }
			""".trimIndent(),
		).valueOrThrow()
		val feedType = schema.resolveType("Feed")
		assertIs<GUnionType>(feedType)

		assertEquals(
			actual = feedType.possibleTypes.map { it.name },
			expected = listOf("Story", "Photo"),
			message = "A union type extension must append its member types to the extended union.",
		)
		assertEquals(
			actual = feedType.directives.map { it.name },
			expected = listOf("onUnion"),
			message = "A union type extension must contribute its directives to the extended union.",
		)
	}

	// https://spec.graphql.org/draft/#sec-Enum-Extensions
	@Test
	fun testEnumTypeExtensionAddsValues() {
		val schema = GSchema.parse(
			"""
			enum Site { DESKTOP }
			extend enum Site @onEnum { VR }
			type Query { site: Site }
			""".trimIndent(),
		).valueOrThrow()
		val siteType = schema.resolveType("Site")
		assertIs<GEnumType>(siteType)

		assertEquals(
			actual = siteType.values.map { it.name },
			expected = listOf("DESKTOP", "VR"),
			message = "An enum type extension must append its values to the extended enum.",
		)
		assertEquals(
			actual = siteType.directives.map { it.name },
			expected = listOf("onEnum"),
			message = "An enum type extension must contribute its directives to the extended enum.",
		)
	}

	// https://spec.graphql.org/draft/#sec-Input-Object-Extensions
	@Test
	fun testInputObjectTypeExtensionAddsFields() {
		val schema = GSchema.parse(
			"""
			input InputType { key: String! }
			extend input InputType @onInputObject { other: Float }
			type Query { field(input: InputType): String }
			""".trimIndent(),
		).valueOrThrow()
		val inputType = schema.resolveType("InputType")
		assertIs<GInputObjectType>(inputType)

		assertEquals(
			actual = inputType.argumentDefinitions.map { it.name },
			expected = listOf("key", "other"),
			message = "An input object type extension must append its fields to the extended input object.",
		)
		assertEquals(
			actual = inputType.directives.map { it.name },
			expected = listOf("onInputObject"),
			message = "An input object type extension must contribute its directives to the extended input object.",
		)
	}

	@Test
	fun testScalarTypeExtensionAddsDirectives() {
		val schema = GSchema.parse(
			"""
			scalar CustomScalar
			extend scalar CustomScalar @onScalar
			type Query { value: CustomScalar }
			""".trimIndent(),
		).valueOrThrow()
		val scalarType = schema.resolveType("CustomScalar")
		assertIs<GCustomScalarType>(scalarType)

		assertEquals(
			actual = scalarType.directives.map { it.name },
			expected = listOf("onScalar"),
			message = "A scalar type extension must contribute its directives to the extended scalar.",
		)
	}

	// The `ScalarTypeExtension` production's `DirectivesConst` is not optional: there is nothing else a scalar extension
	// could contribute. Without it the parser reads on and rejects the next definition's keyword.
	// https://spec.graphql.org/draft/#sec-Scalar-Extensions
	// https://spec.graphql.org/draft/#ScalarTypeExtension
	@Test
	fun testScalarTypeExtensionRequiresAtLeastOneDirective() {
		assertEquals(
			actual = GSchema.parse("scalar Foo extend scalar Foo type Query { f: Foo }").errors.map { it.message },
			expected = listOf("""Syntax Error: Unexpected Name "type"."""),
		)
	}

	// The Note on `SchemaExtension`: a directives-only extension must not consume a following `{`, so the brace opens
	// the next definition instead. The refusing half is
	// `AstSchemaParsingErrorsTests.testRejectsSchemaExtensionWithDirectivesFollowedByABrace`.
	// https://spec.graphql.org/draft/#sec-Schema-Extension
	@Test
	fun testDirectivesOnlySchemaExtensionDoesNotConsumeAFollowingBrace() {
		val document = GDocument.parse("extend schema @foo\nquery { a }").valueOrThrow()

		assertEquals(
			actual = document.definitions.map { it::class.simpleName },
			expected = listOf("GSchemaExtension", "GOperationDefinition"),
		)
	}

	// https://spec.graphql.org/draft/#sec-Schema-Extension
	@Test
	fun testSchemaExtensionAddsRootType() {
		val schema = GSchema.parse(
			"""
			schema { query: QueryType }
			type QueryType { a: Int }
			type SubscriptionType { b: Int }
			extend schema { subscription: SubscriptionType }
			""".trimIndent(),
		).valueOrThrow()

		assertEquals(
			actual = schema.subscriptionType?.name,
			expected = "SubscriptionType",
			message = "A schema extension must contribute its operation types to the schema definition.",
		)
		assertEquals(
			actual = schema.queryType?.name,
			expected = "QueryType",
			message = "A schema extension must not drop the operation types of the schema definition.",
		)
	}

	// `sec-Schema-Extension.Schema-Validation` says "The Schema must already be defined", which is satisfied here
	// rather than contradicted: a document always has a schema, whether written as a `schema` block or left implicit,
	// so there is a definition for the extension to extend — §3.3.1.1's default root type names always define one, which
	// makes the requirement vacuous for SDL. Verified against graphql@17.0.2, whose `buildSchema` of this exact document
	// reports no error and answers `Q` for the query type, and whose `validateSDL`/`validateSchema` report nothing.
	// https://spec.graphql.org/draft/#sec-Schema-Extension.Schema-Validation
	@Test
	fun testSchemaExtensionWithoutSchemaDefinition() {
		val schema = GSchema.parse(
			"""
			type Q { a: Int }
			extend schema { query: Q }
			""".trimIndent(),
		).valueOrThrow()

		assertEquals(
			actual = schema.queryType?.name,
			expected = "Q",
			message = "A schema extension applies to the implicit schema definition when the document writes none.",
		)
	}

	@Test
	fun testTwoExtensionsOfSameTypeBothApply() {
		val schema = GSchema.parse(
			"""
			type Query { a: Int }
			extend type Query { b: String }
			extend type Query @onType { c: Boolean }
			""".trimIndent(),
		).valueOrThrow()
		val queryType = schema.queryType
		assertNotNull(queryType)

		assertEquals(
			actual = queryType.fieldDefinitions.map { it.name },
			expected = listOf("a", "b", "c"),
			message = "Two extensions of the same type must both apply, in document order.",
		)
	}

	// Not a requirement of the extensions section — the specification forbids the collision outright, and so does
	// fluid: `schema.validate()` reports `Field "Query.a" can only be defined once.` for this very input (see
	// `SchemaValidationMemberUniquenessTests`). Construction and validation are separate steps here, so `valueOrThrow()`
	// hands back the merged value despite the accumulated errors. What follows therefore describes the shape that
	// error recovery leaves behind, so that the recovered schema stays predictable, not a conformance claim.
	@Test
	fun testExtensionReplacesCollidingFieldInPlace() {
		// The input is an invalid schema: `a` is defined twice, which `validate()` rejects.
		val schema = GSchema.parse(
			"""
			type Query { a: Int b: Boolean }
			extend type Query { a: String }
			""".trimIndent(),
		).valueOrThrow()
		val queryType = schema.queryType
		assertNotNull(queryType)

		assertEquals(
			actual = queryType.fieldDefinitions.map { it.name },
			expected = listOf("a", "b"),
			message = "Error recovery replaces a colliding field in place rather than appending it, keeping its original position.",
		)
		assertEquals(
			actual = queryType.fieldDefinition("a")?.type?.toString(),
			expected = "String",
			message = "Error recovery keeps the extension's field definition on a name collision.",
		)
	}

	// An extension with nothing to extend is refused by the factory rather than dropped, matching graphql-js's
	// `buildSchema`; see SchemaTypeExtensionTargetTests for the message of each kind.
	@Test
	fun testExtensionOfUndefinedTypeIsRefused() {
		val document = GDocument.parse(
			"""
			type Query { a: Int }
			extend type Undefined { b: String }
			extend enum UndefinedEnum { VALUE }
			extend union UndefinedUnion = Query
			extend input UndefinedInput { b: String }
			extend interface UndefinedInterface { b: String }
			extend scalar UndefinedScalar @onScalar
			""".trimIndent(),
		).valueOrThrow()

		val exception = assertFailsWith<GErrorException> { GSchema(document) }

		assertEquals(
			actual = exception.errors.map { it.message },
			expected = listOf(
				"Cannot extend type \"Undefined\" because it is not defined.",
				"Cannot extend type \"UndefinedEnum\" because it is not defined.",
				"Cannot extend type \"UndefinedUnion\" because it is not defined.",
				"Cannot extend type \"UndefinedInput\" because it is not defined.",
				"Cannot extend type \"UndefinedInterface\" because it is not defined.",
				"Cannot extend type \"UndefinedScalar\" because it is not defined.",
			),
			message = "Extending an undefined type must be refused, once per written extension.",
		)
	}

	// A built-in scalar is not among the document's definitions, so extending one is reported as undefined —
	// exactly the message upstream produces, and for the same reason.
	@Test
	fun testExtensionOfBuiltinScalarIsRefused() {
		val document = GDocument.parse(
			"""
			type Query { a: Int }
			extend scalar Int @onScalar
			""".trimIndent(),
		).valueOrThrow()

		val exception = assertFailsWith<GErrorException> { GSchema(document) }

		assertEquals(
			actual = exception.errors.map { it.message },
			expected = listOf("Cannot extend type \"Int\" because it is not defined."),
			message = "Extending a built-in scalar must be refused.",
		)
	}

	@Test
	fun testToStringShowsMergedResult() {
		val schema = GSchema.parse(
			"""
			type Query { a: Int }
			extend type Query { b: String }
			""".trimIndent(),
		).valueOrThrow()

		assertEquals(
			actual = schema.toString(),
			expected = "type Query {\n\ta: Int\n\tb: String\n}",
			message = "GSchema.toString() must print the merged type, not the base type plus an extension block.",
		)
	}

	// A `TypeSystemExtensionDocument` — a document of nothing but extensions — must parse.
	// https://spec.graphql.org/draft/#TypeSystemExtensionDocument
	@Test
	fun testDocumentOfOnlyTypeSystemExtensionsParses() {
		val document = GDocument.parse("extend schema @foo extend type Q @bar").valueWithoutErrorsOrThrow()

		assertEquals(
			actual = document.definitions.map { it::class.simpleName },
			expected = listOf("GSchemaExtension", "GObjectTypeExtension"),
			message = "A TypeSystemExtensionDocument — a document of nothing but extensions — must parse.",
		)
	}

	// `TypeSystemDefinitionOrExtension` is simply the union of the two alternatives, so a document may interleave them
	// freely — including writing an extension *before* the definition it extends. graphql@17.0.2's `buildSchema` accepts
	// the same input and orders the fields `a` then `b` exactly as here.
	// https://spec.graphql.org/draft/#TypeSystemDefinitionOrExtension
	@Test
	fun testDocumentInterleavesTypeSystemDefinitionsAndExtensions() {
		val schema = GSchema.parse(
			"""
			extend type Q { b: Int }
			type Q { a: Int }
			extend schema { query: Q }
			""".trimIndent(),
		).valueWithoutErrorsOrThrow()

		assertEquals(actual = schema.queryType?.name, expected = "Q")
		assertEquals(actual = schema.queryType?.fieldDefinitions?.map { it.name }, expected = listOf("a", "b"))
	}

	// Alternative 2 of `ObjectTypeExtension` — directives only, no `ImplementsInterfaces` and no `FieldsDefinition`.
	// https://spec.graphql.org/draft/#ObjectTypeExtension
	@Test
	fun testAcceptsDirectivesOnlyObjectTypeExtension() {
		val schema = GSchema.parse("type Query { a: Int } extend type Query @onType").valueWithoutErrorsOrThrow()

		assertEquals(actual = schema.queryType?.directives?.map { it.name }, expected = listOf("onType"))
	}

	// Alternative 3 of `InterfaceTypeExtension` — `ImplementsInterfaces` only.
	// https://spec.graphql.org/draft/#InterfaceTypeExtension
	@Test
	fun testAcceptsImplementsOnlyInterfaceTypeExtension() {
		val schema = GSchema.parse(
			"interface J { j: Int } interface I { a: Int } extend interface I implements J type Query { i: I }",
		).valueWithoutErrorsOrThrow()

		val interfaceType = schema.resolveType("I")
		assertIs<GInterfaceType>(interfaceType)
		assertEquals(actual = interfaceType.interfaces.map { it.name }, expected = listOf("J"))
	}

	// Alternative 2 of `InterfaceTypeExtension` — directives only.
	// https://spec.graphql.org/draft/#InterfaceTypeExtension
	@Test
	fun testAcceptsDirectivesOnlyInterfaceTypeExtension() {
		val schema = GSchema.parse(
			"interface I { a: Int } extend interface I @onInterface type Query { i: I }",
		).valueWithoutErrorsOrThrow()

		val interfaceType = schema.resolveType("I")
		assertIs<GInterfaceType>(interfaceType)
		assertEquals(actual = interfaceType.directives.map { it.name }, expected = listOf("onInterface"))
	}

	// Alternative 1 of `UnionTypeExtension` — directives only, members untouched.
	// https://spec.graphql.org/draft/#UnionTypeExtension
	@Test
	fun testAcceptsDirectivesOnlyUnionTypeExtension() {
		val schema = GSchema.parse(
			"type Story { id: ID } union Feed = Story extend union Feed @onUnion type Query { feed: Feed }",
		).valueWithoutErrorsOrThrow()

		val unionType = schema.resolveType("Feed")
		assertIs<GUnionType>(unionType)
		assertEquals(actual = unionType.directives.map { it.name }, expected = listOf("onUnion"))
		assertEquals(actual = unionType.possibleTypes.map { it.name }, expected = listOf("Story"))
	}

	// Alternative 2 of `UnionTypeExtension` — members only, no directives.
	// https://spec.graphql.org/draft/#UnionTypeExtension
	@Test
	fun testAcceptsMembersOnlyUnionTypeExtension() {
		val schema = GSchema.parse(
			"type Story { id: ID } type Photo { id: ID } union Feed = Story extend union Feed = Photo " +
				"type Query { feed: Feed }",
		).valueWithoutErrorsOrThrow()

		val unionType = schema.resolveType("Feed")
		assertIs<GUnionType>(unionType)
		assertEquals(actual = unionType.directives.map { it.name }, expected = emptyList())
		assertEquals(actual = unionType.possibleTypes.map { it.name }, expected = listOf("Story", "Photo"))
	}

	// As above: an invalid schema that `validate()` rejects, pinned so that printing a recovered schema stays
	// predictable rather than because the extensions section calls for last-wins merging.
	@Test
	fun testToStringShowsMergedCollisionResult() {
		// The input is an invalid schema: `a` is defined twice, which `validate()` rejects.
		val schema = GSchema.parse(
			"""
			type Query { a: Int }
			extend type Query { a: String }
			""".trimIndent(),
		).valueOrThrow()

		assertEquals(
			actual = schema.toString(),
			expected = "type Query {\n\ta: String\n}",
			message = "GSchema.toString() prints the recovered field once, in its original position.",
		)
	}
}
