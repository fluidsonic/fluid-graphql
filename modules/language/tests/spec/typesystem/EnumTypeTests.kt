package testing
import io.fluidsonic.graphql.GEnumType
import io.fluidsonic.graphql.GSchema
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// GraphQL Spec — Enums, and `@deprecated` as it applies to enum values
// https://spec.graphql.org/draft/#sec-Enums
// https://spec.graphql.org/draft/#sec--deprecated
class EnumTypeTests {

	@Test
	fun testEnumDefinition() {
		val result = GSchema.parse(
			"""
			enum Direction { NORTH SOUTH EAST WEST }
			type Query { direction: Direction }
			""".trimIndent(),
		)
		assertTrue(result.errors.isEmpty(), "Expected no parse errors but got: ${result.errors}")
	}

	@Test
	fun testEnumHasValues() {
		val schema = GSchema.parse(
			"""
			enum Direction { NORTH SOUTH EAST WEST }
			type Query { direction: Direction }
			""".trimIndent(),
		).valueOrThrow()
		val enumType = schema.resolveType("Direction") as? GEnumType
		assertNotNull(enumType)
		assertEquals(4, enumType.values.size)
	}

	@Test
	fun testEnumValueNames() {
		val schema = GSchema.parse(
			"""
			enum Direction { NORTH SOUTH EAST WEST }
			type Query { direction: Direction }
			""".trimIndent(),
		).valueOrThrow()
		val enumType = schema.resolveType("Direction") as? GEnumType
		assertNotNull(enumType)
		val valueNames = enumType.values.map { it.name }
		assertTrue("NORTH" in valueNames)
		assertTrue("SOUTH" in valueNames)
		assertTrue("EAST" in valueNames)
		assertTrue("WEST" in valueNames)
	}

	@Test
	fun testEnumIsEnumType() {
		val schema = GSchema.parse(
			"""
			enum Direction { NORTH SOUTH }
			type Query { direction: Direction }
			""".trimIndent(),
		).valueOrThrow()
		val type = schema.resolveType("Direction")
		assertNotNull(type)
		assertIs<GEnumType>(type)
	}

	@Test
	fun testEnumValueWithDeprecated() {
		val result = GSchema.parse(
			"""
			enum Status { ACTIVE INACTIVE @deprecated(reason: "Use ACTIVE instead") }
			type Query { status: Status }
			""".trimIndent(),
		)
		assertTrue(result.errors.isEmpty(), "Expected no parse errors but got: ${result.errors}")
		val schema = result.valueOrThrow()
		val enumType = schema.resolveType("Status") as? GEnumType
		assertNotNull(enumType)
		val inactiveValue = enumType.value("INACTIVE")
		assertNotNull(inactiveValue)
		assertNotNull(inactiveValue.deprecation)
	}

	// `EnumValuesDefinition` is optional, so an enum with no values parses; §3.9.1 refuses it later. Today only the
	// kitchen-sink fixture covers this incidentally.
	// https://spec.graphql.org/draft/#EnumTypeDefinition
	@Test
	fun testAcceptsAnEnumDefinitionWithoutValues() {
		val result = GSchema.parse(
			"""
			enum Foo @d
			type Query { a: Int }
			""".trimIndent(),
		)
		assertTrue(result.errors.isEmpty(), "Expected no parse errors but got: ${result.errors}")

		val enumType = result.valueOrThrow().resolveType("Foo")
		assertIs<GEnumType>(enumType)
		assertTrue(enumType.values.isEmpty(), "Expected no enum values but got: ${enumType.values}")
		assertEquals(actual = enumType.directives.map { it.name }, expected = listOf("d"))
	}

	// The `Description?` and `DirectivesConst?` slots of `EnumValueDefinition`, which today the kitchen sink only covers
	// incidentally.
	// https://spec.graphql.org/draft/#EnumValueDefinition
	@Test
	fun testAcceptsAnEnumValueWithADescriptionAndADirective() {
		val schema = GSchema.parse(
			"""
			enum Foo { "the desc" A @deprecated(reason: "r") }
			type Query { a: Foo }
			""".trimIndent(),
		).valueWithoutErrorsOrThrow()

		val enumType = schema.resolveType("Foo")
		assertIs<GEnumType>(enumType)

		val value = enumType.values.single()
		assertEquals(actual = value.name, expected = "A")
		assertEquals(actual = value.description, expected = "the desc")
		assertEquals(actual = value.directives.map { it.name }, expected = listOf("deprecated"))
	}
}
