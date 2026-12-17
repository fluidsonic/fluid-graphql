package testing
import io.fluidsonic.graphql.GInputObjectType
import io.fluidsonic.graphql.GNamedTypeRef
import io.fluidsonic.graphql.GNonNullTypeRef
import io.fluidsonic.graphql.GSchema
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// GraphQL Spec — Input Objects
// https://spec.graphql.org/draft/#sec-Input-Objects
class InputObjectTypeTests {

	@Test
	fun testInputObjectDefinition() {
		val result = GSchema.parse(
			"""
			input CreatePersonInput { name: String! age: Int }
			type Query { field: String }
			""".trimIndent(),
		)
		assertTrue(result.errors.isEmpty(), "Expected no parse errors but got: ${result.errors}")
	}

	@Test
	fun testInputObjectHasFields() {
		val schema = GSchema.parse(
			"""
			input CreatePersonInput { name: String! age: Int }
			type Query { field: String }
			""".trimIndent(),
		).valueOrThrow()
		val inputType = schema.resolveType("CreatePersonInput") as? GInputObjectType
		assertNotNull(inputType)
		assertEquals(2, inputType.argumentDefinitions.size)
	}

	@Test
	fun testInputObjectFieldTypes() {
		val schema = GSchema.parse(
			"""
			input CreatePersonInput { name: String! age: Int }
			type Query { field: String }
			""".trimIndent(),
		).valueOrThrow()
		val inputType = schema.resolveType("CreatePersonInput") as? GInputObjectType
		assertNotNull(inputType)
		val nameField = inputType.argumentDefinition("name")
		assertNotNull(nameField)
		assertIs<GNonNullTypeRef>(nameField.type)
		val ageField = inputType.argumentDefinition("age")
		assertNotNull(ageField)
		assertIs<GNamedTypeRef>(ageField.type)
	}

	@Test
	fun testInputObjectRequiredField() {
		val schema = GSchema.parse(
			"""
			input CreatePersonInput { name: String! age: Int }
			type Query { field: String }
			""".trimIndent(),
		).valueOrThrow()
		val inputType = schema.resolveType("CreatePersonInput") as? GInputObjectType
		assertNotNull(inputType)
		val nameField = inputType.argumentDefinition("name")
		assertNotNull(nameField)
		assertTrue(nameField.isRequired())
	}

	@Test
	fun testInputObjectOptionalField() {
		val schema = GSchema.parse(
			"""
			input CreatePersonInput { name: String! age: Int }
			type Query { field: String }
			""".trimIndent(),
		).valueOrThrow()
		val inputType = schema.resolveType("CreatePersonInput") as? GInputObjectType
		assertNotNull(inputType)
		val ageField = inputType.argumentDefinition("age")
		assertNotNull(ageField)
		assertTrue(ageField.isOptional())
	}

	@Test
	fun testInputObjectIsInputObjectType() {
		val schema = GSchema.parse(
			"""
			input CreatePersonInput { name: String! }
			type Query { field: String }
			""".trimIndent(),
		).valueOrThrow()
		val type = schema.resolveType("CreatePersonInput")
		assertNotNull(type)
		assertIs<GInputObjectType>(type)
	}

	// `InputFieldsDefinition` is optional, so an input object with no fields parses; §3.10.1 refuses it later. Today only
	// the kitchen-sink fixture covers this incidentally.
	// https://spec.graphql.org/draft/#InputObjectTypeDefinition
	@Test
	fun testAcceptsAnInputObjectDefinitionWithoutFields() {
		val result = GSchema.parse(
			"""
			input Foo @d
			type Query { a: Int }
			""".trimIndent(),
		)
		assertTrue(result.errors.isEmpty(), "Expected no parse errors but got: ${result.errors}")

		val inputObjectType = result.valueOrThrow().resolveType("Foo")
		assertIs<GInputObjectType>(inputObjectType)
		assertTrue(
			inputObjectType.argumentDefinitions.isEmpty(),
			"Expected no input fields but got: ${inputObjectType.argumentDefinitions}",
		)
		assertEquals(actual = inputObjectType.directives.map { it.name }, expected = listOf("d"))
	}
}
