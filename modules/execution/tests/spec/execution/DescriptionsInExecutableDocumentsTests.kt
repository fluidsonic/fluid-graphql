package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

// GraphQL Spec — Descriptions
// https://spec.graphql.org/draft/#sec-Descriptions
class DescriptionsInExecutableDocumentsTests {

	// The section's only MUST-strength sentence: "Descriptions in GraphQL executable documents are purely for
	// documentation purposes. They MUST NOT affect the execution, validation, or response of a GraphQL document."
	//
	// Both documents go through the validating `execute(documentSource)` overload, so the assertion covers validation
	// as well as execution — and the two results must equal each other AND the expected response, since mutual
	// equality alone would pass if the description broke both.
	@Test
	fun testDescriptionsDoNotAffectExecutionValidationOrResponse() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("greeting" of String) {
					resolve { "hi" }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)

		val described = executor.execute("\"op description\"\nquery Q { greeting }")
		val plain = executor.execute("query Q { greeting }")

		assertEquals(actual = described.errors, expected = emptyList())
		assertEquals(actual = plain.errors, expected = emptyList())
		assertEquals(actual = described.valueWithoutErrorsOrThrow(), expected = plain.valueWithoutErrorsOrThrow())
		assertEquals(actual = described.valueWithoutErrorsOrThrow(), expected = mapOf("greeting" to "hi"))
	}
}
