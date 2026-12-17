package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GraphQL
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
import kotlin.test.assertTrue

// GraphQL Spec — Coercing Field Arguments and Coercing Results
// The `--- Output coercion ---` block below is `CoerceResult()`'s scalar happy path.
// https://spec.graphql.org/draft/#sec-Coercing-Field-Arguments
// https://spec.graphql.org/draft/#sec-Value-Completion.Coercing-Results
// https://spec.graphql.org/draft/#CoerceResult()
// https://spec.graphql.org/draft/#sec-List-Value.Semantics
// https://spec.graphql.org/draft/#sec-Input-Object-Values.Input-Object-Fields-Are-Unordered
// https://spec.graphql.org/draft/#sec-Input-Object-Values.Semantics
class CoercionTests {

	// --- Input coercion (argument values passed to resolvers) ---

	@Test
	fun testIntInputCoercion() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of Int) {
					argument("arg" of Int)
					resolve { arguments["arg"] as Int? }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ echo(arg: 42) }"))
		assertEquals(
			expected = mapOf("data" to mapOf("echo" to 42)),
			actual = result,
		)
	}

	@Test
	fun testStringInputCoercion() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of String) {
					argument("arg" of String)
					resolve { arguments["arg"] as String? }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("""{ echo(arg: "hello") }"""))
		assertEquals(
			expected = mapOf("data" to mapOf("echo" to "hello")),
			actual = result,
		)
	}

	@Test
	fun testBooleanInputCoercion() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of Boolean) {
					argument("arg" of Boolean)
					resolve { arguments["arg"] as Boolean? }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ echo(arg: true) }"))
		assertEquals(
			expected = mapOf("data" to mapOf("echo" to true)),
			actual = result,
		)
	}

	@Test
	fun testNullInputCoercion() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of String) {
					argument("arg" of String)
					resolve {
						val v = arguments["arg"]
						if (v == null) "was-null" else "was-$v"
					}
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ echo(arg: null) }"))
		assertEquals(
			expected = mapOf("data" to mapOf("echo" to "was-null")),
			actual = result,
		)
	}

	@Test
	fun testListInputCoercion() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("sum" of Int) {
					argument("nums" of List(Int))
					resolve {
						@Suppress("UNCHECKED_CAST")
						(arguments["nums"] as List<Int>?)?.sum() ?: 0
					}
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ sum(nums: [1, 2, 3]) }"))
		assertEquals(
			expected = mapOf("data" to mapOf("sum" to 6)),
			actual = result,
		)
	}

	@Test
	fun testSingleValueCoercedToList() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("first" of Int) {
					argument("nums" of List(Int))
					resolve {
						@Suppress("UNCHECKED_CAST")
						(arguments["nums"] as List<Int>?)?.firstOrNull()
					}
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		// Single value 1 passed where a list is expected — should be coerced to [1]
		val result = executor.serializeResult(executor.execute("{ first(nums: 1) }"))
		assertEquals(
			expected = mapOf("data" to mapOf("first" to 1)),
			actual = result,
		)
	}

	// https://spec.graphql.org/draft/#sec-Enums.Input-Coercion
	@Test
	fun testEnumInputCoercion() = runTest {
		val schema = GraphQL.schema {
			val Status by type

			Enum(Status) {
				value("ACTIVE")
				value("INACTIVE")
			}

			Query {
				field("echo" of String) {
					argument("status" of Status)
					resolve { arguments["status"] as String? }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ echo(status: ACTIVE) }"))
		assertEquals(
			expected = mapOf("data" to mapOf("echo" to "ACTIVE")),
			actual = result,
		)
	}

	// --- Variable input coercion ---

	@Test
	fun testIntVariableCoercion() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of Int) {
					argument("x" of Int)
					resolve { arguments["x"] as Int? }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				documentSource = "query(\$x: Int) { echo(x: \$x) }",
				variableValues = mapOf("x" to 5),
			),
		)
		assertEquals(
			expected = mapOf("data" to mapOf("echo" to 5)),
			actual = result,
		)
	}

	@Test
	fun testStringVariableCoercion() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of String) {
					argument("s" of String)
					resolve { arguments["s"] as String? }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				documentSource = "query(\$s: String) { echo(s: \$s) }",
				variableValues = mapOf("s" to "foo"),
			),
		)
		assertEquals(
			expected = mapOf("data" to mapOf("echo" to "foo")),
			actual = result,
		)
	}

	// The section's closing sentence: "Any request error raised as a result of input coercion during
	// CoerceArgumentValues() should be treated instead as an execution error." So the failure belongs to this one
	// field — the "data" key stays, the sibling still resolves, and the error carries the field's path — rather than
	// failing the whole request. Nothing pinned that sentence before.
	//
	// The non-validating overload is required: `ValueValidityRule` rejects the bad literal before execution.
	// graphql@17.0.2 answers `data: {"known":"K","echoInt":null}` with one error at `path=["echoInt"]`.
	// https://spec.graphql.org/draft/#sec-Coercing-Field-Arguments
	// https://spec.graphql.org/draft/#CoerceArgumentValues()
	@Test
	fun testInputCoercionFailureIsAnExecutionErrorNotARequestError() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("known" of String) { resolve { "K" } }
				field("echoInt" of String) {
					argument("arg" of Int)
					resolve { "echoed" }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.execute(GDocument.parse("""{ known echoInt(arg: "nope") }""").valueOrThrow())
		val serialized = executor.serializeResult(result)

		assertTrue(serialized.containsKey("data"), "an execution error keeps the 'data' key: $serialized")
		assertEquals(actual = serialized["data"], expected = mapOf("known" to "K", "echoInt" to null))

		val error = result.errors.single()
		assertFalse(error.isRequestError, "an input coercion failure during CoerceArgumentValues is an execution error")
		assertEquals(actual = assertNotNull(error.path).elements.map { it.toString() }, expected = listOf("echoInt"))
	}

	// --- Output coercion ---

	@Test
	fun testStringOutput() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("value" of String) { resolve { "hello" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ value }"))
		assertEquals(
			expected = mapOf("data" to mapOf("value" to "hello")),
			actual = result,
		)
	}

	@Test
	fun testIntOutput() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("value" of Int) { resolve { 42 } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ value }"))
		assertEquals(
			expected = mapOf("data" to mapOf("value" to 42)),
			actual = result,
		)
	}

	@Test
	fun testBooleanOutput() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("value" of Boolean) { resolve { true } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ value }"))
		assertEquals(
			expected = mapOf("data" to mapOf("value" to true)),
			actual = result,
		)
	}

	@Test
	fun testNullOutput() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("value" of String) { resolve { null } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ value }"))
		assertEquals(
			expected = mapOf("data" to mapOf("value" to null)),
			actual = result,
		)
	}

	@Test
	fun testListOutput() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("items" of List(String)) { resolve { listOf("a", "b") } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ items }"))
		assertEquals(
			expected = mapOf("data" to mapOf("items" to listOf("a", "b"))),
			actual = result,
		)
	}

	// --- Request-error shape for a literal of the wrong type ---
	//
	// §3.5.3 Input Coercion: "if not a string, a request error must be raised". A *request* error, which is what the
	// absent `data` key proves — the coercion matrices go through `execute(document)` without validation and see the
	// same failure as a field error instead, so neither of them can pin this half. The shipped
	// `execute(documentSource)` pipeline validates first, and that is where the request error comes from.
	// https://spec.graphql.org/draft/#sec-String.Input-Coercion
	@Test
	fun testStringLiteralOfWrongTypeIsARequestError() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of String) {
					argument("arg" of String)
					resolve { arguments["arg"] as String? }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute(documentSource = "{ echo(arg: 1) }"))

		assertFalse(result.containsKey("data"), "a wrongly typed literal is a request error, so `data` must be absent: $result")

		// Column 13 is the offending literal itself in `{ echo(arg: 1) }`, not the field that carries it — the same
		// position `Sec5_6_1_ValuesOfCorrectTypeTests` pins for every other wrongly typed value.
		assertEquals(
			actual = result,
			expected = mapOf(
				"errors" to listOf(
					mapOf(
						"message" to "String cannot represent a non string value: 1",
						"locations" to listOf(mapOf("line" to 1, "column" to 13)),
					),
				),
			),
		)
	}

	// The same for `Boolean`: "if not a boolean, a request error must be raised".
	// https://spec.graphql.org/draft/#sec-Boolean.Input-Coercion
	@Test
	fun testBooleanLiteralOfWrongTypeIsARequestError() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of Boolean) {
					argument("arg" of Boolean)
					resolve { arguments["arg"] as Boolean? }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute(documentSource = "{ echo(arg: 1) }"))

		assertFalse(result.containsKey("data"), "a wrongly typed literal is a request error, so `data` must be absent: $result")
		assertEquals(
			actual = (result["errors"] as List<*>).map { (it as Map<*, *>)["message"] },
			expected = listOf("Boolean cannot represent a non boolean value: 1"),
		)
	}

	// "GraphQL has a constant literal to represent enum input values. GraphQL string literals must not be accepted as
	// an enum input and instead raise a request error." The absent `data` key is what proves it is a *request* error.
	// https://spec.graphql.org/draft/#sec-Enums.Input-Coercion
	@Test
	fun testStringLiteralForAnEnumIsARequestError() = runTest {
		val executor = GExecutor.default(schema = directionSchema())
		val result = executor.serializeResult(executor.execute(documentSource = """{ echo(d: "NORTH") }"""))

		assertFalse(result.containsKey("data"), "a string literal in an enum position is a request error: $result")

		val error = (result["errors"] as List<*>).single() as Map<*, *>

		assertEquals(actual = error["message"], expected = "Type 'Direction' does not allow value '\"NORTH\"'.")
		assertEquals(actual = (error["locations"] as List<*>).single(), expected = mapOf("line" to 1, "column" to 11))
	}

	// The accepting half of the same paragraph: a variable's transport serialization of an enum value IS a string,
	// and it becomes the same-named enum value.
	// https://spec.graphql.org/draft/#sec-Enums.Input-Coercion
	@Test
	fun testStringVariableForAnEnumIsAccepted() = runTest {
		val executor = GExecutor.default(schema = directionSchema())
		val result = executor.serializeResult(
			executor.execute(documentSource = "query(\$d: Direction) { echo(d: \$d) }", variableValues = mapOf("d" to "NORTH")),
		)

		assertEquals(actual = result, expected = mapOf("data" to mapOf("echo" to "NORTH")))
	}

	// --- List and input object literal semantics ---

	// "the result of input coercion is a list of size one" is the single-value case; this is the *literal* case, where
	// `[]` must yield an empty list rather than null or absence.
	// https://spec.graphql.org/draft/#sec-List-Value.Semantics
	@Test
	fun testEmptyListLiteralCoercesToEmptyList() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of String) {
					argument("arg" of List(Int))
					resolve { (arguments["arg"] as kotlin.collections.List<*>?)?.size.toString() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)

		assertEquals(
			actual = executor.serializeResult(executor.execute("{ echo(arg: []) }")),
			expected = mapOf("data" to mapOf("echo" to "0")),
		)
	}

	// The section's append loop runs over the literal's elements in order, so the coerced list keeps source order. An
	// order-insensitive assertion such as a sum would not pin this.
	// https://spec.graphql.org/draft/#sec-List-Value.Semantics
	@Test
	fun testListLiteralPreservesSourceOrder() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of String) {
					argument("arg" of List(Int))
					resolve { (arguments["arg"] as kotlin.collections.List<*>).joinToString(",") }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)

		assertEquals(
			actual = executor.serializeResult(executor.execute("{ echo(arg: [3, 1, 2]) }")),
			expected = mapOf("data" to mapOf("echo" to "3,1,2")),
		)
	}

	// Examples № 30 and № 31: the same input object written with its fields in either order must coerce identically.
	// The literal expectation is the load-bearing half — mutual equality alone would pass even if both orders coerced
	// wrongly — and it also pins the declaration-order key normalisation fluid shares with graphql-js.
	// https://spec.graphql.org/draft/#sec-Input-Object-Values.Input-Object-Fields-Are-Unordered
	@Test
	fun testInputObjectFieldsAreUnordered() = runTest {
		val schema = GraphQL.schema {
			val Location by type

			InputObject(Location) {
				argument("lat" of Float)
				argument("lon" of Float)
			}

			Query {
				field("nearestThing" of String) {
					argument("location" of Location)
					resolve { arguments["location"].toString() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val expected = mapOf("data" to mapOf("nearestThing" to "{lat=-53.211, lon=12.43}"))

		val lonFirst = executor.serializeResult(executor.execute("{ nearestThing(location: { lon: 12.43, lat: -53.211 }) }"))
		val latFirst = executor.serializeResult(executor.execute("{ nearestThing(location: { lat: -53.211, lon: 12.43 }) }"))

		assertEquals(actual = lonFirst, expected = latFirst)
		assertEquals(actual = lonFirst, expected = expected)
		assertEquals(actual = latFirst, expected = expected)
	}

	// `{}` on an all-optional input type must yield an object with no fields, which is not the same as absence: a null
	// argument would render as `"null"` here. Deliberately no field defaults — a default would satisfy the assertion
	// without pinning the requirement.
	// https://spec.graphql.org/draft/#sec-Input-Object-Values.Semantics
	@Test
	fun testEmptyInputObjectLiteralCoercesToObjectWithNoFields() = runTest {
		val schema = GraphQL.schema {
			val Empty by type

			InputObject(Empty) {
				argument("a" of Int)
			}

			Query {
				field("f" of String) {
					argument("arg" of Empty)
					resolve { (arguments["arg"] as Map<*, *>?)?.size.toString() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)

		assertEquals(
			actual = executor.serializeResult(executor.execute("{ f(arg: {}) }")),
			expected = mapOf("data" to mapOf("f" to "0")),
		)
	}

	private fun directionSchema() = GraphQL.schema {
		val Direction by type

		Enum(Direction) {
			value("NORTH")
			value("SOUTH")
		}

		Query {
			field("echo" of String) {
				argument("d" of Direction)
				resolve { arguments["d"] as String? }
			}
		}
	}
}
