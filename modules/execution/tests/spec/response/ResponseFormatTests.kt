package testing

import io.fluidsonic.graphql.GError
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GResult
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.Object
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.isNotEmpty
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.type
import io.fluidsonic.graphql.value
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// GraphQL Spec — Response
// https://spec.graphql.org/draft/#sec-Response
// https://spec.graphql.org/draft/#sec-Response-Format
// https://spec.graphql.org/draft/#sec-Execution-Result
// https://spec.graphql.org/draft/#sec-Errors.Error-Result-Format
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

	// §7's umbrella sentence: a request that fails part-way answers a partial response *and* a list of errors,
	// with the errored position replaced by null.
	// https://spec.graphql.org/draft/#sec-Response
	@Test
	fun testPartialSuccessHasDataAndErrors() = runTest {
		val executor = GExecutor.default(schema = partialFailureSchema)
		val result = executor.serializeResult(executor.execute("{ good bad }"))

		assertTrue(result.containsKey("data"))
		assertTrue(result.containsKey("errors"))
		val data = result["data"] as Map<*, *>
		assertEquals(actual = data["good"], expected = "ok")
		// Present-and-null, not absent: `assertNull` alone passes for a missing key too.
		assertTrue(data.containsKey("bad"), "the errored position must be present as null, not absent: $data")
		assertNull(data["bad"])
	}

	// The Note on the execution result asks for "errors" before "data" when both are present, and
	// graphql@17.0.2 emits ownKeys ['errors', 'data'].
	// https://spec.graphql.org/draft/#sec-Execution-Result
	@Test
	fun testErrorsEntryPrecedesDataEntry() = runTest {
		val executor = GExecutor.default(schema = partialFailureSchema)
		val result = executor.serializeResult(executor.execute("{ good bad }"))

		assertEquals(actual = result.keys.toList(), expected = listOf("errors", "data"))
	}

	// "If the `errors` entry is present, it must not be empty."
	// https://spec.graphql.org/draft/#sec-Execution-Result
	@Test
	fun testErrorsEntryIsNonEmptyWhenPresent() = runTest {
		val executor = GExecutor.default(schema = partialFailureSchema)
		val result = executor.serializeResult(executor.execute("{ good bad }"))

		assertTrue((result["errors"] as List<*>).isNotEmpty())

		// An empty "errors" list is unrepresentable in the first place: a failure without errors is refused.
		val exception = assertFailsWith<IllegalArgumentException> { GResult.failure(emptyList()) }
		assertEquals(actual = exception.message, expected = "'errors' must not be empty in the failure case.")
	}

	// "extensions" is the implementer's entry and this library never sets one, matching graphql@17.0.2, whose
	// `execute` emits no such key either. Pinned so that adding a response-extensions slot fails loudly.
	// https://spec.graphql.org/draft/#sec-Extensions
	@Test
	fun testSerializeResultProducesNoTopLevelExtensions() = runTest {
		val executor = GExecutor.default(schema = partialFailureSchema)

		for ((label, documentSource) in listOf("success" to "{ good }", "partial failure" to "{ good bad }", "request error" to "{ {")) {
			val result = executor.serializeResult(executor.execute(documentSource))

			assertFalse(result.containsKey("extensions"), "$label must carry no top-level 'extensions' entry but got: $result")
			assertTrue(result.keys.all { it == "data" || it == "errors" }, "$label produced an unexpected entry: ${result.keys}")
		}
	}

	// Additional entries are reserved, so the envelope has exactly the keys its shape calls for — asserting the
	// key *set* rather than presence is what detects a fourth entry.
	// https://spec.graphql.org/draft/#sec-Additional-Entries
	@Test
	fun testResultMapContainsNoEntriesBeyondDataAndErrors() = runTest {
		val executor = GExecutor.default(schema = partialFailureSchema)

		assertEquals(actual = executor.serializeResult(executor.execute("{ good }")).keys, expected = setOf("data"))
		assertEquals(actual = executor.serializeResult(executor.execute("{ good bad }")).keys, expected = setOf("data", "errors"))
		assertEquals(actual = executor.serializeResult(executor.execute("{ {")).keys, expected = setOf("errors"))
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
		assertEquals(actual = firstError["message"], expected = "something went wrong")
		// Counter Example 213: no entry beyond the four the section defines. An execution error at a field
		// position has exactly these three, since this resolver attached no extensions.
		assertEquals(actual = firstError.keys, expected = setOf("message", "locations", "path"))
	}

	@Test
	fun testErrorObjectWithExtensionsHasFourEntries() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("failing" of String) {
					resolve { GError(message = "something went wrong", extensions = mapOf("code" to "CAN_NOT_FETCH_BY_ID")).throwException() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ failing }"))

		val firstError = (result["errors"] as List<*>).first() as Map<*, *>
		assertEquals(actual = firstError.keys, expected = setOf("message", "locations", "path", "extensions"))
		assertTrue(firstError["extensions"] is Map<*, *>, "'extensions' must be a map but was ${firstError["extensions"]}")
		assertEquals(actual = firstError["extensions"], expected = mapOf("code" to "CAN_NOT_FETCH_BY_ID"))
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
		// "positive numbers starting from 1" — pinned by value, not by key presence. graphql@17.0.2 reports
		// line 1, column 3 for this source.
		assertEquals(actual = firstError["locations"], expected = listOf(mapOf("line" to 1, "column" to 3)))
		// A parse error has no response position, so it carries no "path".
		assertEquals(actual = firstError.keys, expected = setOf("message", "locations"))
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
		// The failing element is the second of three, so its index segment must be the 0-indexed integer `1`.
		// Pinning the whole path is what tells a 0-indexed implementation apart from a 1-indexed one.
		// https://spec.graphql.org/draft/#sec-Response-Position
		assertEquals(expected = listOf("items", 1, "value"), actual = path)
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

	// Every row of the section's own value-to-JSON table, asserted on the *runtime class* of each value. A
	// value-equality assertion could not tell `kotlin.Int` from `kotlin.Long`, nor a String from a JVM enum whose
	// `toString()` happens to match.
	// https://spec.graphql.org/draft/#sec-JSON-Serialization
	// https://spec.graphql.org/draft/#sec-Serialization-Format
	@Test
	fun testResponseValuesUseTheJsonSerializationMapping() = runTest {
		val schema = GraphQL.schema {
			val Nested by type
			val Status by type

			Enum(Status) {
				value("ACTIVE")
				value("INACTIVE")
			}

			Object<ParentData>(Nested) {
				field("inner" of String) { resolve { "in" } }
			}

			Query {
				field("aString" of String) { resolve { "s" } }
				field("aBoolean" of Boolean) { resolve { true } }
				field("anInt" of Int) { resolve { 42 } }
				field("aFloat" of Float) { resolve { 1.5 } }
				field("anId" of ID) { resolve { "id-1" } }
				field("aNull" of String) { resolve { null } }
				field("aList" of List(String)) { resolve { listOf("p", "q") } }
				field("anObject" of Nested) { resolve { ParentData() } }
				field("anEnum" of Status) { resolve { "ACTIVE" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute("{ aString aBoolean anInt aFloat anId aNull aList anObject { inner } anEnum }"),
		)

		assertFalse(result.containsKey("errors"), "expected no errors but got: $result")
		val data = result["data"] as Map<*, *>

		assertEquals(actual = data["aString"]!!::class, expected = String::class)
		assertEquals(actual = data["aBoolean"]!!::class, expected = Boolean::class)
		assertEquals(actual = data["anInt"]!!::class, expected = Int::class)
		assertEquals(actual = data["aFloat"]!!::class, expected = Double::class)
		assertEquals(actual = data["anId"]!!::class, expected = String::class)
		assertTrue(data.containsKey("aNull"))
		assertNull(data["aNull"])
		assertTrue(data["aList"] is kotlin.collections.List<*>, "a list field must be a List but was ${data["aList"]}")
		assertTrue(data["anObject"] is Map<*, *>, "an object field must be a Map but was ${data["anObject"]}")
		assertEquals(actual = data["anEnum"]!!::class, expected = String::class)
		assertEquals(actual = data["anEnum"], expected = "ACTIVE")
	}

	// "the ordering of the fields in the requested selection set must be maintained".
	//
	// Asserted on the key *list*, never by map equality: Kotlin's `Map.equals` is order-insensitive, so
	// comparing against `mapOf("age" to 30, "name" to "Mark")` would pass for the very permutation this section
	// forbids and would assert nothing at all.
	// https://spec.graphql.org/draft/#sec-Serialized-Map-Ordering
	// https://spec.graphql.org/draft/#sec-Objects.Field-Ordering
	@Test
	fun testResponseEntriesAppearInRequestedOrder() = runTest {
		// Declaration order is deliberately different from every request order below.
		val schema = GraphQL.schema {
			val Nested by type

			Object<ParentData>(Nested) {
				field("x" of String) { resolve { "x" } }
				field("y" of String) { resolve { "y" } }
				field("z" of String) { resolve { "z" } }
			}

			Query {
				field("name" of String) { resolve { "Mark" } }
				field("age" of Int) { resolve { 30 } }
				field("nested" of Nested) { resolve { ParentData() } }
			}

			Mutation {
				field("name" of String) { resolve { "Mark" } }
				field("age" of Int) { resolve { 30 } }
			}
		}
		val executor = GExecutor.default(schema = schema)

		suspend fun keysOf(documentSource: String): List<*> {
			val result = executor.serializeResult(executor.execute(documentSource))
			assertFalse(result.containsKey("errors"), "expected no errors for `$documentSource` but got: $result")

			return (result["data"] as Map<*, *>).keys.toList()
		}

		// The section's own worked example: requesting `age` before `name` must not answer declaration order.
		assertEquals(actual = keysOf("{ age name }"), expected = listOf("age", "name"))

		// A nested selection set is ordered by its own request order.
		val nested = executor.serializeResult(executor.execute("{ nested { z x y } }"))
		assertEquals(actual = ((nested["data"] as Map<*, *>)["nested"] as Map<*, *>).keys.toList(), expected = listOf("z", "x", "y"))

		// A fragment spread contributes at the position of the spread.
		assertEquals(actual = keysOf("{ age ...F } fragment F on Query { name }"), expected = listOf("age", "name"))

		// CollectFields dedupes onto the *first* occurrence of a response key. graphql@17.0.2 agrees.
		assertEquals(actual = keysOf("{ name age ...F } fragment F on Query { age name }"), expected = listOf("name", "age"))

		// Serial execution is a separate code path and must order the same way.
		assertEquals(actual = keysOf("mutation { age name }"), expected = listOf("age", "name"))

		// Example № 58 / № 59 — an excluded occurrence must not claim the position. The existing exclusion tests
		// (ExecutingSelectionSetsTests.testSkipDirectiveExcludesField, ExecutingFieldsTests) only assert that the field
		// is absent, which cannot see that `name` moves to *second* rather than staying first.
		// https://spec.graphql.org/draft/#sec-Objects.Field-Ordering
		assertEquals(actual = keysOf("{ name @skip(if: true) age name }"), expected = listOf("age", "name"))
		assertEquals(actual = keysOf("{ name @include(if: false) age name }"), expected = listOf("age", "name"))
	}

	private val partialFailureSchema = GraphQL.schema {
		Query {
			field("good" of String) { resolve { "ok" } }
			field("bad" of String) {
				resolve { GError(message = "field failed").throwException() }
			}
		}
	}

	private data class ParentData(val dummy: String = "")
	private data class ItemData(val shouldFail: Boolean)
}
