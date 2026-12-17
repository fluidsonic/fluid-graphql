package testing

import io.fluidsonic.graphql.GError
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.Object
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.type
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

// GraphQL Spec — Response Position
// https://spec.graphql.org/draft/#sec-Response-Position
// https://spec.graphql.org/draft/#sec-Errors.Execution-Errors
class ResponsePositionTests {

	// "each `String` must be a *response key*" — a field's alias when it has one, never the field's name in the
	// schema. graphql@17.0.2 answers `path: ['renamed']` here.
	// https://spec.graphql.org/draft/#sec-Response-Position
	@Test
	fun testPathUsesResponseKeyNotFieldName() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("bad" of String) {
					resolve { GError(message = "boom").throwException() }
				}
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ renamed: bad }"))

		val firstError = (result["errors"] as List<*>).first() as Map<*, *>
		assertEquals(actual = firstError["path"], expected = listOf("renamed"))
		assertTrue((result["data"] as Map<*, *>).containsKey("renamed"), "the response position must use the alias too: ${result["data"]}")
	}

	// A path must be walkable into the response, so every alias along it — not just the last — has to be the
	// response key. graphql@17.0.2 answers `path: ['hero', 'heroFriends', 1, 'aliasedName']`.
	// https://spec.graphql.org/draft/#sec-Response-Position
	@Test
	fun testPathUsesAliasedResponseName() = runTest {
		val schema = GraphQL.schema {
			val Hero by type
			val Friend by type

			Object<FriendData>(Friend) {
				field("name" of String) {
					resolve { if (it.shouldFail) GError(message = "cannot fetch").throwException() else "ok" }
				}
			}

			Object<HeroData>(Hero) {
				field("name" of String) { resolve { "R2-D2" } }
				field("friends" of List(Friend)) {
					resolve { listOf(FriendData(false), FriendData(true), FriendData(false)) }
				}
			}

			Query {
				field("hero" of Hero) { resolve { HeroData() } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ hero { name heroFriends: friends { aliasedName: name } } }"))

		val firstError = (result["errors"] as List<*>).first() as Map<*, *>
		val path = firstError["path"] as List<*>
		assertEquals(actual = path, expected = listOf("hero", "heroFriends", 1, "aliasedName"))

		// Walking the reported path into the response must reach the errored position. This is what fails loudly
		// when only one of the two aliased segments is a response key.
		assertNull(walk(result["data"], path), "the reported path must lead to the nulled position: ${result["data"]}")
	}

	// `executeInSeries` is a separate code path from `executeInParallel`, so a mutation needs its own pin.
	// https://spec.graphql.org/draft/#sec-Response-Position
	@Test
	fun testPathUsesAliasedResponseNameInSerialExecution() = runTest {
		val schema = GraphQL.schema {
			val Parent by type

			Object<HeroData>(Parent) {
				field("child" of String) {
					resolve { GError(message = "boom").throwException() }
				}
			}

			Query {
				field("hello" of String) { resolve { "world" } }
			}

			Mutation {
				field("someMutation" of Parent) { resolve { HeroData() } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("mutation { renamedField: someMutation { alsoRenamed: child } }"))

		val firstError = (result["errors"] as List<*>).first() as Map<*, *>
		val path = firstError["path"] as List<*>
		assertEquals(actual = path, expected = listOf("renamedField", "alsoRenamed"))
		assertNull(walk(result["data"], path), "the reported path must lead to the nulled position: ${result["data"]}")
	}

	// Example 210 — the errored position is nullable, so it is present as null and the path indexes right into it.
	// https://spec.graphql.org/draft/#sec-Errors.Execution-Errors
	@Test
	fun testExample210_nullableNestedListElement() = runTest {
		val executor = GExecutor.default(schema = heroSchema(nonNullFriendName = false))
		val result = executor.serializeResult(executor.execute("{ hero { name heroFriends: friends { id name } } }"))

		val firstError = (result["errors"] as List<*>).first() as Map<*, *>
		assertEquals(actual = firstError["path"], expected = listOf("hero", "heroFriends", 1, "name"))

		val friends = walk(result["data"], listOf("hero", "heroFriends")) as List<*>
		assertEquals(actual = friends[1], expected = mapOf("id" to "1002", "name" to null))
	}

	// Example 211 — the errored position is non-null, so it bubbles up and the whole list element becomes null.
	// The path is unchanged all the same: "the path should include the full path to the result field where the
	// error was raised, even if that field is not present in the response".
	// https://spec.graphql.org/draft/#sec-Errors.Execution-Errors
	@Test
	fun testExample211_nonNullBubblesButPathIsUnchanged() = runTest {
		val executor = GExecutor.default(schema = heroSchema(nonNullFriendName = true))
		val result = executor.serializeResult(executor.execute("{ hero { name heroFriends: friends { id name } } }"))

		val firstError = (result["errors"] as List<*>).first() as Map<*, *>
		assertEquals(actual = firstError["path"], expected = listOf("hero", "heroFriends", 1, "name"))

		val friends = walk(result["data"], listOf("hero", "heroFriends")) as List<*>
		assertEquals(actual = friends.size, expected = 3)
		assertNull(friends[1], "a non-null child that failed must nullify its enclosing element: $friends")
		assertEquals(actual = friends[0], expected = mapOf("id" to "1000", "name" to "Luke Skywalker"))
	}

	private fun heroSchema(nonNullFriendName: Boolean) = GraphQL.schema {
		val Hero by type
		val Friend by type

		Object<FriendData>(Friend) {
			field("id" of String) { resolve { it.id } }
			field("name" of (if (nonNullFriendName) !String else String)) {
				resolve { if (it.shouldFail) GError(message = "cannot fetch").throwException() else it.name }
			}
		}

		Object<HeroData>(Hero) {
			field("name" of String) { resolve { "R2-D2" } }
			field("friends" of List(Friend)) {
				resolve {
					listOf(
						FriendData(shouldFail = false, id = "1000", name = "Luke Skywalker"),
						FriendData(shouldFail = true, id = "1002", name = "Han Solo"),
						FriendData(shouldFail = false, id = "1003", name = "Leia Organa"),
					)
				}
			}
		}

		Query {
			field("hero" of Hero) { resolve { HeroData() } }
		}
	}

	/** Indexes [value] with a response path, so that a reported `path` can be checked against the response itself. */
	private fun walk(value: Any?, path: List<*>): Any? = path.fold(value) { current, segment ->
		when (segment) {
			is Int -> (current as List<*>)[segment]
			else -> (current as Map<*, *>)[segment]
		}
	}

	private data class HeroData(val dummy: String = "")
	private data class FriendData(val shouldFail: Boolean, val id: String = "0", val name: String = "?")
}
