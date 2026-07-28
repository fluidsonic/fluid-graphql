package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GValidationRule
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.validate
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

// Pipeline-level assertions for the two introspection-limiting rules ported from graphql-js:
// `MaxIntrospectionDepthRule`, which ships inside `GValidationRule.specified`, and
// `NoSchemaIntrospectionCustomRule`, which does not.
//
// The highest-value assertion here is `testCanonicalIntrospectionQueryValidates`: a default-on depth rule that
// rejects `getIntrospectionQuery()` would break GraphiQL and every codegen tool for every consumer.
class IntrospectionLimitingTests {

	@Test
	fun testCanonicalIntrospectionQueryValidates() {
		val document = GDocument.parse(introspectionQuery.trimMargin()).valueOrThrow()

		assertEquals(actual = document.validate(schema), expected = emptyList())
	}

	@Test
	fun testIntrospectionBelowTheDepthLimitIsAccepted() {
		assertEquals(actual = validateNestedFields(nesting = 0), expected = emptyList())
		assertEquals(actual = validateNestedFields(nesting = 1), expected = emptyList())
		assertEquals(actual = validateNestedFields(nesting = 2), expected = emptyList())
	}

	@Test
	fun testIntrospectionAtTheDepthLimitIsRejected() {
		assertEquals(actual = validateNestedFields(nesting = 3), expected = listOf(maximumDepthMessage))
		assertEquals(actual = validateNestedFields(nesting = 4), expected = listOf(maximumDepthMessage))
	}

	@Test
	fun testOfTypeIsExemptFromDepthLimitingAtAnyDepth() {
		val innermost = "name"
		val document = (1..20).fold(innermost) { inner, _ -> "ofType { $inner }" }
			.let { "{ __schema { types { $it } } }" }

		assertEquals(actual = validateWithDefaultRules(document), expected = emptyList())
	}

	@Test
	fun testSpecifiedRulesDoNotForbidSchemaIntrospection() {
		assertEquals(actual = validateWithDefaultRules("{ __schema { types { name } } }"), expected = emptyList())
		assertEquals(
			actual = validateWithDefaultRules("{ __type(name: \"Dog\") { name } }"),
			expected = emptyList(),
		)
	}

	@Test
	fun testNoSchemaIntrospectionRuleFlagsEveryFieldOfAnIntrospectionType() {
		assertEquals(
			actual = validateWithNoSchemaIntrospection("{ __schema { types { name } } }"),
			expected = listOf(
				"GraphQL introspection has been disabled, but the requested query contained the field \"__schema\".",
				"GraphQL introspection has been disabled, but the requested query contained the field \"types\".",
			),
		)
		assertEquals(
			actual = validateWithNoSchemaIntrospection("{ __type(name: \"Dog\") { name } }"),
			expected = listOf("GraphQL introspection has been disabled, but the requested query contained the field \"__type\"."),
		)
	}

	@Test
	fun testNoSchemaIntrospectionRuleStillResolvesTypename() {
		assertEquals(actual = validateWithNoSchemaIntrospection("{ __typename id }"), expected = emptyList())
		assertEquals(actual = validateWithNoSchemaIntrospection("{ pet { __typename } }"), expected = emptyList())
	}

	// Pins the limitation documented on `GValidationRule.noSchemaIntrospection`: the rule reports introspection, it does
	// not disable it. `GExecutor` validates with `GValidationRule.specified` alone, `execute(document = …)` skips
	// validation entirely, and both the validation-side field lookup (`GSchema.fieldDefinition`) and the executor
	// (`DefaultFieldSelectionExecutor`) resolve `__schema` and `__type` by name regardless of any rule.
	@Test
	fun testNoSchemaIntrospectionRuleDoesNotStopTheExecutor() = runTest {
		val document = GDocument.parse("{ __schema { queryType { name } } }").valueOrThrow()

		assertEquals(
			actual = validateWithNoSchemaIntrospection("{ __schema { queryType { name } } }").size,
			expected = 2,
			message = "The rule must report the document it is passed.",
		)

		val executor = GExecutor.default(schema = schema)

		assertEquals(
			actual = executor.serializeResult(executor.execute(document)),
			expected = mapOf("data" to mapOf("__schema" to mapOf("queryType" to mapOf("name" to "Query")))),
			message = "The rule cannot reach the executor, so introspection still executes.",
		)
	}

	private fun validateWithNoSchemaIntrospection(document: String): List<String> = GDocument.parse(document).valueOrThrow()
		.validate(schema, rules = GValidationRule.specified + GValidationRule.noSchemaIntrospection)
		.map { it.message }

	private fun validateNestedFields(nesting: Int): List<String> {
		val innermost = "name"
		val selection = (1..nesting).fold(innermost) { inner, _ -> "fields { type { $inner } }" }

		return validateWithDefaultRules("{ __schema { types { $selection } } }")
	}

	private fun validateWithDefaultRules(document: String): List<String> = GDocument.parse(document).valueOrThrow().validate(schema).map { it.message }

	private companion object {

		const val maximumDepthMessage = "Maximum introspection depth exceeded"

		val schema = GSchema.parse(
			"""
			|type Query {
			|	id: ID!
			|	pet: Pet
			|}
			|
			|interface Named {
			|	name: String!
			|}
			|
			|type Dog implements Named {
			|	name: String!
			|	barks: Boolean!
			|}
			|
			|type Cat implements Named {
			|	name: String!
			|	meows: Boolean!
			|}
			|
			|union Pet = Dog | Cat
			|
			|enum Size {
			|	SMALL
			|	LARGE
			|}
			|
			|input Filter {
			|	size: Size
			|}
			""".trimMargin(),
		).valueOrThrow()
	}
}
