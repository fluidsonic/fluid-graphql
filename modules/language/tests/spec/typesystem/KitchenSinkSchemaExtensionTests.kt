package testing

import io.fluidsonic.graphql.GCustomScalarType
import io.fluidsonic.graphql.GEnumType
import io.fluidsonic.graphql.GInputObjectType
import io.fluidsonic.graphql.GInterfaceType
import io.fluidsonic.graphql.GObjectType
import io.fluidsonic.graphql.GObjectTypeExtension
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GSchemaExtension
import io.fluidsonic.graphql.GUnionType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

/**
 * The twelve type names the kitchen sink schema refers to without defining, defined minimally.
 *
 * The fixture is graphql-js's verbatim parser fixture, and upstream's `buildSchema` refuses it outright with an
 * `Unknown type` error for each of these — it was never meant to become a schema. Supplying the definitions here
 * rather than in the fixture keeps the fixture byte-identical for the parser, printer and traversal tests that
 * share it, whose goldens index it line by line.
 *
 * `Two` must be an interface because the fixture names it in three `implements` clauses. Nothing here defines a
 * `schema` block or an `extend` block, so the assertions below that count those are unaffected.
 */
private const val kitchenSinkSchemaMissingTypes = """
	|type QueryType { field: Type }
	|type MutationType { field: Type }
	|type SubscriptionType { field: Type }
	|interface Two { one: Type }
	|type Type { field: String }
	|type Story { field: String }
	|type Article { field: String }
	|type Advert { field: String }
	|type Photo { field: String }
	|type Video { field: String }
	|type A { field: String }
	|type B { field: String }
"""

/** The kitchen sink schema made constructible, without altering any definition it already carries. */
private fun buildableKitchenSinkSchema(): GSchema = GSchema.parse((kitchenSinkSchema + kitchenSinkSchemaMissingTypes).trimMargin()).valueOrThrow()

// GraphQL Spec — Type System Extensions, asserted against the kitchen sink schema fixture,
// which carries all seven extension kinds.
// https://spec.graphql.org/draft/#sec-Type-System-Extensions
class KitchenSinkSchemaExtensionTests {

	// The fixture redefines `Foo.seven` in an extension, so it is an invalid schema — `schema.validate()` reports
	// `Field "Foo.seven" can only be defined once.`, as graphql-js's `validateSDL()` does. Construction and validation
	// are separate steps here, so the merged shape stays observable; the two `seven` assertions below therefore
	// describe what error recovery prints, not something the extensions section requires.
	@Test
	fun testToStringOfKitchenSinkSchemaHasNoExtensions() {
		val schema = buildableKitchenSinkSchema()
		val printed = schema.toString()

		assertFalse(
			printed.contains("extend "),
			"GSchema.toString() must not print any extension block:\n$printed",
		)
		assertFalse(
			printed.contains("scalar Int"),
			"GSchema.toString() must not print the built-in scalars:\n$printed",
		)
		assertEquals(
			actual = printed.split("\n").count { it.startsWith("schema") },
			expected = 1,
			message = "GSchema.toString() must print exactly one schema block:\n$printed",
		)
		assertTrue(
			printed.contains("subscription: SubscriptionType"),
			"GSchema.toString() must print the operation type contributed by a schema extension:\n$printed",
		)
		assertTrue(
			printed.contains("seven(argument: [String]): Type"),
			"Error recovery keeps the field definition contributed by an extension that collides with the base:\n$printed",
		)
		assertFalse(
			printed.contains("seven(argument: Int = null): Type"),
			"Error recovery drops the field definition that the colliding extension replaced:\n$printed",
		)
	}

