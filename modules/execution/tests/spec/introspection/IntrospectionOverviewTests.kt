package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GSchema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

// GraphQL Spec — Introspection
// https://spec.graphql.org/draft/#sec-Introspection
class IntrospectionOverviewTests {

	// Examples № 102–104: the section's own worked example, asserted as one whole map so that field order and the
	// absence of any extra field are both pinned — a `contains` could satisfy neither.
	@Test
	fun example104_typeIntrospectionOfUser() = runTest {
		val schema = GSchema
			.parse("scalar Date type User { id: String name: String birthday: Date } type Query { user: User }")
			.valueWithoutErrorsOrThrow()
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
				{
				  __type(name: "User") {
				    name
				    fields {
				      name
				      type {
				        name
				      }
				    }
				  }
				}
				""".trimIndent(),
			),
		)
		assertNull(result["errors"], "the introspection query must be valid, got: ${result["errors"]}")

		assertEquals(
			actual = result["data"],
			expected = mapOf(
				"__type" to mapOf(
					"name" to "User",
					"fields" to listOf(
						mapOf("name" to "id", "type" to mapOf("name" to "String")),
						mapOf("name" to "name", "type" to mapOf("name" to "String")),
						mapOf("name" to "birthday", "type" to mapOf("name" to "Date")),
					),
				),
			),
		)
	}
}
