/*
 * A type must provide every field of every interface it declares, and provide it compatibly: the field type may
 * be narrowed but never widened, while its arguments are invariant. Held identically for an interface that
 * implements another interface.
 *
 * Every message below was produced by executing graphql@17.0.2.
 */
package testing

import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals

private fun schemaOf(sdl: String): GSchema = GSchema.parse(sdl).valueWithoutErrorsOrThrow()

// https://spec.graphql.org/draft/#sec-Objects.Type-Validation
// https://spec.graphql.org/draft/#IsValidImplementation()
class SchemaValidationInterfaceFieldTests {

	@Test
	fun undeclaredTransitiveInterface_failsValidation() {
		val schema = schemaOf("interface A { a: Int } interface B implements A { a: Int } type Query implements B { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type Query must implement A because it is implemented by B."),
		)
	}

	// An implementing field's type may be narrowed but never widened — upstream's `isTypeSubTypeOf`.
	@Test
	fun implementingFieldType_mustBeCompatibleWithTheInterface() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I { a: String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Interface field I.a expects type Int but T.a is type String."),
		)
	}

	@Test
	fun implementingFieldType_mustNotBeNullableWhereTheInterfaceIsNonNull() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int! } type T implements I { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Interface field I.a expects type Int! but T.a is type Int."),
		)
	}

	@Test
	fun implementingFieldType_mayBeNonNullWhereTheInterfaceIsNullable() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I { a: Int! }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun implementingFieldType_mayNarrowToAnObjectImplementingTheInterface() {
		val schema = schemaOf(
			"type Query { x: Int } interface Node { id: ID } interface I { a: Node } type Impl implements Node { id: ID } type T implements I { a: Impl }",
		)

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun implementingFieldType_mustNotBeAnObjectOutsideTheInterface() {
		val schema = schemaOf(
			"type Query { x: Int } interface Node { id: ID } interface I { a: Node } type Other { id: ID } type T implements I { a: Other }",
		)

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Interface field I.a expects type Node but T.a is type Other."),
		)
	}

	@Test
	fun implementingFieldType_mayNarrowToAUnionMember() {
		val schema = schemaOf(
			"type Query { x: Int } type A { a: Int } type B { b: Int } union U = A | B interface I { a: U } type T implements I { a: A }",
		)

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun implementingFieldType_listElementMustBeCompatible() {
		val schema = schemaOf("type Query { x: Int } interface I { a: [Int] } type T implements I { a: [String] }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Interface field I.a expects type [Int] but T.a is type [String]."),
		)
	}

	@Test
	fun implementingFieldType_mayNarrowListElementsToNonNull() {
		val schema = schemaOf("type Query { x: Int } interface I { a: [[Int]] } type T implements I { a: [[Int!]!]! }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun implementingField_mustProvideEveryInterfaceArgument() {
		val schema = schemaOf("type Query { x: Int } interface I { a(n: Int): Int } type T implements I { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Interface field argument I.a(n:) expected but T.a does not provide it."),
		)
	}

	// An argument type is invariant, unlike the field type — narrowing it to non-null is rejected too.
	@Test
	fun implementingFieldArgumentType_mustNotBeNarrowedToNonNull() {
		val schema = schemaOf("type Query { x: Int } interface I { a(n: Int): Int } type T implements I { a(n: Int!): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Interface field argument I.a(n:) expects type Int but T.a(n:) is type Int!."),
		)
	}

	@Test
	fun implementingFieldArgumentType_mustNotBeWidenedToNullable() {
		val schema = schemaOf("type Query { x: Int } interface I { a(n: Int!): Int } type T implements I { a(n: Int): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Interface field argument I.a(n:) expects type Int! but T.a(n:) is type Int."),
		)
	}

	@Test
	fun implementingField_mustNotAddARequiredArgument() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I { a(extra: Int!): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Argument \"T.a(extra:)\" must not be required type \"Int!\" if not provided by the Interface field \"I.a\"."),
		)
	}

	@Test
	fun implementingField_mayAddAnOptionalArgument() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I { a(extra: Int): Int }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	@Test
	fun implementingField_mayAddARequiredArgumentWithADefaultValue() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I { a(extra: Int! = 1): Int }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// Upstream reports, per interface field: the field type, then its arguments, then the next field.
	@Test
	fun interfaceFieldProblems_areReportedInUpstreamOrder() {
		val schema = schemaOf(
			"type Query { x: Int } interface I { a(n: Int): Int b: String } type T implements I { a(n: String): Boolean }",
		)

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Interface field I.a expects type Int but T.a is type Boolean.",
				"Interface field argument I.a(n:) expects type Int but T.a(n:) is type String.",
				"Interface field I.b expected but T does not provide it.",
			),
		)
	}

	@Test
	fun missingInterfaceArgument_isReportedBeforeAnExtraRequiredArgument() {
		val schema = schemaOf("type Query { x: Int } interface I { a(n: Int): Int } type T implements I { a(extra: Int!): Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Interface field argument I.a(n:) expected but T.a does not provide it.",
				"Argument \"T.a(extra:)\" must not be required type \"Int!\" if not provided by the Interface field \"I.a\".",
			),
		)
	}

	@Test
	fun undeclaredTransitiveInterface_isReportedBeforeFieldProblems() {
		val schema = schemaOf(
			"type Query { x: Int } interface A { z: Int } interface B implements A { z: Int } type T implements B { z: String }",
		)

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Type T must implement A because it is implemented by B.",
				"Interface field B.z expects type Int but T.z is type String.",
			),
		)
	}

	// Compatibility is judged once per declared interface, so one offending field yields one error per interface
	// that declares it. Upstream reports the same duplication; collapsing it here would be the divergence.
	@Test
	fun incompatibleField_isReportedOncePerDeclaringInterface() {
		val schema = schemaOf(
			"type Query { x: Int } interface I1 { a: Int } interface I2 { a: Int } type T implements I1 & I2 { a: String }",
		)

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Interface field I1.a expects type Int but T.a is type String.",
				"Interface field I2.a expects type Int but T.a is type String.",
			),
		)
	}

	// An interface implementing an interface is held to the very same field compatibility rules.
	@Test
	fun interfaceImplementingInterface_mustHaveCompatibleFieldTypes() {
		val schema = schemaOf("type Query { x: Int } interface A { a: Int } interface B implements A { a: String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Interface field A.a expects type Int but B.a is type String."),
		)
	}

	// §3.7.2 requirement 1 — "the implementing interface type must declare every field defined by the implemented
	// interface". Byte-identical to graphql@17.0.2.
	// https://spec.graphql.org/draft/#sec-Interfaces.Interfaces-Implementing-Interfaces
	@Test
	fun interfaceImplementingInterface_mustProvideEveryField() {
		val schema = schemaOf("type Query { a: Resource } interface Node { id: ID! } interface Resource implements Node { url: String }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Interface field Node.id expected but Resource does not provide it."),
		)
	}

	// Example № 71, verbatim.
	// https://spec.graphql.org/draft/#sec-Interfaces.Interfaces-Implementing-Interfaces
	@Test
	fun interfaceImplementingInterfaceWithEveryField_isValid() {
		val schema = schemaOf("type Query { a: Resource } interface Node { id: ID! } interface Resource implements Node { id: ID! url: String }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// §3.7.2 requirement 2 — "the implementing interface type must also declare every interface declared by the
	// implemented interface". `undeclaredTransitiveInterface_failsValidation` above covers the *object* case; this is
	// Example № 72's counter-form, where the omitting type is itself an interface.
	// https://spec.graphql.org/draft/#sec-Interfaces.Interfaces-Implementing-Interfaces
	@Test
	fun interfaceMustDeclareItsTransitiveInterfaces() {
		val schema = schemaOf(
			"type Query { a: Image } interface Node { id: ID! } interface Resource implements Node { id: ID! url: String } " +
				"interface Image implements Resource { id: ID! url: String thumbnail: String }",
		)

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type Image must implement Node because it is implemented by Resource."),
		)
	}

	// Example № 72, verbatim.
	// https://spec.graphql.org/draft/#sec-Interfaces.Interfaces-Implementing-Interfaces
	@Test
	fun interfaceDeclaringItsTransitiveInterfaces_isValid() {
		val schema = schemaOf(
			"type Query { a: Image } interface Node { id: ID! } interface Resource implements Node { id: ID! url: String } " +
				"interface Image implements Resource & Node { id: ID! url: String thumbnail: String }",
		)

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// Clause 3 of `IsSubType()` in its interface-implements-interface form: an interface-typed field may be narrowed to a
	// *sub-interface*, not only to an object. Nothing else exercises that leg — the neighbouring
	// `interfaceImplementingInterface_mustHaveCompatibleFieldTypes` is a clause-4 `Int`/`String` negative.
	// graphql@17.0.2 accepts this schema.
	// https://spec.graphql.org/draft/#IsSubType()
	// https://spec.graphql.org/draft/#IsValidImplementationFieldType()
	@Test
	fun implementingFieldType_mayNarrowAnInterfaceToASubInterface() {
		val schema = schemaOf(
			"interface Node { id: ID } interface Named implements Node { id: ID name: String } " +
				"type Impl implements Named & Node { id: ID name: String } " +
				"interface Host { n: Node } type Query implements Host { n: Named }",
		)

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// Clause 4 — "otherwise return false" — for an interface offered where a union is expected. An interface is not a
	// member of a union, so no clause admits the pair.
	// https://spec.graphql.org/draft/#IsSubType()
	@Test
	fun implementingFieldType_mustNotOfferAnInterfaceWhereAUnionIsExpected() {
		val schema = schemaOf(
			"type A { a: Int } type B { b: Int } union U = A | B interface I { x: Int } " +
				"interface Host { u: U } type Query implements Host { u: I }",
		)

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Interface field Host.u expects type U but Query.u is type I."),
		)
	}

	// Clause 4 again, in the direction that must fail: the relation is not symmetric, so a *super*-interface cannot stand
	// where a sub-interface is expected even though the reverse is legal.
	// https://spec.graphql.org/draft/#IsSubType()
	@Test
	fun implementingFieldType_mustNotWidenASubInterfaceToItsSuperInterface() {
		val schema = schemaOf(
			"interface Node { id: ID } interface Named implements Node { id: ID name: String } " +
				"interface Host { n: Named } type Query implements Host & Node { id: ID n: Node }",
		)

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Interface field Host.n expects type Named but Query.n is type Node."),
		)
	}
}
