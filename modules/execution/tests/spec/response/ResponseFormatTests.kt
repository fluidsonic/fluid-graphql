package testing

import io.fluidsonic.graphql.GError
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.Object
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.isNotEmpty
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.type
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// GraphQL Spec — Response Format and Serialization Format
// https://spec.graphql.org/draft/#sec-Response-Format
// https://spec.graphql.org/draft/#sec-Serialization-Format
class ResponseFormatTests {

	@Test
	fun testSuccessfulResponseHasDataNoErrors() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("hello" of String) { resolve { "world" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ hello }"))

		assertTrue(result.containsKey("data"))
		assertFalse(result.containsKey("errors"))
		assertEquals(mapOf("hello" to "world"), result["data"])
	}

	@Test
	fun testRequestErrorHasErrorsNoData() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("hello" of String) { resolve { "world" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		// Invalid syntax causes a parse error
		val result = executor.serializeResult(executor.execute("{ { }"))

		assertTrue(result.containsKey("errors"))
		// A request error must omit the "data" key entirely — asserting it is null would pass either way.
		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
	}

	@Test
	fun testPartialSuccessHasDataAndErrors() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("good" of String) { resolve { "ok" } }
				field("bad" of String) {
					resolve { GError(message = "field failed").throwException() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ good bad }"))

		assertTrue(result.containsKey("data"))
		assertTrue(result.containsKey("errors"))
		val data = result["data"] as Map<*, *>
		assertEquals("ok", data["good"])
		assertNull(data["bad"])
	}

	@Test
	fun testErrorObjectHasMessage() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("failing" of String) {
					resolve { GError(message = "something went wrong").throwException() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ failing }"))

		val errors = result["errors"] as List<*>
		assertTrue(errors.isNotEmpty())
		val firstError = errors.first() as Map<*, *>
		assertTrue(firstError.containsKey("message"))
		val message = firstError["message"] as String
		assertTrue(message.isNotEmpty())
	}

	@Test
	fun testErrorObjectHasLocations() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("hello" of String) { resolve { "world" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		// Parse errors include location information.
		// https://spec.graphql.org/draft/#sec-Errors.Error-Result-Format
		val result = executor.serializeResult(executor.execute("{ { }"))

		val errors = result["errors"] as List<*>
		assertTrue(errors.isNotEmpty())
		val firstError = errors.first() as Map<*, *>
		assertTrue(firstError.containsKey("locations"))
		val locations = firstError["locations"] as List<*>
		assertTrue(locations.isNotEmpty())
		val firstLocation = locations.first() as Map<*, *>
		assertTrue(firstLocation.containsKey("line"))
		assertTrue(firstLocation.containsKey("column"))
	}

	@Test
	fun testErrorObjectHasPath() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("failing" of String) {
					resolve { GError(message = "path error").throwException() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ failing }"))

		val errors = result["errors"] as List<*>
		assertTrue(errors.isNotEmpty())
		val firstError = errors.first() as Map<*, *>
		assertTrue(firstError.containsKey("path"))
		val path = firstError["path"] as List<*>
		assertTrue(path.isNotEmpty())
	}

	@Test
	fun testPathForNestedField() = runTest {
		val schema = GraphQL.schema {
			val Parent by type

			Object<ParentData>(Parent) {
				field("child" of String) {
					resolve { GError(message = "nested error").throwException() }
				}
			}

			Query {
				field("parent" of Parent) {
					resolve { ParentData() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ parent { child } }"))

		val errors = result["errors"] as List<*>
		assertTrue(errors.isNotEmpty())
		val firstError = errors.first() as Map<*, *>
		val path = firstError["path"] as List<*>
		assertEquals(listOf("parent", "child"), path)
	}

	@Test
	fun testPathForListElement() = runTest {
		val schema = GraphQL.schema {
			val Item by type

			Object<ItemData>(Item) {
				field("value" of String) {
					resolve {
						if (it.shouldFail) {
							GError(message = "list element error").throwException()
						} else {
							"ok"
						}
					}
				}
			}

			Query {
				field("items" of List(Item)) {
					resolve { listOf(ItemData(false), ItemData(true), ItemData(false)) }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ items { value } }"))

		val errors = result["errors"] as List<*>
		assertTrue(errors.isNotEmpty())
		val firstError = errors.first() as Map<*, *>
		val path = firstError["path"] as List<*>
		// Path should contain the list field name, a numeric index, and the nested field name
		assertTrue(path.contains("items"), "Expected path to contain 'items', got: $path")
		assertTrue(path.any { it is Int }, "Expected path to contain a numeric index, got: $path")
		assertTrue(path.contains("value"), "Expected path to contain 'value', got: $path")
	}

	@Test
	fun testNullDataWhenRootNonNullFails() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("required" of !String) {
					resolve { GError(message = "non-null root error").throwException() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ required }"))

		// An execution error nullifying the root keeps the "data" key, set to null.
		assertTrue(result.containsKey("data"), "expected the 'data' key to be present but got: $result")
		assertNull(result["data"])
		assertNotNull(result["errors"])
	}

	@Test
	fun testMultipleErrors() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("firstBad" of String) {
					resolve { GError(message = "first error").throwException() }
				}
				field("secondBad" of String) {
					resolve { GError(message = "second error").throwException() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ firstBad secondBad }"))

		val errors = result["errors"] as List<*>
		assertTrue(errors.size >= 2, "Expected at least 2 errors but got ${errors.size}")
	}

	private data class ParentData(val dummy: String = "")
	private data class ItemData(val shouldFail: Boolean)
}