	// The fixture redefines `Foo.seven` in an extension, so it is an invalid schema that `schema.validate()` rejects
	// with `Field "Foo.seven" can only be defined once.` The two `seven` assertions below pin the shape error recovery
	// leaves behind; the interface and directive assertions after them are the extensions section's own requirements.
	@Test
	fun testKitchenSinkSchemaMergesObjectTypeExtensions() {
		val schema = buildableKitchenSinkSchema()

		val fooType = schema.resolveType("Foo")
		assertIs<GObjectType>(fooType)
		assertEquals(
			actual = fooType.fieldDefinitions.map { it.name },
			expected = listOf("one", "two", "three", "four", "five", "six", "seven"),
			message = "Error recovery replaces the colliding `seven` field of `Foo` in place, keeping its original position.",
		)
		assertEquals(
			actual = fooType.fieldDefinition("seven")?.argumentDefinitions?.single()?.type?.toString(),
			expected = "[String]",
			message = "Error recovery keeps the extension's `seven` field definition rather than the base one.",
		)
		assertEquals(
			actual = fooType.interfaces.map { it.name },
			expected = listOf("Bar", "Baz", "Two"),
			message = "An extension without an `implements` clause must keep the extended type's interfaces.",
		)
		assertEquals(
			actual = fooType.directives.map { it.name },
			expected = listOf("onType"),
			message = "The second `extend type Foo` must contribute its directive.",
		)
	}

	// https://spec.graphql.org/draft/#sec-Interface-Extensions
	@Test
	fun testKitchenSinkSchemaMergesInterfaceTypeExtensions() {
		val schema = buildableKitchenSinkSchema()

		val barType = schema.resolveType("Bar")
		assertIs<GInterfaceType>(barType)
		assertEquals(
			actual = barType.fieldDefinitions.map { it.name },
			expected = listOf("one", "four", "two"),
			message = "Both `extend interface Bar` blocks must apply.",
		)
		assertEquals(
			actual = barType.interfaces.map { it.name },
			expected = listOf("Two"),
			message = "`extend interface Bar implements Two` must add to the interface list.",
		)
		assertEquals(
			actual = barType.directives.map { it.name },
			expected = listOf("onInterface"),
			message = "The second `extend interface Bar` must contribute its directive.",
		)
	}

	@Test
	fun testKitchenSinkSchemaMergesUnionAndScalarTypeExtensions() {
		val schema = buildableKitchenSinkSchema()

		val feedType = schema.resolveType("Feed")
		assertIs<GUnionType>(feedType)
		assertEquals(
			actual = feedType.possibleTypes.map { it.name },
			expected = listOf("Story", "Article", "Advert", "Photo", "Video"),
			message = "`extend union Feed` must append its member types.",
		)
		assertEquals(
			actual = feedType.directives.map { it.name },
			expected = listOf("onUnion"),
			message = "The second `extend union Feed` must contribute its directive.",
		)

		val customScalarType = schema.resolveType("CustomScalar")
		assertIs<GCustomScalarType>(customScalarType)
		assertEquals(
			actual = customScalarType.directives.map { it.name },
			expected = listOf("onScalar"),
			message = "`extend scalar CustomScalar` must contribute its directive.",
		)
	}

	@Test
	fun testKitchenSinkSchemaMergesEnumAndInputObjectTypeExtensions() {
		val schema = buildableKitchenSinkSchema()

		val siteType = schema.resolveType("Site")
		assertIs<GEnumType>(siteType)
		assertEquals(
			actual = siteType.values.map { it.name },
			expected = listOf("DESKTOP", "MOBILE", "WEB", "VR"),
			message = "`extend enum Site` must append its value.",
		)
		assertEquals(
			actual = siteType.directives.map { it.name },
			expected = listOf("onEnum"),
			message = "The second `extend enum Site` must contribute its directive.",
		)

		val inputType = schema.resolveType("InputType")
		assertIs<GInputObjectType>(inputType)
		assertEquals(
			actual = inputType.argumentDefinitions.map { it.name },
			expected = listOf("key", "answer", "other"),
			message = "`extend input InputType` must append its field.",
		)
		assertEquals(
			actual = inputType.directives.map { it.name },
			expected = listOf("onInputObject"),
			message = "The second `extend input InputType` must contribute its directive.",
		)
	}

	@Test
	fun testDocumentKeepsExtensionsVerbatim() {
		val schema = buildableKitchenSinkSchema()

		assertEquals(
			actual = schema.document.definitions.filterIsInstance<GObjectTypeExtension>().size,
			expected = 2,
			message = "GSchema.document must keep the object type extension nodes of the source document.",
		)
		assertEquals(
			actual = schema.document.definitions.filterIsInstance<GSchemaExtension>().size,
			expected = 2,
			message = "GSchema.document must keep the schema extension nodes of the source document.",
		)
	}
}
