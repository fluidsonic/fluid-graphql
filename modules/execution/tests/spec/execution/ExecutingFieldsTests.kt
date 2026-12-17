package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GError
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.Object
import io.fluidsonic.graphql.arguments
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.type
import io.fluidsonic.graphql.value
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// GraphQL Spec — Executing Fields
// `testNestedObjectField` is also what pins `ResolveFieldValue()`'s delivery of the parent object value, and
// `sec-Value-Resolution`'s claim that the resolver receives it.
// https://spec.graphql.org/draft/#sec-Executing-Fields
// https://spec.graphql.org/draft/#sec-Value-Resolution
// https://spec.graphql.org/draft/#ResolveFieldValue()
class ExecutingFieldsTests {

	// --- Basic field execution ---

	@Test
	fun testScalarFieldReturnsValue() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("hello" of String) { resolve { "world" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ hello }"))
		assertEquals(
			expected = mapOf("data" to mapOf("hello" to "world")),
			actual = result,
		)
	}

	@Test
	fun testNullableFieldReturnsNull() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("nullable" of String) { resolve { null } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ nullable }"))
		assertEquals(
			expected = mapOf("data" to mapOf("nullable" to null)),
			actual = result,
		)
	}

	@Test
	fun testListFieldReturnsElements() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("items" of List(String)) { resolve { listOf("a", "b", "c") } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ items }"))
		assertEquals(
			expected = mapOf("data" to mapOf("items" to listOf("a", "b", "c"))),
			actual = result,
		)
	}

	@Test
	fun testNestedObjectField() = runTest {
		val schema = GraphQL.schema {
			val Inner by type

			Object<InnerData>(Inner) {
				field("value" of String) { resolve { it.value } }
			}

			Query {
				field("inner" of Inner) {
					resolve { InnerData("nested") }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ inner { value } }"))
		assertEquals(
			expected = mapOf("data" to mapOf("inner" to mapOf("value" to "nested"))),
			actual = result,
		)
	}

	@Test
	fun testTypenameOnObjectType() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "bar" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ __typename }"))
		assertEquals(
			expected = mapOf("data" to mapOf("__typename" to "Query")),
			actual = result,
		)
	}

	@Test
	fun testTypenameOnInterface() = runTest {
		val schema = GraphQL.schema {
			val Animal by type
			val Dog by type

			Interface(Animal) {
				field("name" of String)
			}

			Object<DogData>(Dog implements Animal) {
				field("name" of String) { resolve { it.name } }
			}

			Query {
				field("animal" of Animal) {
					resolve { DogData("Rex") }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ animal { __typename name } }"))
		val animalData = (result["data"] as Map<*, *>)["animal"] as Map<*, *>
		assertEquals(expected = "Dog", actual = animalData["__typename"])
		assertEquals(expected = "Rex", actual = animalData["name"])
	}

	@Test
	fun testTypenameOnUnion() = runTest {
		val schema = GraphQL.schema {
			val SearchResult by type
			val Dog by type
			val Cat by type

			Object<DogData>(Dog) {
				field("name" of String) { resolve { it.name } }
			}

			Object<CatData>(Cat) {
				field("name" of String) { resolve { it.name } }
			}

			Union(SearchResult with Dog or Cat)

			Query {
				field("search" of SearchResult) {
					resolve { DogData("Buddy") }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute("{ search { __typename ... on Dog { name } } }"),
		)
		val searchData = (result["data"] as Map<*, *>)["search"] as Map<*, *>
		assertEquals(expected = "Dog", actual = searchData["__typename"])
		assertEquals(expected = "Buddy", actual = searchData["name"])
	}

	// --- Null propagation ---

	@Test
	fun testNullableFieldErrorBecomesNull() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("safe" of String) { resolve { "ok" } }
				field("risky" of String) {
					resolve {
						GError(message = "field error").throwException()
					}
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ safe risky }"))
		val data = result["data"] as Map<*, *>
		assertEquals(expected = "ok", actual = data["safe"])
		assertNull(data["risky"])
		assertNotNull(result["errors"])
	}

	@Test
	fun testNonNullFieldPropagatesError() = runTest {
		val schema = GraphQL.schema {
			val Parent by type

			Object<ParentData>(Parent) {
				field("nonNullChild" of !String) {
					resolve { GError(message = "non-null field error").throwException() }
				}
			}

			Query {
				field("parent" of Parent) {
					resolve { ParentData() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ parent { nonNullChild } }"))
		// Non-null field returning null propagates error to nullable parent
		val data = result["data"] as Map<*, *>
		assertNull(data["parent"])
		assertNotNull(result["errors"])
	}

	@Test
	fun testNonNullChainPropagation() = runTest {
		// A chain of non-null positions: `value` is `String!` and errors, `inner` is `Inner!` and so cannot
		// hold the resulting null either, so the null travels all the way to `data`. Verified against
		// graphql@17.0.2, which answers `data: null` here and `{"inner": null}` only when `inner` is nullable.
		// https://spec.graphql.org/draft/#sec-Handling-Execution-Errors
		val schema = GraphQL.schema {
			val Inner by type

			Object<InnerData>(Inner) {
				field("value" of !String) {
					resolve { GError(message = "chain error").throwException() }
				}
			}

			Query {
				field("inner" of !Inner) {
					resolve { InnerData("ignored") }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ inner { value } }"))

		assertTrue(result.containsKey("data"), "an execution error keeps the 'data' key: $result")
		assertNull(result["data"])
		assertNotNull(result["errors"])
	}

	@Test
	fun testPartialSuccessWithErrors() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("good" of String) { resolve { "goodValue" } }
				field("bad" of String) {
					resolve { GError(message = "bad field").throwException() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ good bad }"))
		val data = result["data"] as Map<*, *>
		assertEquals(expected = "goodValue", actual = data["good"])
		assertNull(data["bad"])
		assertNotNull(result["errors"])
	}

	// --- Aliasing ---

	@Test
	fun testAliasChangesResponseKey() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("realName" of String) { resolve { "value" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ myAlias: realName }"))
		val data = result["data"] as Map<*, *>
		assertTrue("myAlias" in data)
		assertTrue("realName" !in data)
		assertEquals(expected = "value", actual = data["myAlias"])
	}

	@Test
	fun testMultipleAliasesSameField() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("greet" of String) {
					argument("name" of String)
					resolve { "Hello, ${arguments["name"]}!" }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute("""{ a: greet(name: "Alice") b: greet(name: "Bob") }"""),
		)
		assertEquals(
			expected = mapOf("data" to mapOf("a" to "Hello, Alice!", "b" to "Hello, Bob!")),
			actual = result,
		)
	}

	// --- Skip/Include combinations ---

	@Test
	fun testSkipAndIncludeBothTrue() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "fooValue" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		// @skip(if: false) @include(if: true) → field is included
		val result = executor.serializeResult(executor.execute("{ foo @skip(if: false) @include(if: true) }"))
		val data = result["data"] as Map<*, *>
		assertEquals(expected = "fooValue", actual = data["foo"])
	}

	// Neither directive has precedence over the other: the field is queried only if the @skip condition is false *and*
	// the @include condition is true, so it is excluded here because @skip is true — not because @skip outranks
	// @include. The same exclusion would follow from @include being false with @skip absent.
	// https://spec.graphql.org/draft/#sec--include
	@Test
	fun testSkipTrueOverridesIncludeTrue() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "fooValue" } }
				field("bar" of String) { resolve { "barValue" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		// @skip(if: true) @include(if: true) → field is excluded, because the @skip condition is true
		val result = executor.serializeResult(executor.execute("{ foo @skip(if: true) @include(if: true) bar }"))
		val data = result["data"] as Map<*, *>
		assertTrue("foo" !in data)
		assertEquals(expected = "barValue", actual = data["bar"])
	}

	// The second half of §3.13.2's converse clause: a field "must not be queried if either the @skip condition is true
	// OR the @include condition is false". Here @skip is false and @include is false, so the *second* disjunct alone
	// excludes it — with both directives present, which is what makes this cell distinct from the two single-directive
	// cases above.
	// https://spec.graphql.org/draft/#sec--include
	// https://spec.graphql.org/draft/#sec--skip
	@Test
	fun testIncludeFalseExcludesEvenWhenSkipIsFalse() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "fooValue" } }
				field("bar" of String) { resolve { "barValue" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ foo @skip(if: false) @include(if: false) bar }"))

		assertEquals(actual = result, expected = mapOf("data" to mapOf("bar" to "barValue")))
	}

	// --- ExecuteField() step order and first-entry-wins ---

	// `ExecuteField()` runs `CoerceArgumentValues()` *before* `ResolveFieldValue()`, so a field whose arguments cannot
	// be coerced is never resolved at all. That the resolver did not run is the whole claim; the error message alone
	// would be satisfied by an implementation that resolved first and reported afterwards.
	//
	// The non-validating overload is required: `ArgumentRequirementRule` would reject the document before execution.
	// graphql@17.0.2 answers `data: {"needs":null}` with one error at `path=["needs"]`, and its resolver likewise
	// does not run.
	// https://spec.graphql.org/draft/#sec-Executing-Fields
	// https://spec.graphql.org/draft/#ExecuteField()
	@Test
	fun testArgumentCoercionPrecedesResolution() = runTest {
		var resolverRan = false
		val schema = GraphQL.schema {
			Query {
				field("needs" of String) {
					argument("arg" of !Int)
					resolve {
						resolverRan = true

						"resolved"
					}
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.execute(GDocument.parse("{ needs }").valueOrThrow())
		val serialized = executor.serializeResult(result)

		assertFalse(resolverRan, "the arguments failed to coerce, so the field must never have been resolved")
		assertTrue(serialized.containsKey("data"), "an execution error keeps the 'data' key: $serialized")
		assertEquals(actual = serialized["data"], expected = mapOf("needs" to null))

		val error = result.errors.single()
		assertFalse(error.isRequestError, "an input coercion failure during CoerceArgumentValues is an execution error")
		assertEquals(actual = assertNotNull(error.path).elements.map { it.toString() }, expected = listOf("needs"))
	}

	// "Let field be the first entry in fields" — so a field set built from two selections with *differing arguments*
	// uses the first selection's arguments and resolves exactly once. `testMultipleAliasesSameField` cannot tell
	// first from last, because its two selections carry distinct aliases rather than merging.
	//
	// The non-validating overload is required: merged fields with differing arguments are not a valid document, so
	// `SelectionUnambiguityRule` would turn this into a request error. graphql@17.0.2 answers `{e: Hello, A}`.
	// https://spec.graphql.org/draft/#sec-Executing-Collected-Fields
	// https://spec.graphql.org/draft/#sec-Executing-Fields
	// https://spec.graphql.org/draft/#ExecuteCollectedFields()
	// https://spec.graphql.org/draft/#ExecuteField()
	@Test
	fun testArgumentsComeFromTheFirstEntryOfTheFieldSet() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("greet" of String) {
					argument("name" of String)
					resolve { "Hello, ${arguments["name"]}" }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val document = GDocument.parse("""{ e: greet(name: "A") e: greet(name: "B") }""").valueOrThrow()

		assertEquals(
			expected = mapOf("data" to mapOf("e" to "Hello, A")),
			actual = executor.serializeResult(executor.execute(document)),
		)
	}

	// `ResolveFieldValue()` delivers two things and this asserts both in one place: the resolver receives exactly the
	// object value its enclosing field's resolver returned, and the coerced argument values for its own arguments.
	// https://spec.graphql.org/draft/#sec-Value-Resolution
	// https://spec.graphql.org/draft/#ResolveFieldValue()
	@Test
	fun testResolverReceivesParentAndArguments() = runTest {
		val parentValue = InnerData("the-parent")
		var observedParent: Any? = null
		var observedArguments: Map<String, Any?>? = null
		val schema = GraphQL.schema {
			val Inner by type

			Object<InnerData>(Inner) {
				field("echo" of String) {
					argument("n" of Int)
					resolve { parent ->
						observedParent = parent
						observedArguments = arguments

						"echoed"
					}
				}
			}

			Query {
				field("inner" of Inner) { resolve { parentValue } }
			}
		}
		val executor = GExecutor.default(schema = schema)

		assertEquals(
			expected = mapOf("data" to mapOf("inner" to mapOf("echo" to "echoed"))),
			actual = executor.serializeResult(executor.execute("{ inner { echo(n: 7) } }")),
		)
		assertTrue(observedParent === parentValue, "the resolver must receive the very object its parent resolver returned")
		assertEquals(actual = observedArguments, expected = mapOf("n" to 7))
	}

	private data class InnerData(val value: String)
	private data class ParentData(val dummy: String = "")
	private data class DogData(val name: String)
	private data class CatData(val name: String)
}
