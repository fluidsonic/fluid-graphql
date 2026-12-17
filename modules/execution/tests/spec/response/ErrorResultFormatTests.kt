package testing

import io.fluidsonic.graphql.GError
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// GraphQL Spec — Error Result Format
// https://spec.graphql.org/draft/#sec-Errors.Error-Result-Format
class ErrorResultFormatTests {

	// "should contain an entry with the key `locations`". An error raised inside a field resolver knows nothing of
	// the document, so the executor attaches the field selection it failed at. graphql@17.0.2 reports
	// line 2, column 3 for this two-line source.
	@Test
	fun testExecutionErrorCarriesLocations() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("failing" of String) {
					resolve { GError(message = "boom").throwException() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{\n  failing\n}"))

		val firstError = (result["errors"] as List<*>).first() as Map<*, *>
		assertEquals(actual = firstError["locations"], expected = listOf(mapOf("line" to 2, "column" to 3)))
		assertEquals(actual = firstError["path"], expected = listOf("failing"))
	}

	// Output coercion raises its error from the coercer rather than from the resolver, and must carry the same
	// location. graphql@17.0.2 reports line 2, column 3 here too.
	@Test
	fun testOutputCoercionErrorCarriesLocations() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("num" of Int) { resolve { "not a number" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{\n  num\n}"))

		val firstError = (result["errors"] as List<*>).first() as Map<*, *>
		assertEquals(actual = firstError["locations"], expected = listOf(mapOf("line" to 2, "column" to 3)))
		assertEquals(actual = firstError["path"], expected = listOf("num"))
	}

	// A field's location is the location of the *field* — which begins at its alias, not at the field's name.
	// graphql@17.0.2 reports line 1, column 3 for `{ aliasedRequired: required }`, the alias's column.
	@Test
	fun testLocationAnchorsAtTheAliasNotTheFieldName() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("required" of !String) { resolve { null } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ aliasedRequired: required }"))

		val firstError = (result["errors"] as List<*>).first() as Map<*, *>
		assertEquals(actual = firstError["locations"], expected = listOf(mapOf("line" to 1, "column" to 3)))
		assertEquals(actual = firstError["path"], expected = listOf("aliasedRequired"))
	}

	// Counter Example 213 — an error carries nothing beyond the four entries the section defines, on both an
	// execution error and a request error.
	@Test
	fun testErrorHasNoEntriesBeyondTheSpecifiedFour() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("bad" of String) {
					resolve { GError(message = "boom").throwException() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val permitted = setOf("message", "locations", "path", "extensions")

		for (documentSource in listOf("{ bad }", "{ {")) {
			val errors = executor.serializeResult(executor.execute(documentSource))["errors"] as List<*>
			assertTrue(errors.isNotEmpty(), "expected errors for `$documentSource`")

			for (error in errors) {
				val keys = (error as Map<*, *>).keys
				assertTrue(keys.all { it in permitted }, "unexpected error entry in $keys for `$documentSource`")
				assertTrue((error["message"] as String).isNotBlank(), "'message' must describe the error: $error")
			}
		}
	}
}
