package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GFieldResolver
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.arguments
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.isNotEmpty
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.type
import io.fluidsonic.graphql.validate
import io.fluidsonic.graphql.value
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

// GraphQL Spec — Coercing Variable Values
// https://spec.graphql.org/draft/#sec-Coercing-Variable-Values
// https://spec.graphql.org/draft/#CoerceVariableValues()
class VariableCoercionTests {

	private val stringSchema = GraphQL.schema {
		Query {
			field("echo" of String) {
				argument("value" of String)
				resolve { arguments["value"] as String? }
			}
		}
	}

	@Test
	fun testVariableWithCorrectType_string() = runTest {
		assertExecution(
			schema = stringSchema,
			document = """query(${'$'}v: String) { echo(value: ${'$'}v) }""",
			variableValues = mapOf("v" to "hello"),
			expected = mapOf("data" to mapOf("echo" to "hello")),
		)
	}

	@Test
	fun testVariableWithCorrectType_int() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of Int) {
					argument("value" of Int)
					resolve { arguments["value"] as Int? }
				}
			}
		}

		assertExecution(
			schema = schema,
			document = """query(${'$'}v: Int) { echo(value: ${'$'}v) }""",
			variableValues = mapOf("v" to 42),
			expected = mapOf("data" to mapOf("echo" to 42)),
		)
	}

	@Test
	fun testVariableWithCorrectType_boolean() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of Boolean) {
					argument("value" of Boolean)
					resolve { arguments["value"] as Boolean? }
				}
			}
		}

		assertExecution(
			schema = schema,
			document = """query(${'$'}v: Boolean) { echo(value: ${'$'}v) }""",
			variableValues = mapOf("v" to true),
			expected = mapOf("data" to mapOf("echo" to true)),
		)
	}

	@Test
	fun testVariableWithCorrectType_float() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of Float) {
					argument("value" of Float)
					resolve { arguments["value"] as Double? }
				}
			}
		}

		assertExecution(
			schema = schema,
			document = """query(${'$'}v: Float) { echo(value: ${'$'}v) }""",
			variableValues = mapOf("v" to 3.14),
			expected = mapOf("data" to mapOf("echo" to 3.14)),
		)
	}

	@Test
	fun testVariableWithCorrectType_floatFromInt() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of Float) {
					argument("value" of Float)
					resolve { arguments["value"] as Double? }
				}
			}
		}

		assertExecution(
			schema = schema,
			document = """query(${'$'}v: Float) { echo(value: ${'$'}v) }""",
			variableValues = mapOf("v" to 5),
			expected = mapOf("data" to mapOf("echo" to 5.0)),
		)
	}

	@Test
	fun testVariableWithCorrectType_id_fromString() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of ID) {
					argument("value" of ID)
					resolve { arguments["value"] as String? }
				}
			}
		}

		assertExecution(
			schema = schema,
			document = """query(${'$'}v: ID) { echo(value: ${'$'}v) }""",
			variableValues = mapOf("v" to "abc"),
			expected = mapOf("data" to mapOf("echo" to "abc")),
		)
	}

	@Test
	fun testVariableWithCorrectType_id_fromInt() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of ID) {
					argument("value" of ID)
					resolve { arguments["value"] as String? }
				}
			}
		}

		assertExecution(
			schema = schema,
			document = """query(${'$'}v: ID) { echo(value: ${'$'}v) }""",
			variableValues = mapOf("v" to 123),
			expected = mapOf("data" to mapOf("echo" to "123")),
		)
	}

	@Test
	fun testVariableWithWrongType() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of Int) {
					argument("value" of Int)
					resolve { arguments["value"] as Int? }
				}
			}
		}

		val executor = GExecutor.default(schema = schema)
		val result = executor.execute(
			"""query(${'$'}v: Int) { echo(value: ${'$'}v) }""",
			variableValues = mapOf("v" to "not-an-int"),
		)
		assertTrue(result.errors.isNotEmpty(), "Expected errors for wrong variable type")
	}

	@Test
	fun testMissingRequiredVariable() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of String) {
					argument("value" of !String)
					resolve { arguments["value"] as String }
				}
			}
		}

		val executor = GExecutor.default(schema = schema)
		val result = executor.execute(
			"""query(${'$'}v: String!) { echo(value: ${'$'}v) }""",
			variableValues = emptyMap(),
		)
		assertTrue(result.errors.isNotEmpty(), "Expected errors for missing required variable")
	}

	@Test
	fun testDefaultValueForMissingOptionalVariable() = runTest {
		assertExecution(
			schema = stringSchema,
			document = """query(${'$'}v: String = "default") { echo(value: ${'$'}v) }""",
			variableValues = emptyMap(),
			expected = mapOf("data" to mapOf("echo" to "default")),
		)
	}

	@Test
	fun testNullVariableForNullableParameter() = runTest {
		assertExecution(
			schema = stringSchema,
			document = """query(${'$'}v: String) { echo(value: ${'$'}v) }""",
			variableValues = mapOf("v" to null),
			expected = mapOf("data" to mapOf("echo" to null)),
		)
	}

	@Test
	fun testNullVariableForNonNullParameter() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of String) {
					argument("value" of !String)
					resolve { arguments["value"] as String }
				}
			}
		}

		val executor = GExecutor.default(schema = schema)
		val result = executor.execute(
			"""query(${'$'}v: String!) { echo(value: ${'$'}v) }""",
			variableValues = mapOf("v" to null),
		)
		assertTrue(result.errors.isNotEmpty(), "Expected errors for null in non-null variable")
	}

	@Test
	fun testListVariableCoercion() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("sum" of Int) {
					argument("values" of List(Int))
					resolve {
						@Suppress("UNCHECKED_CAST")
						val values = arguments["values"] as List<Int?>
						values.filterNotNull().sum()
					}
				}
			}
		}

		assertExecution(
			schema = schema,
			document = """query(${'$'}v: [Int]) { sum(values: ${'$'}v) }""",
			variableValues = mapOf("v" to listOf(10, 20, 30)),
			expected = mapOf("data" to mapOf("sum" to 60)),
		)
	}

	@Test
	fun testEnumVariableCoercion() = runTest {
		val schema = GraphQL.schema {
			val Color by type

			Enum(Color) {
				value("RED")
				value("GREEN")
				value("BLUE")
			}

			Query {
				field("color" of String) {
					argument("value" of Color)
					resolve { arguments["value"] as String? }
				}
			}
		}

		assertExecution(
			schema = schema,
			document = """query(${'$'}v: Color) { color(value: ${'$'}v) }""",
			variableValues = mapOf("v" to "GREEN"),
			expected = mapOf("data" to mapOf("color" to "GREEN")),
		)
	}

	@Test
	fun testEnumVariableCoercion_invalidValue() = runTest {
		val schema = GraphQL.schema {
			val Color by type

			Enum(Color) {
				value("RED")
				value("GREEN")
				value("BLUE")
			}

			Query {
				field("color" of String) {
					argument("value" of Color)
					resolve { arguments["value"] as String? }
				}
			}
		}

		val executor = GExecutor.default(schema = schema)
		val result = executor.execute(
			"""query(${'$'}v: Color) { color(value: ${'$'}v) }""",
			variableValues = mapOf("v" to "YELLOW"),
		)
		assertTrue(result.errors.isNotEmpty(), "Expected errors for invalid enum variable value")
	}

	@Test
	fun testInputObjectVariableCoercion() = runTest {
		val schema = GraphQL.schema {
			val Point by type

			InputObject(Point) {
				argument("x" of Int)
				argument("y" of Int)
			}

			Query {
				field("sum" of Int) {
					argument("point" of Point)
					resolve {
						@Suppress("UNCHECKED_CAST")
						val point = arguments["point"] as Map<String, Any?>
						(point["x"] as Int) + (point["y"] as Int)
					}
				}
			}
		}

		assertExecution(
			schema = schema,
			document = """query(${'$'}p: Point) { sum(point: ${'$'}p) }""",
			variableValues = mapOf("p" to mapOf("x" to 10, "y" to 20)),
			expected = mapOf("data" to mapOf("sum" to 30)),
		)
	}

	@Test
	fun testInputObjectVariableCoercion_wrongType() = runTest {
		val schema = GraphQL.schema {
			val Point by type

			InputObject(Point) {
				argument("x" of Int)
				argument("y" of Int)
			}

			Query {
				field("sum" of Int) {
					argument("point" of Point)
					resolve {
						@Suppress("UNCHECKED_CAST")
						val point = arguments["point"] as Map<String, Any?>
						(point["x"] as Int) + (point["y"] as Int)
					}
				}
			}
		}

		val executor = GExecutor.default(schema = schema)
		val result = executor.execute(
			"""query(${'$'}p: Point) { sum(point: ${'$'}p) }""",
			variableValues = mapOf("p" to "not-a-map"),
		)
		assertTrue(result.errors.isNotEmpty(), "Expected errors for wrong input object variable type")
	}

	@Test
	fun testVariableWithDefaultValue_overriddenByProvided() = runTest {
		assertExecution(
			schema = stringSchema,
			document = """query(${'$'}v: String = "default") { echo(value: ${'$'}v) }""",
			variableValues = mapOf("v" to "provided"),
			expected = mapOf("data" to mapOf("echo" to "provided")),
		)
	}

	// --- CoerceVariableValues() step order ---

	// The "if defaultValue exists, add it" step *precedes* the Non-Null check, so a non-null variable that carries a
	// default and was not provided is not a request error at all — the default satisfies it. The discriminating
	// sibling is an *explicitly provided* null: there hasValue is true, so the default never applies and the
	// Non-Null check fires.
	//
	// graphql@17.0.2: `{}` -> `echo=was-d`; `{v: null}` -> no `data` key and
	// `Variable "$v" has invalid value: Expected value of non-null type "String!" not to be null.`
	// https://spec.graphql.org/draft/#CoerceVariableValues()
	@Test
	fun testNonNullVariableWithDefaultAndNoProvidedValue_usesTheDefault() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of String) {
					argument("value" of String)
					resolve { "was-${arguments["value"]}" }
				}
			}
		}
		val document = """query(${'$'}v: String! = "d") { echo(value: ${'$'}v) }"""

		assertExecution(
			schema = schema,
			document = document,
			variableValues = emptyMap(),
			expected = mapOf("data" to mapOf("echo" to "was-d")),
		)

		val result = serialize(schema = schema, document = document, variableValues = mapOf("v" to null))
		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		assertEquals(actual = (result["errors"] as List<*>).size, expected = 1)
	}

	// Two clauses of one step, in one test. A variable default of the literal `null` *is* a value: the entry is added
	// with value null, so the argument's own default must not apply — that is the step's "(including null)"
	// parenthetical. Omitting the declaration's default instead adds no entry at all, so the argument default does
	// apply — that is the "if hasValue is not true and defaultValue does not exist, continue" clause.
	//
	// graphql@17.0.2: `query($v: String = null)` -> `was-null`; `query($v: String)` -> `was-argdefault`.
	// https://spec.graphql.org/draft/#CoerceVariableValues()
	@Test
	fun testVariableDefaultOfNullIsCoercedRatherThanTreatedAsAbsent() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of String) {
					argument("value" of String default value("argdefault"))
					resolve { "was-${arguments["value"]}" }
				}
			}
		}

		assertExecution(
			schema = schema,
			document = """query(${'$'}v: String = null) { echo(value: ${'$'}v) }""",
			variableValues = emptyMap(),
			expected = mapOf("data" to mapOf("echo" to "was-null")),
		)
		assertExecution(
			schema = schema,
			document = """query(${'$'}v: String) { echo(value: ${'$'}v) }""",
			variableValues = emptyMap(),
			expected = mapOf("data" to mapOf("echo" to "was-argdefault")),
		)
	}

	// The algorithm walks the *operation's* variable definitions, never the supplied map, so an entry the operation
	// does not declare contributes nothing and is not an error. graphql@17.0.2 answers `was-x` with no errors.
	// https://spec.graphql.org/draft/#CoerceVariableValues()
	@Test
	fun testVariableValuesNotDeclaredByTheOperationAreIgnored() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("echo" of String) {
					argument("value" of String)
					resolve { "was-${arguments["value"]}" }
				}
			}
		}

		assertExecution(
			schema = schema,
			document = """query(${'$'}v: String) { echo(value: ${'$'}v) }""",
			variableValues = mapOf("v" to "x", "unknown" to "ignored"),
			expected = mapOf("data" to mapOf("echo" to "was-x")),
		)
	}

	// A variable default of the literal `null` beats the *argument's* own default, because the variable entry exists
	// and carries null. graphql@17.0.2 answers `value=null` for the same input, and `value=7` when the declaration
	// carries no default at all.
	// https://spec.graphql.org/draft/#CoerceVariableValues()
	@Test
	fun testDefaultValueOfLiteralNullIsUsedWhenVariableAbsent() = runTest {
		assertExecution(
			schema = probeSchema,
			document = """query(${'$'}v: Int = null) { probe(arg: ${'$'}v) }""",
			variableValues = emptyMap(),
			expected = mapOf("data" to mapOf("probe" to "value=null")),
		)
		assertExecution(
			schema = probeSchema,
			document = """query(${'$'}v: Int) { probe(arg: ${'$'}v) }""",
			variableValues = emptyMap(),
			expected = mapOf("data" to mapOf("probe" to "value=7")),
		)
	}

	// Step 5 ("if defaultValue exists, add it") wins over step 6 (the Non-Null check).
	// graphql@17.0.2 answers `value=5` with no errors.
	// https://spec.graphql.org/draft/#CoerceVariableValues()
	@Test
	fun testNonNullVariableWithDefaultAndNoValueUsesTheDefault() = runTest {
		assertExecution(
			schema = probeSchema,
			document = """query(${'$'}v: Int! = 5) { probeNN(arg: ${'$'}v) }""",
			variableValues = emptyMap(),
			expected = mapOf("data" to mapOf("probeNN" to "value=5")),
		)
	}

	// Step 6 still fires when a default exists, because an explicitly provided null sets hasValue and so skips step 5.
	// graphql@17.0.2: no `data` key, `Variable "$v" has invalid value: Expected value of non-null type "Int!" not to be null.`
	// https://spec.graphql.org/draft/#CoerceVariableValues()
	@Test
	fun testNonNullVariableWithDefaultAndExplicitNullIsARequestError() = runTest {
		val result = serialize(
			schema = probeSchema,
			document = """query(${'$'}v: Int! = 5) { probeNN(arg: ${'$'}v) }""",
			variableValues = mapOf("v" to null),
		)

		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")
		assertEquals(actual = (result["errors"] as List<*>).size, expected = 1)
	}

	// "Assert: IsInputType(variableType)" — the step nothing else pins. Only reachable through the pre-parsed
	// overload: the `documentSource` overloads run `VariableDefinitionTypeValidityRule` first. fluid's wording is
	// already identical to graphql@17.0.2's, so it is asserted verbatim.
	// https://spec.graphql.org/draft/#CoerceVariableValues()
	@Test
	fun testVariableTypeThatIsNotAnInputTypeIsARequestError() = runTest {
		assertSingleRequestError(
			document = """query(${'$'}v: Query) { probe(arg: 1) }""",
			expectedMessage = "Variable \"\$v\" expected value of type \"Query\" which cannot be used as an input type.",
		)
		assertSingleRequestError(
			document = """query(${'$'}v: NoSuchType) { probe(arg: 1) }""",
			expectedMessage = "Variable \"\$v\" expected value of type \"NoSuchType\" which cannot be used as an input type.",
		)
	}

	// --- Input object input coercion, reached through a runtime map ---

	// "The input object literal or unordered map must not contain any entries with names not defined by a field of
	// this input object type, otherwise a request error must be raised." The *unordered map* form of that sentence is
	// reachable only here: validation cannot see runtime variable values, and `ObjectFieldExistenceRule` covers only
	// object-value literals written into the document.
	//
	// graphql@17.0.2 reports zero validation errors for this document and raises the request error purely in variable
	// coercion — `Variable "$v" has invalid value: Expected value of type "Inp" not to include unknown field "zzz",
	// found: { a: 1, zzz: 2 }.` — with no `data` key, for both a map that also carries a recognised field and one
	// that carries none.
	// https://spec.graphql.org/draft/#sec-Coercing-Variable-Values
	// https://spec.graphql.org/draft/#sec-Input-Objects.Input-Coercion
	@Test
	fun testRuntimeMapWithUnknownFieldIsARequestError() = runTest {
		val schema = GSchema.parse(
			"""
			|input Inp { a: Int, b: Int = 7, c: String! = "cd" }
			|type Query { inp(v: Inp): String }
			""".trimMargin(),
		).valueOrThrow()
		val executor = GExecutor.default(schema = schema, fieldResolver = GFieldResolver<Any> { arguments.toString() })
		val document = """query(${'$'}v: Inp) { inp(v: ${'$'}v) }"""

		assertEquals(
			actual = GDocument.parse(document).valueOrThrow().validate(schema).map { it.message },
			expected = emptyList(),
			message = "no validation rule can see a runtime variable value, so this must be caught in coercion",
		)

		for (value in listOf(mapOf("a" to 1, "zzz" to 2), mapOf("zzz" to 2))) {
			val result = executor.serializeResult(executor.execute(document, variableValues = mapOf("v" to value)))

			assertFalse(result.containsKey("data"), "expected the 'data' key to be absent for $value but got: $result")
			assertEquals(
				actual = (result["errors"] as List<*>).map { (it as Map<*, *>)["message"] },
				expected = listOf("Map value is not valid for variable 'v' with type 'Inp' (unknown field 'zzz'; valid fields: a, b, c)."),
			)
		}
	}

	private val probeSchema = GraphQL.schema {
		Query {
			field("probe" of String) {
				argument("arg" of Int default value(7))
				resolve { "value=${arguments["arg"]}" }
			}
			field("probeNN" of String) {
				argument("arg" of Int)
				resolve { "value=${arguments["arg"]}" }
			}
		}
	}

	private suspend fun serialize(schema: GSchema, document: String, variableValues: Map<String, Any?>): Map<String, Any?> {
		val executor = GExecutor.default(schema = schema)

		return executor.serializeResult(executor.execute(document, variableValues = variableValues))
	}

	private suspend fun assertSingleRequestError(document: String, expectedMessage: String) {
		val executor = GExecutor.default(schema = probeSchema)
		val result = executor.serializeResult(executor.execute(GDocument.parse(document).valueOrThrow()))

		assertFalse(result.containsKey("data"), "expected the 'data' key to be absent but got: $result")

		val errors = result["errors"] as List<*>
		assertEquals(actual = errors.size, expected = 1, message = "expected exactly one error but got: $result")
		assertEquals(actual = (errors.single() as Map<*, *>)["message"], expected = expectedMessage)
	}
}
