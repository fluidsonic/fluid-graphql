package testing
import io.fluidsonic.graphql.GIntType
import io.fluidsonic.graphql.GListType
import io.fluidsonic.graphql.GListTypeRef
import io.fluidsonic.graphql.GNamedType
import io.fluidsonic.graphql.GNamedTypeRef
import io.fluidsonic.graphql.GNonNullType
import io.fluidsonic.graphql.GNonNullTypeRef
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GType
import io.fluidsonic.graphql.GWrappingType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertSame

// GraphQL Spec — Wrapping Types
// https://spec.graphql.org/draft/#sec-Wrapping-Types
class WrappingTypeTests {

	// https://spec.graphql.org/draft/#sec-List
	@Test
	fun testListType() {
		val schema = GSchema.parse(
			"""
			type Query { field: [String] }
			""".trimIndent(),
		).valueOrThrow()
		val queryType = schema.queryType
		assertNotNull(queryType)
		val field = queryType.fieldDefinition("field")
		assertNotNull(field)
		assertIs<GListTypeRef>(field.type)

		// "Because the value of a list wrapping type can itself be a list wrapping type, list wrapping types can be
		// arbitrarily nested" — the clause nothing else pins.
		val matrixSchema = GSchema.parse("type Query { matrix: [[Int]] }").valueOrThrow()
		val matrixField = assertNotNull(assertNotNull(matrixSchema.queryType).fieldDefinition("matrix"))
		val outerRef = matrixField.type
		assertIs<GListTypeRef>(outerRef)
		val innerRef = outerRef.elementType
		assertIs<GListTypeRef>(innerRef)
		val namedRef = innerRef.elementType
		assertIs<GNamedTypeRef>(namedRef)

		assertEquals(actual = namedRef.name, expected = "Int")
	}

	// https://spec.graphql.org/draft/#sec-Non-Null
	@Test
	fun testNonNullType() {
		val schema = GSchema.parse(
			"""
			type Query { field: String! }
			""".trimIndent(),
		).valueOrThrow()
		val queryType = schema.queryType
		assertNotNull(queryType)
		val field = queryType.fieldDefinition("field")
		assertNotNull(field)
		assertIs<GNonNullTypeRef>(field.type)
	}

	@Test
	fun testNonNullList() {
		val schema = GSchema.parse(
			"""
			type Query { field: [String]! }
			""".trimIndent(),
		).valueOrThrow()
		val queryType = schema.queryType
		assertNotNull(queryType)
		val field = queryType.fieldDefinition("field")
		assertNotNull(field)
		val outerNonNull = field.type as? GNonNullTypeRef
		assertNotNull(outerNonNull)
		assertIs<GListTypeRef>(outerNonNull.nullableRef)
	}

	@Test
	fun testNonNullListOfNonNull() {
		val schema = GSchema.parse(
			"""
			type Query { field: [String!]! }
			""".trimIndent(),
		).valueOrThrow()
		val queryType = schema.queryType
		assertNotNull(queryType)
		val field = queryType.fieldDefinition("field")
		assertNotNull(field)
		val outerNonNull = field.type as? GNonNullTypeRef
		assertNotNull(outerNonNull)
		val listType = outerNonNull.nullableRef as? GListTypeRef
		assertNotNull(listType)
		assertIs<GNonNullTypeRef>(listType.elementType)
	}

	// "All of the above types may be wrapped … Wrapping types … have an underlying named type, found by continually
	// unwrapping the type until a named type is found."
	//
	// graphql@17.0.2: getNamedType(new GraphQLNonNull(new GraphQLList(new GraphQLNonNull(new GraphQLList(new
	// GraphQLNonNull(GraphQLInt)))))) === GraphQLInt; String(type) === '[[Int!]!]!'
	@Test
	fun testUnderlyingNamedTypeUnwrapsRepeatedly() {
		val wrapped: GType = GNonNullType(GListType(GNonNullType(GListType(GNonNullType(GIntType())))))

		assertEquals(actual = wrapped.name, expected = "[[Int!]!]!")
		assertEquals(actual = wrapped.underlyingNamedType.name, expected = "Int")
		assertIs<GIntType>(wrapped.underlyingNamedType)

		// The two derivations the section implies: stripping the outermost non-null, and adding one back.
		assertEquals(actual = wrapped.nullableType.name, expected = "[[Int!]!]")
		assertEquals(actual = wrapped.nonNullable.name, expected = "[[Int!]!]!")
	}

	// "Non-wrapping types are referred to as named types." A named type is therefore its own underlying named type.
	@Test
	fun testNamedTypeIsItsOwnUnderlyingNamedType() {
		val queryType = assertNotNull(GSchema.parse("type Query { a: Int }").valueOrThrow().queryType)

		// Widened to `GType` so the `is` check is a runtime question: `GObjectType` cannot statically be a
		// `GWrappingType`, which is itself the sealed hierarchy enforcing this half of the section.
		val asType: GType = queryType

		assertSame(actual = queryType.underlyingNamedType, expected = queryType)
		assertIs<GNamedType>(asType)
		assertFalse(asType is GWrappingType, "an object type must not be a wrapping type")
	}

	@Test
	fun testNullableField() {
		val schema = GSchema.parse(
			"""
			type Query { field: String }
			""".trimIndent(),
		).valueOrThrow()
		val queryType = schema.queryType
		assertNotNull(queryType)
		val field = queryType.fieldDefinition("field")
		assertNotNull(field)
		assertIs<GNamedTypeRef>(field.type)
		assertEquals("String", field.type.name)
	}
}
