package testing

import io.fluidsonic.graphql.GCompositeType
import io.fluidsonic.graphql.GSchema
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// GraphQL Spec — GetPossibleTypes()
// https://spec.graphql.org/draft/#GetPossibleTypes()
//
// Every verdict below matches graphql@17.0.2's `GraphQLSchema.getPossibleTypes`, except the object clause: upstream's
// method rejects an object type outright, where the algorithm's first clause answers "a set containing type" and fluid
// implements it.
class GetPossibleTypesTests {

	private val schema = GSchema.parse(
		"interface Named { name: String }\n" +
			"interface Aged implements Named { name: String age: Int }\n" +
			"type Dog implements Named & Aged { name: String age: Int }\n" +
			"type Cat implements Named { name: String }\n" +
			"type Bird { name: String }\n" +
			"union Pet = Dog | Cat\n" +
			"interface Lonely { x: Int }\n" +
			"type Query { named: Named pet: Pet dog: Dog lonely: Lonely bird: Bird }",
	).valueWithoutErrorsOrThrow()

	private fun possibleTypes(name: String): List<String> = schema.getPossibleTypes(schema.resolveType(name) as GCompositeType).map { it.name }

	@Test
	fun testGetPossibleTypesCoversObjectInterfaceAndUnion() {
		// Clause 1 — "if type is an Object type, return a set containing type".
		assertEquals(actual = possibleTypes("Dog"), expected = listOf("Dog"))

		// Clause 2 — an interface's implementors, in declaration order, which §4 Stable Ordering makes observable.
		assertEquals(actual = possibleTypes("Named"), expected = listOf("Dog", "Cat"))

		// An interface implemented only transitively, through another interface.
		assertEquals(actual = possibleTypes("Aged"), expected = listOf("Dog"))

		// Clause 3 — a union's member types, in declaration order.
		assertEquals(actual = possibleTypes("Pet"), expected = listOf("Dog", "Cat"))

		// An interface no type implements yields nothing, rather than falling back to every object type.
		assertEquals(actual = possibleTypes("Lonely"), expected = emptyList())

		// `Bird` implements nothing and belongs to no union, so it is possible for itself alone.
		assertEquals(actual = possibleTypes("Bird"), expected = listOf("Bird"))
		for (abstractType in listOf("Named", "Aged", "Pet", "Lonely")) {
			assertTrue("Bird" !in possibleTypes(abstractType), "Bird must not be possible for $abstractType.")
		}
	}
}
