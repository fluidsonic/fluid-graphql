package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GListTypeRef
import io.fluidsonic.graphql.GNamedTypeRef
import io.fluidsonic.graphql.GNonNullTypeRef
import io.fluidsonic.graphql.GOperationDefinition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

// GraphQL Spec — Type References
// https://spec.graphql.org/draft/#sec-Type-References
// https://spec.graphql.org/draft/#Type
class TypeReferenceTests {

	@Test
	fun testNamedTypeRef() {
		val doc = GDocument.parse("query Q(\$x: String) { f }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val varDef = op.variableDefinitions.single()
		val namedType = varDef.type as GNamedTypeRef
		assertEquals("String", namedType.name)
	}

	@Test
	fun testListTypeRef() {
		val doc = GDocument.parse("query Q(\$x: [String]) { f }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val varDef = op.variableDefinitions.single()
		val listType = varDef.type as GListTypeRef
		val innerType = listType.elementType as GNamedTypeRef
		assertEquals("String", innerType.name)
	}

	@Test
	fun testNonNullTypeRef() {
		val doc = GDocument.parse("query Q(\$x: String!) { f }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val varDef = op.variableDefinitions.single()
		val nonNullType = varDef.type as GNonNullTypeRef
		val innerType = nonNullType.nullableRef as GNamedTypeRef
		assertEquals("String", innerType.name)
	}

	@Test
	fun testNonNullListTypeRef() {
		val doc = GDocument.parse("query Q(\$x: [String!]!) { f }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val varDef = op.variableDefinitions.single()
		// Outermost: non-null
		val outerNonNull = varDef.type as GNonNullTypeRef
		// Inside: list
		val listType = outerNonNull.nullableRef as GListTypeRef
		// Element: non-null String
		val elementNonNull = listType.elementType as GNonNullTypeRef
		val namedType = elementNonNull.nullableRef as GNamedTypeRef
		assertEquals("String", namedType.name)
	}

	// "A Non-Null type must not wrap another Non-Null type." The grammar consumes at most one bang, so the second
	// one is a syntax error rather than a schema-validation error. graphql@17.0.2 produces the same message.
	// https://spec.graphql.org/draft/#sec-Non-Null.Type-Validation
	// https://spec.graphql.org/draft/#NonNullType
	@Test
	fun testDoubleNonNullFails() {
		val result = GDocument.parse("query Q(\$x: String!!) { f }")

		assertEquals(actual = result.errors.map { it.message }, expected = listOf("Syntax Error: Expected \"$\", found \"!\"."))
	}

	// The same rule, one layer up from the grammar: the reference model refuses the construction outright.
	// https://spec.graphql.org/draft/#sec-Non-Null.Type-Validation
	@Test
	fun testNonNullTypeRefRefusesToWrapANonNullTypeRef() {
		val exception = assertFailsWith<IllegalArgumentException> { GNonNullTypeRef(GNonNullTypeRef("String")) }

		assertEquals(actual = exception.message, expected = "Cannot create non-null type ref to non-null type: String!")
	}

	// `Type : NamedType | ListType | NonNullType` has exactly three alternatives, none of which admits a bare value
	// token — so a type position filled with an `IntValue` rather than a name is a syntax error, not a fourth,
	// implicit alternative.
	// https://spec.graphql.org/draft/#Type
	@Test
	fun testTypePositionRejectsNonTypeToken() {
		assertTrue(GDocument.parse("query Q(\$x: 5) { f }").errors.isNotEmpty())
	}
}
