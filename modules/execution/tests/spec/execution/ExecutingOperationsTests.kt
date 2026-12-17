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
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// GraphQL Spec — Executing Operations
// https://spec.graphql.org/draft/#sec-Executing-Operations
class ExecutingOperationsTests {

	// A query's root fields are "normally executed", i.e. execution order is not observable and may be parallel. The
	// result map alone cannot tell parallel from serial, so the claim in the name is pinned by suspending `a` before
	// it records itself: a serial executor would still record `a` first, a parallel one runs `b` and `c` while `a`
	// waits. The response is asserted too, because interleaving must not disturb the response order.
	//
	// This is also what pins `ExecuteQuery()`'s "normal" argument to `ExecuteRootSelectionSet`: nothing else
	// distinguishes the query strategy from the serial one.
	// https://spec.graphql.org/draft/#sec-Normal-and-Serial-Execution
	// https://spec.graphql.org/draft/#sec-Query
	// https://spec.graphql.org/draft/#ExecuteQuery()
	@Test
	fun testQueryFieldsCanExecuteInParallel() = runTest {
		val completionOrder = mutableListOf<String>()
		val schema = GraphQL.schema {
			Query {
				field("a" of String) {
					resolve {
						delay(1_000)
						completionOrder += "a"
						"aValue"
					}
				}
				field("b" of String) {
					resolve {
						completionOrder += "b"
						"bValue"
					}
				}
				field("c" of String) {
					resolve {
						completionOrder += "c"
						"cValue"
					}
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ a b c }"))
		assertEquals(
			expected = mapOf("data" to mapOf("a" to "aValue", "b" to "bValue", "c" to "cValue")),
			actual = result,
		)
		assertEquals(
			expected = listOf("b", "c", "a"),
			actual = completionOrder,
			message = "`b` and `c` must resolve while `a` is still suspended",
		)
	}

	// The first resolver suspends *before* recording itself. Two fully synchronous resolvers would record
	// `["first", "second"]` under either strategy, because `async` with the default start queues its children in
	// field order on `runTest`'s single-threaded dispatcher — the recorded order would then say nothing at all. With
	// the suspension in place a parallel executor is forced to start `second` while `first` is still waiting, so the
	// order discriminates: serial yields `["first", "second"]`, parallel yields `["second", "first"]`.
	//
	// The serial strategy is what guards a mutation's top-level side effects against racing each other, so this
	// is also what pins `ExecuteMutation()`'s "serial" argument to `ExecuteRootSelectionSet`.
	// https://spec.graphql.org/draft/#sec-Normal-and-Serial-Execution
	// https://spec.graphql.org/draft/#sec-Mutation
	// https://spec.graphql.org/draft/#ExecuteMutation()
	@Test
	fun testMutationFieldsExecuteSerially() = runTest {
		val executionOrder = mutableListOf<String>()
		val schema = GraphQL.schema {
			// A query root type is mandatory even for a schema exercised only through mutations, and
			// `GSchema.validate` now says so — see `SchemaValidationTests`.
			Query {
				field("unused" of String) { resolve { "unused" } }
			}
			Mutation {
				field("first" of String) {
					resolve {
						// Yields to the dispatcher on the virtual-time scheduler, so anything else that is runnable
						// gets to run first.
						delay(1_000)
						executionOrder += "first"
						"firstResult"
					}
				}
				field("second" of String) {
					resolve {
						executionOrder += "second"
						"secondResult"
					}
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		executor.execute("mutation { first second }")
		assertEquals(expected = listOf("first", "second"), actual = executionOrder)
	}

	// "If the operation is a mutation operation, the schema must provide a mutation root operation type." A
	// query-only schema therefore cannot answer one, and because that is missing information rather than a failure
	// during execution it is a request error — so the "data" key is omitted entirely.
	//
	// graphql@17.0.2 catches the same document one stage earlier, at validation, with "The mutation operation is not
	// supported by the schema."; its end-to-end `graphql()` likewise omits the "data" key. Only its unvalidated
	// `executeSync()` shortcut answers `{errors, data: null}`, on a path validation forbids.
	// https://spec.graphql.org/draft/#sec-Executing-Operations
	@Test
	fun testMutationAgainstSchemaWithoutMutationRootType_isRefused() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of String) { resolve { "E" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute(GDocument.parse("mutation { echo }").valueOrThrow()))

		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")

		val errors = result["errors"] as List<*>
		assertEquals(actual = errors.size, expected = 1, message = "expected exactly one error but got: $result")
		assertEquals(
			actual = (errors.single() as Map<*, *>)["message"],
			expected = "Schema is not configured for mutation operations.",
		)
	}

	// A mutation's root selection set is executed against the *mutation* root object type, not the query one.
	// https://spec.graphql.org/draft/#ExecuteMutation()
	@Test
	fun testMutationUsesTheMutationRootType() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("q" of String) { resolve { "Q" } }
			}
			Mutation {
				field("m" of String) { resolve { "M" } }
			}
		}
		val executor = GExecutor.default(schema = schema)

		assertEquals(
			expected = mapOf("data" to mapOf("__typename" to "Mutation", "m" to "M")),
			actual = executor.serializeResult(executor.execute("mutation { __typename m }")),
		)
	}

	// Specification Example № 206 verbatim, asserting Example № 207's response. "Serially" means each entry is
	// executed *to completion* before the next begins, and the `delay` is what makes that observable: it leaves the
	// `{ theNumber }` sub-selection pending at the moment the next root field would start, so an executor that
	// merely started the root resolvers in order — without waiting for their sub-selections — would read the final
	// value three times and answer 2/2/2.
	// https://spec.graphql.org/draft/#sec-Normal-and-Serial-Execution
	// https://spec.graphql.org/draft/#sec-Executing-the-Root-Selection-Set
	// https://spec.graphql.org/draft/#ExecuteMutation()
	// https://spec.graphql.org/draft/#ExecuteRootSelectionSet()
	@Test
	fun testSerialRootSelectionSetCompletesEachEntryBeforeTheNext() = runTest {
		var theNumber = 0
		val schema = GraphQL.schema {
			val NumberHolder by type

			Object<NumberHolderData>(NumberHolder) {
				field("theNumber" of Int) {
					resolve {
						delay(1_000)

						theNumber
					}
				}
			}

			// A query root type is mandatory even for a schema exercised only through mutations.
			Query {
				field("theNumber" of Int) { resolve { theNumber } }
			}
			Mutation {
				field("changeTheNumber" of NumberHolder) {
					argument("newNumber" of !Int)
					resolve {
						theNumber = arguments["newNumber"] as Int

						NumberHolderData()
					}
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val document = """
			mutation {
				first: changeTheNumber(newNumber: 1) { theNumber }
				second: changeTheNumber(newNumber: 3) { theNumber }
				third: changeTheNumber(newNumber: 2) { theNumber }
			}
		""".trimIndent()

		assertEquals(
			expected = mapOf(
				"data" to mapOf(
					"first" to mapOf("theNumber" to 1),
					"second" to mapOf("theNumber" to 3),
					"third" to mapOf("theNumber" to 2),
				),
			),
			actual = executor.serializeResult(executor.execute(document)),
		)
	}

	// "Serially" governs the *top-most* selection set only: the specification's own note says the sub-selection set
	// is executed normally during CompleteValue. So `fast` must not have to wait for `slow`, even though their
	// enclosing root field is executed serially — a serial sub-selection would record ["slow", "fast"] instead.
	// https://spec.graphql.org/draft/#sec-Normal-and-Serial-Execution
	// https://spec.graphql.org/draft/#ExecuteMutation()
	// https://spec.graphql.org/draft/#ExecuteRootSelectionSet()
	@Test
	fun testSubSelectionsOfASeriallyExecutedRootFieldRunNormally() = runTest {
		val completionOrder = mutableListOf<String>()
		val schema = GraphQL.schema {
			val Holder by type

			Object<NumberHolderData>(Holder) {
				field("slow" of String) {
					resolve {
						delay(1_000)
						completionOrder += "slow"

						"S"
					}
				}
				field("fast" of String) {
					resolve {
						completionOrder += "fast"

						"F"
					}
				}
			}

			Query {
				field("unused" of String) { resolve { "unused" } }
			}
			Mutation {
				field("holder" of Holder) { resolve { NumberHolderData() } }
			}
		}
		val executor = GExecutor.default(schema = schema)

		assertEquals(
			expected = mapOf("data" to mapOf("holder" to mapOf("slow" to "S", "fast" to "F"))),
			actual = executor.serializeResult(executor.execute("mutation { holder { slow fast } }")),
		)
		assertEquals(
			expected = listOf("fast", "slow"),
			actual = completionOrder,
			message = "a serially executed root field's sub-selection set must still execute normally",
		)
	}

	// RECORDED DIVERGENCE, not conformance. `sec-Executing-Collected-Fields.Errors-and-Non-Null-Types` says the
	// remaining fields "may be cancelled to avoid unnecessary work" once an error nullifies `data` — permissive, so
	// both answers conform. fluid does NOT cancel: `ok` runs and its side effect happens.
	//
	// graphql@17.0.2 DOES cancel for this input (observed: `ran: ["a"]` for `mutation { a b c }` with `a: String!`
	// failing, so neither `b` nor `c` ran). The two produce an identical response — `{data: null, errors: [… path:
	// ["boom"]]}` — so the difference is observable only in the side effects, which is precisely what makes it
	// material for a mutation: it is the one section that says top-level fields perform side effects.
	//
	// The scope is root-escape only, and both implementations agree everywhere else: a *nullable* root field that
	// errors continues in both, and a non-null error underneath a nullable root field continues in both (upstream
	// `ran: ["an","b"]` and `ran: ["d","nn","b"]` respectively).
	//
	// Recorded in README.md's "Deliberate Divergences from graphql-js" table. Changing this is the owner's call, not
	// the test's: cancelling would silently drop side effects callers may be relying on.
	// https://spec.graphql.org/draft/#sec-Executing-Collected-Fields.Errors-and-Non-Null-Types
	// https://spec.graphql.org/draft/#sec-Mutation
	@Test
	fun testSerialRootFieldsKeepExecutingAfterANonNullSiblingErrors() = runTest {
		var okRan = false
		val schema = GraphQL.schema {
			Query {
				field("q" of String) { resolve { "Q" } }
			}
			Mutation {
				field("boom" of !String) { resolve { GError(message = "boom!").throwException() } }
				field("ok" of String) {
					resolve {
						okRan = true

						"OK"
					}
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("mutation { boom ok }"))

		assertTrue(okRan, "fluid does not cancel the remaining root fields, so `ok` must have run")
		assertTrue(result.containsKey("data"), "an execution error keeps the 'data' key: $result")
		assertEquals(actual = result["data"], expected = null)

		val errors = result["errors"] as List<*>
		assertEquals(actual = errors.size, expected = 1, message = "expected exactly one error but got: $result")
		assertEquals(actual = (errors.single() as Map<*, *>)["message"], expected = "boom!")
		assertEquals(actual = (errors.single() as Map<*, *>)["path"], expected = listOf("boom"))
	}

	private data class NumberHolderData(val dummy: String = "")

	@Test
	fun testAnonymousQueryExecution() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("hello" of String) { resolve { "world" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		// Shorthand anonymous query
		val result = executor.serializeResult(executor.execute("{ hello }"))
		assertEquals(
			expected = mapOf("data" to mapOf("hello" to "world")),
			actual = result,
		)
	}

	@Test
	fun testNamedQueryExecution() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("hello" of String) { resolve { "world" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("query MyQuery { hello }"))
		assertEquals(
			expected = mapOf("data" to mapOf("hello" to "world")),
			actual = result,
		)
	}

	@Test
	fun testQueryWithVariables() = runTest {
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
			executor.execute(
				documentSource = "query(\$name: String) { greet(name: \$name) }",
				variableValues = mapOf("name" to "Alice"),
			),
		)
		assertEquals(
			expected = mapOf("data" to mapOf("greet" to "Hello, Alice!")),
			actual = result,
		)
	}

	@Test
	fun testQueryWithDefaultVariable() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("flag" of Boolean) {
					argument("enabled" of Boolean)
					resolve { arguments["enabled"] as Boolean? ?: false }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		// Default value of true specified in the query, no value passed in variableValues
		val result = executor.serializeResult(
			executor.execute(
				documentSource = "query(\$enabled: Boolean = true) { flag(enabled: \$enabled) }",
				variableValues = emptyMap(),
			),
		)
		assertEquals(
			expected = mapOf("data" to mapOf("flag" to true)),
			actual = result,
		)
	}

	// An explicit `null` and an omitted variable are only distinguishable when the argument carries a default: without
	// one both branches produce `null` and the test could not tell them apart. `CoerceArgumentValues()` skips the
	// argument entirely when its variable was not provided — so the default applies — but uses the value when the
	// variable was provided as `null`. Both branches verified against graphql@17.0.2, which answers
	// `was-the-default` for the omitted variable and `was-null` for the explicit one.
	//
	// The omitted branch is also what pins `CoerceVariableValues()`'s "if hasValue is not true and defaultValue
	// does not exist, continue" step: an absent nullable variable with no default contributes no entry at all,
	// which is the only reason the argument's own default gets to apply.
	// https://spec.graphql.org/draft/#CoerceArgumentValues()
	// https://spec.graphql.org/draft/#CoerceVariableValues()
	@Test
	fun testNullVariableValueVsOmittedVariable() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of String) {
					argument("value" of String default value("the-default"))
					resolve {
						val v = arguments["value"]
						if (v == null) "was-null" else "was-$v"
					}
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val documentSource = "query(\$value: String) { echo(value: \$value) }"

		// Providing a value
		val resultWithValue = executor.serializeResult(
			executor.execute(documentSource = documentSource, variableValues = mapOf("value" to "hello")),
		)
		assertEquals(
			expected = mapOf("data" to mapOf("echo" to "was-hello")),
			actual = resultWithValue,
		)

		// Providing an explicit null — the null is used, the default is not
		val resultWithNull = executor.serializeResult(
			executor.execute(documentSource = documentSource, variableValues = mapOf("value" to null)),
		)
		assertEquals(
			expected = mapOf("data" to mapOf("echo" to "was-null")),
			actual = resultWithNull,
		)

		// Omitting the variable — the argument's default applies
		val resultOmitted = executor.serializeResult(
			executor.execute(documentSource = documentSource, variableValues = emptyMap()),
		)
		assertEquals(
			expected = mapOf("data" to mapOf("echo" to "was-the-default")),
			actual = resultOmitted,
		)
	}
}
