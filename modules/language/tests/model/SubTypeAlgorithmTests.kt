/*
 * `IsSubType(schema, possibleSubType, superType)` decides whether one type may stand where another is expected, and
 * `IsValidImplementationFieldType(fieldType, implementedFieldType)` is that same question asked of a field type: a
 * covariant relation across list and non-null wrappers, plus the four named clauses for equality, union membership,
 * interface implementation and "otherwise false".
 *
 * `GType.isSubtypeOf` is fluid's spelling of the algorithm, and `GType.isSupertypeOf`'s overrides are where its clauses
 * live. Three library call sites reach it: interface-field validation (`SchemaValidationInterfaces.kt`), field
 * completion (`DefaultSelectionSetExecutor.kt`) and the variable-position rule (`VariablesInAllowedPositionRule.kt`).
 *
 * Every row of the table below was produced by executing graphql@17.0.2's `isTypeSubTypeOf` against the same schema.
 */
package testing

import io.fluidsonic.graphql.GListType
import io.fluidsonic.graphql.GNonNullType
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GType
import kotlin.test.Test
import kotlin.test.assertEquals

// https://spec.graphql.org/draft/#IsSubType()
// https://spec.graphql.org/draft/#IsValidImplementationFieldType()
// https://spec.graphql.org/draft/#AreTypesCompatible()
class SubTypeAlgorithmTests {

	private val schema = GSchema.parse(
		"scalar Cust enum E { A } input In { a: Int } interface Node { id: ID } " +
			"interface Named implements Node { id: ID name: String } " +
			"type Impl implements Named & Node { id: ID name: String } " +
			"type Only implements Node { id: ID } " +
			"type Other { b: Int } " +
			"union U = Impl | Other " +
			"union V = Other " +
			"type Query { a: Int }",
	).valueWithoutErrorsOrThrow()

	private fun typeOf(specification: String): GType = when {
		specification.endsWith("!") -> GNonNullType(typeOf(specification.dropLast(1)))
		specification.startsWith("[") && specification.endsWith("]") -> GListType(typeOf(specification.drop(1).dropLast(1)))
		else -> schema.resolveType(specification) ?: error("Unknown type: $specification")
	}

	// The whole table in one assertion so that a single failure names every diverging row rather than only the first.
	@Test
	fun isSubtypeOf_matchesTheFormalSpecificationForEveryPair() {
		// Rows `[Int]`/`Int`, `Int`/`[Int]`, `[[Int]]`/`[Int]` and `[Int]`/`[[Int]]` are the ones that pin that a list
		// wrapper is never crossed implicitly in either direction. Rows `Impl`/`Named` and `Named`/`Node` pin clause 3's
		// interface-implements-interface leg; `Only`/`Named`, `Impl`/`V`, `Named`/`U`, `Node`/`Named` and `Node`/`U` pin
		// clause 4; `U`/`U`, `Node`/`Node`, `E`/`E`, `Cust`/`Cust` and `In`/`In` pin clause 1 for the five kinds no other
		// test reaches.
		val expected = mapOf(
			("Int" to "Int") to true,
			("Int" to "String") to false,
			("Int!" to "Int") to true,
			("Int" to "Int!") to false,
			("Int!" to "Int!") to true,
			("[Int]" to "Int") to false,
			("Int" to "[Int]") to false,
			("[Int!]" to "[Int]") to true,
			("[Int]" to "[Int!]") to false,
			("[Int]!" to "[Int]") to true,
			("[[Int]]" to "[Int]") to false,
			("[Int]" to "[[Int]]") to false,
			("[[Int!]!]!" to "[[Int]]") to true,
			("Impl" to "Node") to true,
			("Impl" to "Named") to true,
			("Only" to "Named") to false,
			("Named" to "Node") to true,
			("Node" to "Named") to false,
			("Impl" to "U") to true,
			("Other" to "U") to true,
			("Impl" to "V") to false,
			("Named" to "U") to false,
			("U" to "U") to true,
			("Node" to "Node") to true,
			("E" to "E") to true,
			("Cust" to "Cust") to true,
			("In" to "In") to true,
			("Impl!" to "Node") to true,
			("[Impl]" to "[Node]") to true,
			("[Impl!]!" to "[Node]") to true,
			("Node" to "U") to false,
		)

		val actual = expected.keys.associateWith { (subType, superType) ->
			typeOf(subType).isSubtypeOf(typeOf(superType))
		}

		assertEquals(actual = actual, expected = expected)
	}
}
