// GraphQL Spec — Types
// https://spec.graphql.org/draft/#sec-Types
//
// §3.4's own content is a taxonomy: "there are six kinds of named type definitions" and two wrapping types.
// `GType.Kind` is where that count is encoded, so the two tests below pin the count and the mapping from each SDL
// definition to the kind it produces.
package testing

import io.fluidsonic.graphql.GIntType
import io.fluidsonic.graphql.GListType
import io.fluidsonic.graphql.GNonNullType
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class TypeKindTaxonomyTests {

	@Test
	fun typeKind_hasExactlySixNamedAndTwoWrappingKinds() {
		assertEquals(
			actual = GType.Kind.entries.map { it.name }.sorted(),
			expected = listOf("ENUM", "INPUT_OBJECT", "INTERFACE", "LIST", "NON_NULL", "OBJECT", "SCALAR", "UNION"),
		)
	}

	@Test
	fun sixNamedTypeKinds_eachResolveToTheMatchingKind() {
		val schema = GSchema.parse(
			"scalar Cust enum E { A } input In { a: Int } interface I { a: Int } type Obj implements I { a: Int } " +
				"type Other { b: Int } union U = Obj | Other type Query { a: Int, o: Obj, u: U, i: I, e: E, c: Cust, f(x: In): Int }",
		).valueOrThrow()

		assertEquals(
			actual = listOf("Cust", "E", "In", "I", "Obj", "U").associateWith { name ->
				assertNotNull(schema.resolveType(name), "expected the schema to resolve '$name'").kind
			},
			expected = mapOf(
				"Cust" to GType.Kind.SCALAR,
				"E" to GType.Kind.ENUM,
				"In" to GType.Kind.INPUT_OBJECT,
				"I" to GType.Kind.INTERFACE,
				"Obj" to GType.Kind.OBJECT,
				"U" to GType.Kind.UNION,
			),
		)

		val wrapped = GNonNullType(GListType(GIntType()))

		assertEquals(actual = wrapped.kind, expected = GType.Kind.NON_NULL)
		assertEquals(actual = wrapped.nullableType.kind, expected = GType.Kind.LIST)
	}
}
