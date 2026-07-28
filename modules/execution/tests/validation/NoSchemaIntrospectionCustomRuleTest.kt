package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GValidationRule
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals

// Every count and message here was measured against graphql-js 17.0.2's `NoSchemaIntrospectionCustomRule`.
class NoSchemaIntrospectionCustomRuleTest {

	@Test
	fun testAcceptsOrdinaryFields() {
		assertMessages(document = "{ id pet { name } }", expected = emptyList())
	}

	@Test
	fun testAcceptsTypename() {
		assertMessages(document = "{ __typename }", expected = emptyList())
		assertMessages(document = "{ pet { __typename name } }", expected = emptyList())
	}

	@Test
	fun testRejectsEveryFieldTypedByAnIntrospectionType() {
		assertMessages(
			document = "{ __schema { types { name } } }",
			expected = listOf(messageFor("__schema"), messageFor("types")),
		)
		assertMessages(
			document = "{ __schema { types { fields { name } } } }",
			expected = listOf(messageFor("__schema"), messageFor("types"), messageFor("fields")),
		)
		assertMessages(
			document = "{ __schema { queryType { name } } }",
			expected = listOf(messageFor("__schema"), messageFor("queryType")),
		)
	}

	@Test
	fun testRejectsTypeField() {
		assertMessages(document = "{ __type(name: \"Dog\") { name } }", expected = listOf(messageFor("__type")))
	}

	// `__schema.__typename` is a `String`, so only the enclosing `__schema` is reported.
	@Test
	fun testAcceptsTypenameOnAnIntrospectionType() {
		assertMessages(document = "{ __schema { __typename } }", expected = listOf(messageFor("__schema")))
	}

	@Test
	fun testReachesFieldsThroughFragments() {
		assertMessages(
			document = """
				{ __schema { types { ...typeParts } } }
				fragment typeParts on __Type { name }
			""".trimIndent(),
			expected = listOf(messageFor("__schema"), messageFor("types")),
		)
	}

	// A field the schema does not define has no type to judge; `FieldSelectionExistenceRule` owns that error.
	@Test
	fun testIgnoresNonexistentFields() {
		assertMessages(document = "{ nonexistent }", expected = emptyList())
	}

	@Test
	fun testNamesTheFieldRatherThanItsAlias() {
		assertValidationRule(
			rule = GValidationRule.noSchemaIntrospection,
			errors = listOf(
				"""
					GraphQL introspection has been disabled, but the requested query contained the field "__schema".

					<document>:1:3
					1 | { everything: __schema { queryType { name } } }
					  |   ^
				""",
				"""
					GraphQL introspection has been disabled, but the requested query contained the field "queryType".

					<document>:1:26
					1 | { everything: __schema { queryType { name } } }
					  |                          ^
				""",
			),
			document = "|{ everything: __schema { queryType { name } } }",
			schema = SCHEMA,
		)
	}

	private fun assertMessages(document: String, expected: List<String>) {
		val actual = GDocument.parse(document).valueOrThrow()
			.validate(schema, rules = listOf(GValidationRule.noSchemaIntrospection), maxErrors = Int.MAX_VALUE)
			.map { it.message }

		assertEquals(actual = actual, expected = expected)
	}

	private companion object {

		fun messageFor(fieldName: String) = "GraphQL introspection has been disabled, but the requested query contained the field \"$fieldName\"."

		const val SCHEMA = """
			|type Query {
			|	id: ID!
			|	pet: Dog
			|}
			|
			|type Dog {
			|	name: String!
			|}
		"""

		val schema = GSchema.parse(SCHEMA.trimMargin()).valueOrThrow()
	}
}
