package testing

import io.fluidsonic.graphql.GBooleanValue
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GOperationDefinition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// GraphQL Spec — Directives
// https://spec.graphql.org/draft/#sec-Language.Directives
class DirectiveTests {

	// The `Arguments?` of `Directive : @ Name Arguments?` is optional, so a directive written without an argument list
	// must parse and carry no arguments at all.
	@Test
	fun testDirectiveWithoutArgs() {
		val doc = GDocument.parse("{ field @onField }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val field = op.selectionSet.selections.single() as GFieldSelection
		assertEquals(1, field.directives.size)
		val directive = field.directives.single()
		assertEquals("onField", directive.name)
		assertTrue(directive.arguments.isEmpty(), "expected no arguments but got: ${directive.arguments}")
	}

	@Test
	fun testDirectiveWithArgs() {
		val doc = GDocument.parse("{ field @skip(if: false) }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val field = op.selectionSet.selections.single() as GFieldSelection
		val directive = field.directives.single()
		assertEquals(1, directive.arguments.size)
		val arg = directive.arguments.single()
		assertEquals("if", arg.name)
		val boolVal = arg.value as GBooleanValue
		assertFalse(boolVal.value)
	}

	@Test
	fun testMultipleDirectives() {
		val doc = GDocument.parse("{ field @foo @bar }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val field = op.selectionSet.selections.single() as GFieldSelection
		assertEquals(2, field.directives.size)
		assertEquals("foo", field.directives[0].name)
		assertEquals("bar", field.directives[1].name)
	}

	// https://spec.graphql.org/draft/#sec-Language.Directives.Directive-Order-Is-Significant
	@Test
	fun testDirectiveOrderPreserved() {
		val doc = GDocument.parse("{ field @first @second @third }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val field = op.selectionSet.selections.single() as GFieldSelection
		assertEquals(3, field.directives.size)
		assertEquals("first", field.directives[0].name)
		assertEquals("second", field.directives[1].name)
		assertEquals("third", field.directives[2].name)
	}
}
