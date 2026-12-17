package testing
import io.fluidsonic.graphql.GInterfaceType
import io.fluidsonic.graphql.GObjectType
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// GraphQL Spec — Interfaces
// https://spec.graphql.org/draft/#sec-Interfaces
class InterfaceTypeTests {

	@Test
	fun testInterfaceDefinition() {
		val result = GSchema.parse(
			"""
			interface Animal { name: String }
			type Query { animal: Animal }
			""".trimIndent(),
		)
		assertTrue(result.errors.isEmpty(), "Expected no parse errors but got: ${result.errors}")
	}

	// Example № 66, verbatim — "object types … may implement multiple interfaces". Both fluid and graphql@17.0.2
	// report NO ERRORS for this schema.
	@Test
	fun testTypeImplementingMultipleInterfaces() {
		val schema = GSchema.parse(
			"""
			interface NamedEntity { name: String }
			interface ValuedEntity { value: Int }
			type Person implements NamedEntity { name: String age: Int }
			type Business implements NamedEntity & ValuedEntity { name: String value: Int employeeCount: Int }
			type Query { person: Person business: Business }
			""".trimIndent(),
		).valueOrThrow()

		assertEquals(actual = schema.validate().map { it.message }, expected = emptyList())
		assertEquals(
			actual = (schema.resolveType("Business") as GObjectType).interfaces.map { it.name },
			expected = listOf("NamedEntity", "ValuedEntity"),
		)
	}

	// The grammar's `FieldsDefinition`-less alternative parses, and §3.7.4's first requirement then rejects the schema.
	// Both fluid and graphql@17.0.2 produce this exact message.
	@Test
	fun testInterfaceWithoutFieldsDefinitionParsesButFailsValidation() {
		val schema = GSchema.parse("interface I type Query { a: I }").valueOrThrow()

		assertEquals(actual = schema.validate().map { it.message }, expected = listOf("Type I must define one or more fields."))
	}

	@Test
	fun testInterfaceHasFields() {
		val schema = GSchema.parse(
			"""
			interface Animal { name: String sound: String }
			type Query { animal: Animal }
			""".trimIndent(),
		).valueOrThrow()
		val animalType = schema.resolveType("Animal") as? GInterfaceType
		assertNotNull(animalType)
		assertEquals(2, animalType.fieldDefinitions.size)
		assertNotNull(animalType.fieldDefinition("name"))
		assertNotNull(animalType.fieldDefinition("sound"))
	}

	@Test
	fun testInterfaceIsInterfaceType() {
		val schema = GSchema.parse(
			"""
			interface Animal { name: String }
			type Query { animal: Animal }
			""".trimIndent(),
		).valueOrThrow()
		val animalType = schema.resolveType("Animal")
		assertNotNull(animalType)
		assertIs<GInterfaceType>(animalType)
	}

	@Test
	fun testObjectImplementsInterface() {
		val schema = GSchema.parse(
			"""
			interface Animal { name: String }
			type Dog implements Animal { name: String }
			type Query { dog: Dog }
			""".trimIndent(),
		).valueOrThrow()
		val dogType = schema.resolveType("Dog") as? GObjectType
		assertNotNull(dogType)
		assertTrue(dogType.interfaces.any { it.name == "Animal" })
	}

	@Test
	fun testInterfaceImplementsInterface() {
		val result = GSchema.parse(
			"""
			interface Named { name: String }
			interface Animal implements Named { name: String sound: String }
			type Query { animal: Animal }
			""".trimIndent(),
		)
		assertTrue(result.errors.isEmpty(), "Expected no parse errors but got: ${result.errors}")
		val schema = result.valueOrThrow()
		val animalType = schema.resolveType("Animal") as? GInterfaceType
		assertNotNull(animalType)
		assertTrue(animalType.interfaces.any { it.name == "Named" })
	}
}
