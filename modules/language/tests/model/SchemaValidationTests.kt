/*
 * The three-tier contract of schema correctness, mirroring graphql-js:
 *
 *   structural problem  -> the `GSchema(document)` factory throws       (upstream: constructor throws)
 *   spec-rule violation -> `GSchema.validate()` returns errors as data  (upstream: `validateSchema()`)
 *   assert form         -> `GSchema.assertValid()` throws, carrying them  (upstream: `assertValidSchema()`)
 *
 * Every message below was produced by executing graphql@17.0.2.
 */
package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GErrorException
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.assertValid
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertSame
import kotlin.test.assertTrue

private fun schemaOf(sdl: String): GSchema = GSchema.parse(sdl).valueWithoutErrorsOrThrow()

class SchemaValidationTests {

	// Tier 1 — a structural problem is refused at construction and never becomes data.
	@Test
	fun duplicateTypeName_throwsFromFactory() {
		val document = GDocument.parse("type Query { x: Int } type Query { y: Int }").valueOrThrow()
		val exception = assertFailsWith<GErrorException> { GSchema(document) }

		assertEquals(
			actual = exception.errors.map { it.message },
			expected = listOf("There can be only one type named \"Query\"."),
		)
	}

	// Tier 2 — a spec-rule violation must not prevent the schema from being built.
	@Test
	fun unimplementedInterfaceField_buildsButFailsValidation() {
		val schema = schemaOf("interface I { a: Int b: Int } type Query implements I { a: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Interface field I.b expected but Query does not provide it."),
		)
	}

	@Test
	fun oneOfInputField_mustBeNullable() {
		val schema = schemaOf("type Query { x: Int } input In @oneOf { a: Int! }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("OneOf input field In.a must be nullable."),
		)
	}

	@Test
	fun oneOfInputField_cannotHaveDefaultValue() {
		val schema = schemaOf("type Query { x: Int } input In @oneOf { a: Int = 1 }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("OneOf input field In.a cannot have a default value."),
		)
	}

	// §3.10.2 requirement 5 — "The @oneOf directive must not be provided by an Input Object type extension."
	//
	// graphql@17.0.2 emits neither this error nor the field errors that follow it: its `isOneOf` reads the definition
	// node alone and so ignores the directive on an extension entirely. fluid reads the merged type, which is why the
	// two nullability errors come along — the prohibition is what stops such a schema being silently accepted.
	// https://spec.graphql.org/draft/#sec-Input-Object-Extensions.Type-Validation
	@Test
	fun oneOfOnInputObjectExtension_failsValidation() {
		val schema = schemaOf("type Query { f(a: Foo): Int } input Foo { a: Int! b: Int! } extend input Foo @oneOf")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Directive @oneOf must not be applied to an input object type extension.",
				"OneOf input field Foo.a must be nullable.",
				"OneOf input field Foo.b must be nullable.",
			),
		)
	}

	// §3.10.2 requirement 6 — a field an extension adds to a OneOf Input Object must be nullable.
	// graphql@17.0.2 gives the identical single message.
	// https://spec.graphql.org/draft/#sec-Input-Object-Extensions.Type-Validation
	@Test
	fun oneOfBaseWithNonNullFieldFromExtension_failsValidation() {
		val schema = schemaOf("type Query { f(a: Foo): Int } input Foo @oneOf { a: Int } extend input Foo { b: Int! }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("OneOf input field Foo.b must be nullable."),
		)
	}

	// §3.10.2 requirement 7 — nor may it have a default value.
	// https://spec.graphql.org/draft/#sec-Input-Object-Extensions.Type-Validation
	@Test
	fun oneOfBaseWithDefaultedFieldFromExtension_failsValidation() {
		val schema = schemaOf("type Query { f(a: Foo): Int } input Foo @oneOf { a: Int } extend input Foo { b: Int = 3 }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("OneOf input field Foo.b cannot have a default value."),
		)
	}

	@Test
	fun validSchema_reportsNoErrors() {
		val schema = schemaOf("interface I { a: Int } type Query implements I { a: Int } input In @oneOf { a: Int b: String }")

		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// The per-request pipeline validates on every request, so the result must be computed exactly once.
	@Test
	fun validate_returnsTheIdenticalListOnEveryCall() {
		val schema = schemaOf("interface I { a: Int b: Int } type Query implements I { a: Int }")

		assertSame(actual = schema.validate(), expected = schema.validate())
	}

	// Tier 3 — the assert form throws, carrying the very errors `validate` reports. graphql-js flattens here
	// only because `GraphQLError[]` is not something its `Error` can carry; `GErrorException` carries a list
	// natively, and flattening would throw away the nodes that give each error its excerpt and caret.
	@Test
	fun assertValid_throwsCarryingEveryError() {
		val schema = schemaOf("type Query { x: Int } input In @oneOf { a: Int! b: Int = 1 }")
		val exception = assertFailsWith<GErrorException> { schema.assertValid() }

		assertEquals(
			actual = exception.errors.map { it.message },
			expected = listOf(
				"OneOf input field In.a must be nullable.",
				"OneOf input field In.b cannot have a default value.",
			),
		)
		assertSame(actual = exception.errors, expected = schema.validate())
	}

	@Test
	fun assertValid_acceptsValidSchema() {
		schemaOf("type Query { x: Int }").assertValid()
	}

	@Test
	fun missingQueryRootType_failsValidation() {
		val schema = schemaOf("type Foo { x: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Query root type must be provided."),
		)
	}

	// One object type may not serve as two root operation types: a client could not tell which operation a
	// selection belongs to.
	@Test
	fun oneObjectTypeAsTwoRootOperationTypes_failsValidation() {
		val schema = schemaOf("schema { query: Q mutation: Q } type Q { x: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("All root types must be different, \"Q\" type is used as query and mutation root types."),
		)
	}

	// Three operations sharing one type list with a serial comma, as graphql-js's `andList` renders them.
	@Test
	fun oneObjectTypeAsThreeRootOperationTypes_failsValidation() {
		val schema = schemaOf("schema { query: Q mutation: Q subscription: Q } type Q { x: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("All root types must be different, \"Q\" type is used as query, mutation, and subscription root types."),
		)
	}

	@Test
	fun mutationAndSubscriptionSharingOneObjectType_failsValidation() {
		val schema = schemaOf("schema { query: Q mutation: M subscription: M } type Q { x: Int } type M { y: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("All root types must be different, \"M\" type is used as mutation and subscription root types."),
		)
	}

	// Only a declaration that resolves to an object type can collide, so naming one enum twice reports two
	// "must be Object type" errors and no collision.
	@Test
	fun oneNonObjectTypeAsTwoRootOperationTypes_reportsOnlyTheObjectTypeProblems() {
		val schema = schemaOf("schema { query: E mutation: E } enum E { A }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Query root type must be Object type, it cannot be E.",
				"Mutation root type must be Object type if provided, it cannot be E.",
			),
		)
	}

	// Root operation types are checked before anything else, so a collision precedes every type problem.
	@Test
	fun rootOperationTypeCollision_isReportedBeforeTypeProblems() {
		val schema = schemaOf("schema { query: Q mutation: Q } type Q { __x: Int }")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"All root types must be different, \"Q\" type is used as query and mutation root types.",
				"Name \"__x\" must not begin with \"__\", which is reserved by GraphQL introspection.",
			),
		)
	}

	@Test
	fun emptyObjectType_failsValidation() {
		val schema = schemaOf("type Query { x: Int } type Obj")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type Obj must define one or more fields."),
		)
	}

	@Test
	fun emptyInterfaceType_failsValidation() {
		val schema = schemaOf("type Query { x: Int } interface Iface")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type Iface must define one or more fields."),
		)
	}

	@Test
	fun emptyInputObjectType_failsValidation() {
		val schema = schemaOf("type Query { x: Int } input In")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Input Object type In must define one or more fields."),
		)
	}

	// "A Union type must include one or more unique member types." — the empty half of §3.8.1.
	// https://spec.graphql.org/draft/#sec-Unions.Type-Validation
	@Test
	fun emptyUnionType_failsValidation() {
		val schema = schemaOf("type Query { x: Int } union Un")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Union type Un must define one or more member types."),
		)
	}

	// "An Enum type must define one or more unique enum values." — the "one or more" half of §3.9.3.
	// https://spec.graphql.org/draft/#sec-Enums.Type-Validation
	@Test
	fun emptyEnumType_failsValidation() {
		val schema = schemaOf("type Query { x: Int } enum En")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Enum type En must define one or more values."),
		)
	}

	@Test
	fun emptyQueryRootType_failsValidation() {
		val schema = schemaOf("type Query")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Type Query must define one or more fields."),
		)
	}

	// Upstream reports the missing member before the interface problems of the very same type.
	@Test
	fun emptyType_reportsMissingFieldsBeforeInterfaceProblems() {
		val schema = schemaOf("type Query { x: Int } interface I { a: Int } type T implements I")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf(
				"Type T must define one or more fields.",
				"Interface field I.a expected but T does not provide it.",
			),
		)
	}

	// "The subscription root operation type … must be an Object type." Only the query and mutation halves of §3.3.1's
	// object-type rule were pinned; this closes the subscription hole. graphql@17.0.2 emits the identical string.
	// https://spec.graphql.org/draft/#sec-Root-Operation-Types
	@Test
	fun nonObjectSubscriptionRootType_failsValidation() {
		val schema = schemaOf("schema { query: Q subscription: U } type Q { a: Int } union U = Q")

		assertEquals(
			actual = schema.validate().map { it.message },
			expected = listOf("Subscription root type must be Object type if provided, it cannot be U."),
		)
	}

	@Test
	fun validationErrors_carryTheOffendingNode() {
		val schema = schemaOf("type Query { x: Int } input In @oneOf { a: Int! }")

		assertTrue(schema.validate().single().nodes.isNotEmpty(), "expected the error to point at the offending node")
	}
}
