package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GIntValue
import io.fluidsonic.graphql.GNamedTypeRef
import io.fluidsonic.graphql.GNode
import io.fluidsonic.graphql.GNonNullTypeRef
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GVariableRef
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// GraphQL Spec — Variables
// https://spec.graphql.org/draft/#sec-Language.Variables
// https://spec.graphql.org/draft/#Variable
// https://spec.graphql.org/draft/#VariablesDefinition
class VariableTests {

	@Test
	fun testSimpleVariable() {
		val doc = GDocument.parse("query Q(\$x: Int) { f(a: \$x) }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(1, op.variableDefinitions.size)
		val varDef = op.variableDefinitions.single()
		assertEquals("x", varDef.name)
		val namedType = varDef.type as GNamedTypeRef
		assertEquals("Int", namedType.name)
	}

	@Test
	fun testVariableWithDefault() {
		val doc = GDocument.parse("query Q(\$x: Int = 5) { f(a: \$x) }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val varDef = op.variableDefinitions.single()
		assertNotNull(varDef.defaultValue)
		val defaultVal = varDef.defaultValue as GIntValue
		assertEquals("5", defaultVal.value)
	}

	@Test
	fun testVariableNoDefault() {
		val doc = GDocument.parse("query Q(\$x: String) { f }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val varDef = op.variableDefinitions.single()
		assertNull(varDef.defaultValue)
	}

	@Test
	fun testVariableInArgument() {
		val doc = GDocument.parse("query Q(\$x: Int) { f(a: \$x) }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val field = op.selectionSet.selections.single() as GFieldSelection
		val arg = field.arguments.single()
		val varRef = arg.value as GVariableRef
		assertEquals("x", varRef.name)
	}

	@Test
	fun testNonNullVariableType() {
		val doc = GDocument.parse("query Q(\$x: Int!) { f }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val varDef = op.variableDefinitions.single()
		val nonNullType = varDef.type as GNonNullTypeRef
		val namedType = nonNullType.nullableRef as GNamedTypeRef
		assertEquals("Int", namedType.name)
	}

	// https://spec.graphql.org/draft/#VariableDefinition
	@Test
	fun testVariableWithDescription() {
		val doc = GDocument.parse("query Q(\"the var\" \$x: Int) { f }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		assertEquals(expected = "the var", actual = op.variableDefinitions.single().description)
	}

	// https://spec.graphql.org/draft/#VariableDefinition
	@Test
	fun testVariableWithDescriptionAndDefaultAndDirective() {
		val doc = GDocument.parse("query Q(\"the var\" \$x: Int = 3 @deprecated) { f }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val varDef = op.variableDefinitions.single()
		assertEquals(expected = "the var", actual = varDef.description)
		assertEquals(expected = "3", actual = (varDef.defaultValue as GIntValue).value)
		assertEquals(expected = "deprecated", actual = varDef.directives.single().name)
	}

	// https://spec.graphql.org/draft/#VariableDefinition
	@Test
	fun testPrintsVariableWithDescription() {
		val doc = GDocument.parse("query Q(\"the var\" \$x: Int) { f }").valueWithoutErrorsOrThrow()

		assertEquals(
			actual = GNode.print(doc),
			expected = "query Q(\n\t\"the var\"\n\t\$x: Int\n) {\n\tf\n}",
		)
	}

	// `VariablesDefinition : ( VariableDefinition+ )` — the `+` forbids an empty list.
	// https://spec.graphql.org/draft/#sec-Language.Variables
	// https://spec.graphql.org/draft/#VariablesDefinition
	@Test
	fun testRejectsEmptyVariablesDefinition() {
		assertTrue(GDocument.parse("query Q() { f }").errors.isNotEmpty(), "`query Q()` must be a syntax error.")
	}

	// `DefaultValue : = ValueConst` — a variable is never a `ValueConst`, at any nesting depth. Each form below
	// exercises a different `parseValue` recursion: top level, inside a list, inside an input object.
	// https://spec.graphql.org/draft/#sec-Language.Variables
	// https://spec.graphql.org/draft/#DefaultValue
	@Test
	fun testDefaultValueRejectsAVariable() {
		for (source in listOf(
			"query Q(\$x: Int, \$y: Int = \$x) { f }",
			"query Q(\$y: [Int] = [\$x]) { f }",
			"query Q(\$y: I = {a: \$x}) { f }",
		)) {
			assertTrue(GDocument.parse(source).errors.isNotEmpty(), "A variable must not be accepted in: $source")
		}
	}
}
