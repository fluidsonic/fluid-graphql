package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GValidationRule
import io.fluidsonic.graphql.MaxIntrospectionDepthRule
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals

// Every count and threshold here was measured against graphql-js 17.0.2's `MaxIntrospectionDepthRule`.
class MaxIntrospectionDepthRuleTest {

	@Test
	fun testAcceptsDocumentWithoutIntrospection() {
		assertMessages(document = "{ id pet { __typename } }", expected = emptyList())
	}

	@Test
	fun testAcceptsNestingBelowTheLimit() {
		assertMessages(document = "{ __schema { types { name } } }", expected = emptyList())
		assertMessages(document = "{ __schema { types { fields { type { name } } } } }", expected = emptyList())
		assertMessages(document = "{ __schema { types { fields { type { fields { type { name } } } } } } }", expected = emptyList())
	}

	@Test
	fun testRejectsNestingAtTheLimit() {
		assertMessages(
			document = "{ __schema { types { fields { type { fields { type { fields { type { name } } } } } } } } }",
			expected = listOf(message),
		)
	}

	@Test
	fun testCountsInterfacesPossibleTypesAndInputFields() {
		for (fieldName in listOf("fields", "interfaces", "possibleTypes", "inputFields")) {
			assertMessages(
				document = "{ __schema { types { $fieldName { type { $fieldName { type { $fieldName { type { name } } } } } } } } }",
				expected = listOf(message),
				message = "'$fieldName' must count toward introspection depth.",
			)
		}
	}

	@Test
	fun testMixesCountedFieldNamesOnOnePath() {
		assertMessages(
			document = "{ __schema { types { fields { type { interfaces { possibleTypes { name } } } } } } }",
			expected = listOf(message),
		)
		assertMessages(
			document = "{ __schema { types { fields { type { interfaces { name } } } } } }",
			expected = emptyList(),
		)
	}

	@Test
	fun testExemptsOfTypeAtAnyDepth() {
		val deeplyNestedOfType = (1..20).fold("name") { inner, _ -> "ofType { $inner }" }

		assertMessages(document = "{ __schema { types { $deeplyNestedOfType } } }", expected = emptyList())
		assertMessages(
			document = "{ __schema { types { fields { type { fields { type { $deeplyNestedOfType } } } } } } }",
			expected = emptyList(),
		)
	}

	@Test
	fun testExemptsArgsAndEnumValues() {
		assertMessages(
			document = "{ __schema { types { fields { args { type { fields { args { type { name } } } } } } } } }",
			expected = emptyList(),
		)
		assertMessages(document = "{ __schema { types { enumValues { name } } } }", expected = emptyList())
	}

	@Test
	fun testCountsDepthPerPathRatherThanPerDocument() {
		assertMessages(
			document = "{ __schema { types { fields { type { interfaces { name } } } interfaces { possibleTypes { name } } } } }",
			expected = emptyList(),
		)
	}

	@Test
	fun testCountsThroughTypeField() {
		assertMessages(
			document = "{ __type(name: \"Dog\") { fields { type { fields { type { fields { type { name } } } } } } } }",
			expected = listOf(message),
		)
	}

	@Test
	fun testFollowsFragmentSpreads() {
		assertMessages(
			document = """
				{ __schema { types { ...outer } } }
				fragment outer on __Type { fields { type { ...inner } } }
				fragment inner on __Type { fields { type { fields { type { name } } } } }
			""".trimIndent(),
			expected = listOf(message),
		)
	}

	@Test
	fun testFollowsInlineFragments() {
		assertMessages(
			document = "{ __schema { types { ... on __Type { fields { type { ... on __Type { fields { type { fields { type { name } } } } } } } } } } }",
			expected = listOf(message),
		)
	}

	@Test
	fun testFollowsTheSameFragmentInSiblingBranches() {
		assertMessages(
			document = """
				{ __schema { types { ...shallow interfaces { ...shallow } } } }
				fragment shallow on __Type { fields { type { name } } }
			""".trimIndent(),
			expected = emptyList(),
		)
	}

	// A recursive fragment must not make the depth walk loop; `FragmentCycleDetectionRule` owns that error.
	@Test
	fun testToleratesRecursiveFragment() {
		assertMessages(
			document = """
				{ __schema { types { ...recursive } } }
				fragment recursive on __Type { fields { type { ...recursive } } }
			""".trimIndent(),
			expected = emptyList(),
		)
	}

	// An undefined fragment is owned by `FragmentSelectionExistenceRule`.
	@Test
	fun testToleratesUndefinedFragment() {
		assertMessages(document = "{ __schema { types { ...missing } } }", expected = emptyList())
	}

	@Test
	fun testReportsOncePerIntrospectionRootField() {
		assertMessages(
			document = """
				query First { __schema { types { fields { type { fields { type { fields { type { name } } } } } } } } }
				query Second { __schema { types { fields { type { fields { type { fields { type { name } } } } } } } } }
			""".trimIndent(),
			expected = listOf(message, message),
		)
		assertMessages(
			document = "{ a: __schema { types { fields { type { fields { type { fields { type { name } } } } } } } } " +
				"b: __schema { types { name } } }",
			expected = listOf(message),
		)
	}

	// The error condemns the whole subtree, so a nested `__schema` — which the rule matches by name alone — is not
	// reported a second time.
	@Test
	fun testReportsOnlyTheOutermostOverDeepIntrospectionField() {
		assertMessages(
			document = "{ __schema { types { fields { type { fields { type { fields { type { " +
				"__schema { types { fields { type { fields { type { fields { type { name } } } } } } } } " +
				"} } } } } } } } }",
			expected = listOf(message),
		)
	}

	@Test
	fun testReportsAtTheIntrospectionFieldIncludingItsAlias() {
		assertValidationRule(
			rule = ::MaxIntrospectionDepthRule,
			errors = listOf(
				"""
					Maximum introspection depth exceeded

					<document>:2:3
					1 | {
					2 |   everything: __schema {
					  |   ^
					3 |     types {
				""",
			),
			document = """
				|{
				|  everything: __schema {
				|    types {
				|      fields { type { fields { type { fields { type { name } } } } } }
				|    }
				|  }
				|}
			""",
			schema = SCHEMA,
		)
	}

	private fun assertMessages(document: String, expected: List<String>, message: String? = null) {
		val actual = GDocument.parse(document).valueOrThrow()
			.validate(schema, rules = listOf(rule), maxErrors = Int.MAX_VALUE)
			.map { it.message }

		assertEquals(actual = actual, expected = expected, message = message)
	}

	private companion object {

		const val message = "Maximum introspection depth exceeded"

		// A callable reference SAM-converts only in a call-argument position, so naming the interface is required here.
		val rule = GValidationRule(::MaxIntrospectionDepthRule)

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
