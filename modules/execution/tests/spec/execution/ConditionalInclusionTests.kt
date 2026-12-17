/*
 * GraphQL Spec — @skip and @include
 *
 * Both directives declare FIELD, FRAGMENT_SPREAD and INLINE_FRAGMENT, and "allow for conditional exclusion during
 * execution as described by the `if` argument". Only the FIELD location was exercised anywhere; the other two are
 * pinned here.
 *
 * The load-bearing assertion in every cell is that an excluded selection's response key is ABSENT from the data map
 * rather than present-and-null: exclusion happens during field collection, so the field never contributes a position.
 *
 * All twelve cells were measured against fluid, and match graphql@17.0.2.
 *
 * https://spec.graphql.org/draft/#sec--skip
 * https://spec.graphql.org/draft/#sec--include
 */
package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class ConditionalInclusionTests {

	private val schema = GraphQL.schema {
		Query {
			field("x" of String) { resolve { "X" } }
			field("y" of String) { resolve { "Y" } }
		}
	}

	private suspend fun data(document: String, condition: Boolean): Map<*, *> {
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute(documentSource = document, variableValues = mapOf("t" to condition)))

		assertFalse("errors" in result, "expected no errors but got: $result")

		return result["data"] as Map<*, *>
	}

	private suspend fun assertExcludedWhen(document: String, condition: Boolean) {
		val excluded = data(document = document, condition = condition)

		assertEquals(actual = excluded, expected = mapOf("y" to "Y"), message = "document: $document")
		assertFalse("x" in excluded, "an excluded selection's response key must be absent, not present-and-null: $excluded")

		val included = data(document = document, condition = !condition)

		assertEquals(actual = included, expected = mapOf("x" to "X", "y" to "Y"), message = "document: $document")
	}

	// Example № 96's shape.
	@Test
	fun testSkipOnAField() = runTest {
		assertExcludedWhen(document = "query(\$t: Boolean!) { x @skip(if: \$t) y }", condition = true)
	}

	@Test
	fun testSkipOnAFragmentSpread() = runTest {
		assertExcludedWhen(
			document = "query(\$t: Boolean!) { ...F @skip(if: \$t) y } fragment F on Query { x }",
			condition = true,
		)
	}

	@Test
	fun testSkipOnAnInlineFragment() = runTest {
		assertExcludedWhen(document = "query(\$t: Boolean!) { ... @skip(if: \$t) { x } y }", condition = true)
	}

	@Test
	fun testIncludeOnAField() = runTest {
		assertExcludedWhen(document = "query(\$t: Boolean!) { x @include(if: \$t) y }", condition = false)
	}

	@Test
	fun testIncludeOnAFragmentSpread() = runTest {
		assertExcludedWhen(
			document = "query(\$t: Boolean!) { ...F @include(if: \$t) y } fragment F on Query { x }",
			condition = false,
		)
	}

	@Test
	fun testIncludeOnAnInlineFragment() = runTest {
		assertExcludedWhen(document = "query(\$t: Boolean!) { ... @include(if: \$t) { x } y }", condition = false)
	}
}
