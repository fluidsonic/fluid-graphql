/*
 * §3.10.4.1 states TWO requirements, not one: the exactly-one check happens "prior to construction of the coerced
 * map", and "the resulting coerced map must have exactly one entry, whose value is not null".
 *
 * `coerceOneOfValue` implements the first, over the literal, and so rejects every shape whose *written* form already
 * violates the constraint. The second is reachable only when a field's own coercion turns a written, non-null value
 * into `null` — which a custom `coerceInputLiteral` can do. `VariableInputConverter` has always checked the coerced
 * map on its path; this file drives the literal path's equivalent.
 */
package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.coerceInputLiteral
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.type
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

// https://spec.graphql.org/draft/#sec-OneOf-Input-Objects.Input-Coercion
class OneOfCoercedMapTests {

	private val schema = GraphQL.schema {
		val Nulling by type
		val OneOfInput by type

		// A written, non-null literal whose coercion answers `null`, which is the only way to reach the
		// coerced-map check: everything else is already refused on the literal.
		Scalar(Nulling) {
			coerceInputLiteral { null }
		}

		InputObject(OneOfInput) {
			directive("oneOf")

			argument("a" of Nulling)
			argument("b" of Nulling)
		}

		Query {
			field("f" of String) {
				argument("input" of OneOfInput)
				resolve { "resolved" }
			}
		}
	}

	@Test
	fun testCoercedMapWithANullValueIsRejected() = runTest {
		val executor = GExecutor.default(schema = schema)
		val result = executor.execute(GDocument.parse("""{ f(input: { a: "written" }) }""").valueOrThrow())

		assertEquals(actual = result.errors.size, expected = 1, message = "expected exactly one error but got: ${result.errors}")
		assertEquals(
			actual = result.errors.single().message,
			expected = "Within OneOf Input Object type \"OneOfInput\", exactly one field must be specified, " +
				"and the value for that field must be non-null.",
		)
	}
}
