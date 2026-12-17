package testing

import io.fluidsonic.graphql.ArgumentExistenceRule
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.Object
import io.fluidsonic.graphql.ScalarLeavesRule
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.obj
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.type
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

// GraphQL Spec — Type Name Introspection
// https://spec.graphql.org/draft/#sec-Type-Name-Introspection
//
// "`__typename` … is implicit and does not appear in the fields list in any defined type" is pinned whole by
// `tests/introspection/IntrospectionTests.testFragments`, whose single `assertEquals` over
// `__schema { types { fields { name } } }` enumerates every type's fields verbatim and so fails if `__typename`
// leaks into any of them.
class TypenameTests {

	@Test
	fun testTypenameOnQuery() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("dummy" of String) { resolve { "" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __typename
			}
				""".trimIndent(),
			),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>
		assertEquals(expected = "Query", actual = data["__typename"])
	}

	@Test
	fun testTypenameOnObjectField() = runTest {
		val schema = GraphQL.schema {
			val MyObject by type
			Query {
				field("obj" of MyObject) { resolve { Any() } }
			}
			Object<Any>(MyObject) {
				field("id" of String) { resolve { "1" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  obj {
			    __typename
			    id
			  }
			}
				""".trimIndent(),
			),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val obj = data["obj"] as Map<String, Any?>
		assertEquals(expected = "MyObject", actual = obj["__typename"])
	}

	@Test
	fun testTypenameAlongsideOtherFields() = runTest {
		val schema = GraphQL.schema {
			Query {
				field("foo" of String) { resolve { "bar" } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  __typename
			  foo
			}
				""".trimIndent(),
			),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>
		assertEquals(expected = "Query", actual = data["__typename"])
		assertEquals(expected = "bar", actual = data["foo"])
	}

	@Test
	fun testTypenameOnUnionMember() = runTest {
		val schema = GraphQL.schema {
			val Cat by type
			val Dog by type
			val Pet by type
			Query {
				field("pet" of Pet) { resolve { Cat() } }
			}
			Object<Cat>(Cat) {
				field("meows" of Boolean) { resolve { it.meows } }
			}
			Object<Dog>(Dog) {
				field("barks" of Boolean) { resolve { it.barks } }
			}
			Union(Pet with Cat or Dog)
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  pet {
			    ... on Cat { __typename meows }
			    ... on Dog { __typename barks }
			  }
			}
				""".trimIndent(),
			),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val pet = data["pet"] as Map<String, Any?>
		assertEquals(expected = "Cat", actual = pet["__typename"])
	}

	@Test
	fun testTypenameOnInterfaceImplementor() = runTest {
		val schema = GraphQL.schema {
			val Named by type
			val Dog by type
			Query {
				field("named" of Named) { resolve { DogImpl() } }
			}
			Interface(Named) {
				field("name" of String)
			}
			Object<DogImpl>(Dog implements Named) {
				field("name" of String) { resolve { it.name } }
			}
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute(
				"""
			{
			  named {
			    ... on Dog { __typename name }
			  }
			}
				""".trimIndent(),
			),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>

		@Suppress("UNCHECKED_CAST")
		val named = data["named"] as Map<String, Any?>
		assertEquals(expected = "Dog", actual = named["__typename"])
	}

	// "on any Object, Interface, or Union" covers selecting `__typename` *directly* on an abstract-typed field, with no
	// inline fragment — the form the two tests above do not reach. Both answer the runtime object type's name, which is
	// what graphql@17.0.2 answers for the same schemas.
	@Test
	fun typenameDirectlyOnAnAbstractTypedField() = runTest {
		val schema = GraphQL.schema {
			val Cat by type
			val Dog by type
			val Pet by type
			val Named by type
			Query {
				field("pet" of Pet) { resolve { Cat() } }
				field("named" of Named) { resolve { DogImpl() } }
			}
			Object<Cat>(Cat) {
				field("meows" of Boolean) { resolve { it.meows } }
			}
			Object<DogImpl>(Dog implements Named) {
				field("name" of String) { resolve { it.name } }
			}
			Interface(Named) {
				field("name" of String)
			}
			Union(Pet with Cat or Dog)
		}
		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute("{ pet { __typename } named { __typename } }"))

		assertEquals(
			actual = result["data"],
			expected = mapOf("pet" to mapOf("__typename" to "Cat"), "named" to mapOf("__typename" to "Dog")),
		)
	}

	// `__typename` is declared `String!`, which makes it a leaf that must not carry a selection — the error message
	// names the declared type, so this single assertion pins both the leaf-ness and the `String!` shape.
	@Test
	fun typenameIsALeafOfTypeNonNullString() {
		assertValidationRule(
			rule = ::ScalarLeavesRule,
			errors = listOf(
				"""
					Field "__typename" must not have a selection since type "String!" has no subfields.

					<document>:1:14
					1 | { __typename { name } }
					  |              ^
				""",
			),
			document = """
				|{ __typename { name } }
			""",
			schema = "type Query { a: Int }",
		)
	}

	// `__typename` takes no arguments, so any argument written for it is unknown.
	@Test
	fun typenameTakesNoArguments() {
		assertValidationRule(
			rule = ::ArgumentExistenceRule,
			errors = listOf(
				"""
					Unknown argument 'x' for field 'Query.__typename'.

					<document>:1:14
					1 | { __typename(x: 1) }
					  |              ^
				""",
			),
			document = """
				|{ __typename(x: 1) }
			""",
			schema = "type Query { a: Int }",
		)
	}

	private class Cat(val meows: Boolean = true)
	private class Dog(val barks: Boolean = true)
	private class DogImpl(val name: String = "Buddy")
}
