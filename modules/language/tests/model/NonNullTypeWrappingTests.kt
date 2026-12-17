/*
 * §3.12.3 states "A Non-Null type must not wrap another Non-Null type." The grammar and `GNonNullTypeRef` both
 * refuse it (see TypeReferenceTests), and so does the resolved-type model.
 *
 * graphql@17.0.2 does NOT: `new GraphQLNonNull(new GraphQLNonNull(GraphQLString))` constructs happily and prints
 * `String!!`, so the guard below is fluid's own choice to enforce the specification's own words at the point of
 * construction. It is recorded as a deliberate divergence in README.md.
 */
package testing

import io.fluidsonic.graphql.GNonNullType
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GTypeRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull

// https://spec.graphql.org/draft/#sec-Non-Null.Type-Validation
class NonNullTypeWrappingTests {

	@Test
	fun testNonNullTypeRefusesToWrapANonNullType() {
		val schema = GSchema.parse("type Query { x: String }").valueWithoutErrorsOrThrow()
		val stringType = assertNotNull(schema.resolveType(GTypeRef("String")))

		val exception = assertFailsWith<IllegalArgumentException> { GNonNullType(GNonNullType(stringType)) }

		assertEquals(actual = exception.message, expected = "Cannot create non-null type wrapping non-null type: String!")
	}

	@Test
	fun testNonNullTypeWrapsANullableTypeFine() {
		val schema = GSchema.parse("type Query { x: String }").valueWithoutErrorsOrThrow()
		val stringType = assertNotNull(schema.resolveType(GTypeRef("String")))

		assertEquals(actual = GNonNullType(stringType).name, expected = "String!")
	}
}
