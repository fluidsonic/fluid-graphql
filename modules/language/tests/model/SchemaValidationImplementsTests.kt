/*
 * The `implements` clause itself, as opposed to the fields it obliges a type to provide: what a type may name
 * there, how often, and the circularity it must not create.
 *
 * Every message below was produced by executing graphql@17.0.2.
 */
package testing

import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private fun schemaOf(sdl: String): GSchema = GSchema.parse(sdl).valueWithoutErrorsOrThrow()

// https://spec.graphql.org/draft/#sec-Interfaces.Type-Validation
// https://spec.graphql.org/draft/#sec-Objects.Type-Validation
class SchemaValidationImplementsTests {

	@Test
	fun objectTypeInImplementsClause_failsValidation() {
		val schema = schemaOf("type Query { x: Int } type Obj { a: Int } type T implements Obj { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type T must only implement Interface types, it cannot implement Obj."),
		)
	}

	@Test
	fun scalarInImplementsClause_failsValidation() {
		val schema = schemaOf("type Query { x: Int } type T implements Int { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type T must only implement Interface types, it cannot implement Int."),
		)
	}

	@Test
	fun unionInImplementsClause_failsValidation() {
		val schema = schemaOf("type Query { x: Int } type A { a: Int } union U = A type T implements U { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type T must only implement Interface types, it cannot implement U."),
		)
	}

	// An object naming itself is not "implementing itself" — it is naming a non-interface, which is checked first.
	@Test
	fun objectTypeImplementingItself_reportsTheNonInterfaceProblem() {
		val schema = schemaOf("type Query { x: Int } type T implements T { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type T must only implement Interface types, it cannot implement T."),
		)
	}

	// §3.7.2 requirement 3 — "an interface type may declare it implements one or more unique interfaces, but may not
	// declare itself as one of these interfaces".
	// https://spec.graphql.org/draft/#sec-Interfaces.Interfaces-Implementing-Interfaces
	@Test
	fun interfaceImplementingItself_failsValidation() {
		val schema = schemaOf("type Query { x: Int } interface I implements I { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type I cannot implement itself because it would create a circular reference."),
		)
	}

	@Test
	fun duplicateImplements_failsValidation() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I & I { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type T can only implement I once."),
		)
	}

	// §3.7.5 requirement 8 — "one or more *unique* interfaces" — with an interface rather than an object as subject.
	// https://spec.graphql.org/draft/#sec-Interfaces.Type-Validation
	@Test
	fun interfaceDeclaringTheSameInterfaceTwice_failsValidation() {
		val schema = schemaOf("type Query { a: I } interface J { y: Int } interface I implements J & J { y: Int x: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type I can only implement J once."),
		)
	}

	@Test
	fun duplicateImplements_isReportedOncePerRepetition() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I & I & I { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Type T can only implement I once.",
				"Type T can only implement I once.",
			),
		)
	}

	// Two interfaces implementing each other: neither declares the other's ancestor, so each reports the cycle.
	// https://spec.graphql.org/draft/#sec-Interfaces.Interfaces-Implementing-Interfaces
	@Test
	fun mutuallyImplementingInterfaces_failValidation() {
		val schema = schemaOf("type Query { x: Int } interface A implements B { a: Int } interface B implements A { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Type A cannot implement B because it would create a circular reference.",
				"Type B cannot implement A because it would create a circular reference.",
			),
		)
	}

	// Naming a non-interface stops that declaration being examined further, so the fields it would oblige are
	// never checked — while a valid interface named alongside it still is.
	@Test
	fun nonInterfaceImplements_skipsItsFieldChecksButNotTheOthers() {
		val schema = schemaOf(
			"type Query { x: Int } type Obj { a: Int } interface I { i: Int } type T implements Obj & I { b: Int }",
		)

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Type T must only implement Interface types, it cannot implement Obj.",
				"Interface field I.i expected but T does not provide it.",
			),
		)
	}

	@Test
	fun duplicateImplements_skipsTheRepeatedFieldChecks() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I & I { b: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Interface field I.a expected but T does not provide it.",
				"Type T can only implement I once.",
			),
		)
	}

	// Counter Example № 73, verbatim. Identical to graphql@17.0.2 including the order and the fact that only the
	// *self*-implementation is reported for each: naming itself stops that declaration being examined further, so the
	// mutual reference is never reached.
	// https://spec.graphql.org/draft/#sec-Interfaces.Interfaces-Implementing-Interfaces
	@Test
	fun counterExample73_selfAndMutuallyImplementingInterfaces_failValidation() {
		val schema = schemaOf(
			"type Query { a: Node } interface Node implements Named & Node { id: ID! name: String } " +
				"interface Named implements Node & Named { id: ID! name: String }",
		)

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Type Node cannot implement itself because it would create a circular reference.",
				"Type Named cannot implement itself because it would create a circular reference.",
			),
		)
	}

	// §3.6.5 clause 5 — "the type must not already implement the original Interface type". Byte-identical to upstream.
	// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
	@Test
	fun interfaceImplementedByBothDefinitionAndExtension_failsValidation() {
		val schema = schemaOf("type Query { a: Foo } interface I { x: String } type Foo implements I { x: String } extend type Foo implements I")

		assertEquals(actual = schema.validate().map { it.message }, expected = listOf("Type Foo can only implement I once."))
	}

	// §3.6.5 clause 6's positive direction — the interface super-set is judged on the *merged* type, so an interface an
	// extension adds counts even though the base definition never named it. Upstream reports NO ERRORS too.
	// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
	@Test
	fun extensionMayDeclareAnInterfaceTheBaseAlreadySatisfies() {
		val schema = schemaOf("type Query { a: Foo } interface I { x: String } type Foo { x: String } extend type Foo implements I")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// The negative direction: an extension declaring an interface the merged type cannot satisfy still owes its fields.
	// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
	@Test
	fun extensionDeclaringAnInterfaceWithoutTheField_failsValidation() {
		val schema = schemaOf("type Query { a: Foo } interface I { x: String } type Foo { y: String } extend type Foo implements I")

		assertEquals(actual = schema.validate().map { it.message }, expected = listOf("Interface field I.x expected but Foo does not provide it."))
	}

	// The mirror image: the base declares the interface and an extension supplies the field it owes.
	// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
	@Test
	fun extensionSupplyingTheFieldForABaseDeclaredInterface_isValid() {
		val schema = schemaOf("type Query { a: Foo } interface I { x: String } type Foo implements I { y: String } extend type Foo { x: String }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// §3.7.6 clause 4 — "Any Object or Interface type which implements the extended Interface must ALSO be a
	// super-set of the fields of the Interface type extension".
	// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
	@Test
	fun interfaceExtensionField_isOwedByEveryImplementor() {
		val schema = schemaOf("type Query { a: I } interface I { x: Int } extend interface I { y: Int } type T implements I { x: Int }")

		assertEquals(actual = schema.validate().map { it.message }, expected = listOf("Interface field I.y expected but T does not provide it."))
	}

	// The section's own parenthetical — "which may be due to Object type extension".
	// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
	@Test
	fun interfaceExtensionField_mayBeSuppliedByAnObjectTypeExtension() {
		val schema = schemaOf(
			"type Query { a: I } interface I { x: Int } extend interface I { y: Int } type T implements I { x: Int } extend type T { y: Int }",
		)

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// The "Any Object *or Interface* type" half: an interface implementing the extended one owes the field too.
	// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
	@Test
	fun interfaceExtensionField_isOwedByAnImplementingInterfaceToo() {
		val schema = schemaOf(
			"type Query { a: J } interface I { x: Int } extend interface I { y: Int } interface J implements I { x: Int } " +
				"type T implements I & J { x: Int y: Int }",
		)

		assertEquals(actual = schema.validate().map { it.message }, expected = listOf("Interface field I.y expected but J does not provide it."))
	}

	// §3.7.6 clause 6 — an interface extension may declare interfaces, and the extended type then owes their fields.
	// The second message is the knock-on: T implements I, so it must implement everything I implements.
	// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
	@Test
	fun interfaceExtensionDeclaringAnInterfaceWithoutTheField_failsValidation() {
		val schema = schemaOf(
			"type Query { a: I } interface J { y: Int } interface I { x: Int } extend interface I implements J type T implements I { x: Int }",
		)

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Interface field J.y expected but I does not provide it.",
				"Type T must implement J because it is implemented by I.",
			),
		)
	}

	// The same clause satisfied: the extension declares the interface and supplies its field in one go.
	// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
	@Test
	fun interfaceExtensionDeclaringAnInterfaceAndSupplyingTheField_isValid() {
		val schema = schemaOf(
			"type Query { a: I } interface J { y: Int } interface I { x: Int } extend interface I implements J { y: Int } " +
				"type T implements I & J { x: Int y: Int }",
		)

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// §3.7.6 clause 6's uniqueness half, across the definition/extension boundary.
	// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
	@Test
	fun interfaceImplementedByBothInterfaceDefinitionAndItsExtension_failsValidation() {
		val schema = schemaOf(
			"type Query { a: I } interface J { x: Int } interface I implements J { x: Int } extend interface I implements J " +
				"type T implements I & J { x: Int }",
		)

		assertEquals(actual = schema.validate().map { it.message }, expected = listOf("Type I can only implement J once."))
	}

	@Test
	fun implementsError_carriesTheOffendingNode() {
		val schema = schemaOf("type Query { x: Int } type Obj { a: Int } type T implements Obj { a: Int }")

		assertTrue(schema.validate().single().nodes.isNotEmpty(), "expected the error to point at the offending interface reference")
	}
}
