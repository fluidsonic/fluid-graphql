package testing

import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GRootResolver
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.Object
import io.fluidsonic.graphql.default
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.resolve
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.type
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

// https://github.com/graphql/graphql-js/blob/master/src/execution/__tests__/union-interface-test.js
// https://spec.graphql.org/draft/#sec-Interfaces.Result-Coercion
// https://spec.graphql.org/draft/#sec-Unions.Result-Coercion
class UnionInterfaceExecutionTests {

	@Test
	fun testCanIntrospectOnUnionAndIntersectionTypes() = runTest {
		val document = """
			|{
			|  Named: __type(name: "Named") {
			|    kind
			|    name
			|    fields { name }
			|    interfaces { name }
			|    possibleTypes { name }
			|    enumValues { name }
			|    inputFields { name }
			|  }
			|  Mammal: __type(name: "Mammal") {
			|    kind
			|    name
			|    fields { name }
			|    interfaces { name }
			|    possibleTypes { name }
			|    enumValues { name }
			|    inputFields { name }
			|  }
			|  Pet: __type(name: "Pet") {
			|    kind
			|    name
			|    fields { name }
			|    interfaces { name }
			|    possibleTypes { name }
			|    enumValues { name }
			|    inputFields { name }
			|  }
			|}
		""".trimMargin()

		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(executor.execute(document))
		assertEquals(
			expected = mapOf(
				"data" to mapOf(
					"Named" to mapOf(
						"kind" to "INTERFACE",
						"name" to "Named",
						"fields" to listOf(mapOf("name" to "name")),
						"interfaces" to emptyList<Any>(),
						"possibleTypes" to listOf(
							mapOf("name" to "Person"),
							mapOf("name" to "Dog"),
							mapOf("name" to "Cat"),
						),
						"enumValues" to null,
						"inputFields" to null,
					),
					"Mammal" to mapOf(
						"kind" to "INTERFACE",
						"name" to "Mammal",
						"fields" to listOf(
							mapOf("name" to "progeny"),
							mapOf("name" to "mother"),
							mapOf("name" to "father"),
						),
						"interfaces" to listOf(mapOf("name" to "Life")),
						"possibleTypes" to listOf(
							mapOf("name" to "Person"),
							mapOf("name" to "Dog"),
							mapOf("name" to "Cat"),
						),
						"enumValues" to null,
						"inputFields" to null,
					),
					"Pet" to mapOf(
						"kind" to "UNION",
						"name" to "Pet",
						"fields" to null,
						"interfaces" to null,
						"possibleTypes" to listOf(
							mapOf("name" to "Dog"),
							mapOf("name" to "Cat"),
						),
						"enumValues" to null,
						"inputFields" to null,
					),
				),
			),
			actual = result,
		)
	}

	// FIXME If this query is invalid, then why does the JS lib unit-test it?!
// 	@Test
// 	fun `executes using union types`() {
// 		val document = GDocument.parse("""
// 			|{
// 			|  __typename
// 			|  name
// 			|  pets {
// 			|    __typename
// 			|    name
// 			|    barks
// 			|    meows
// 			|  }
// 			|}
// 		""".trimMargin())
//
// 		// FIXME simplify
// 		val context = GExecutor.default.createContext(
// 			schema = schema,
// 			document = document,
// 			rootValue = john
// 		).value!!
//
// 		val result = GExecutor.default.executeRequest(context = context)
//
// 		assertEquals(
// 			expected = mapOf(
// 				"data" to mapOf(
// 					"__typename" to "Person",
// 					"name" to "John",
// 					"pets" to listOf(
// 						mapOf(
// 							"__typename" to "Cat",
// 							"name" to "Garfield",
// 							"meows" to false
// 						),
// 						mapOf(
// 							"__typename" to "Dog",
// 							"name" to "Odie",
// 							"barks" to true
// 						)
// 					)
// 				)
// 			),
// 			actual = result
// 		)
// 	}

	// §3.7.3 in full: "the result coercion of the interface is the same as the result coercion of the object." The
	// requirement is the EQUALITY between the two positions, not any particular literal map — one Dog instance is
	// completed once through an interface-typed field and once through an object-typed one, and the two responses
	// must be indistinguishable. A literal-map assertion would still pass if both sides drifted together.
	// https://spec.graphql.org/draft/#sec-Interfaces.Result-Coercion
	@Test
	fun testInterfaceFieldCompletesIdenticallyToTheObjectField() = runTest {
		val odie = Dog(name = "Odie", barks = true)
		val schema = GraphQL.schema {
			val Dog by type
			val Pet by type

			Interface(Pet) {
				field("name" of String)
			}

			Object<Dog>(Dog implements Pet) {
				field("name" of String) { resolve { it.name } }
				field("barks" of Boolean) { resolve { it.barks } }
			}

			Query {
				field("petAsInterface" of Pet) { resolve { odie } }
				field("petAsObject" of Dog) { resolve { odie } }
			}
		}

		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute("{ a: petAsInterface { __typename name ... on Dog { barks } } b: petAsObject { __typename name barks } }"),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>

		assertEquals(actual = data["a"], expected = data["b"])
		assertEquals(actual = data["b"], expected = mapOf("__typename" to "Dog", "name" to "Odie", "barks" to true))
	}

	// The union twin of the test above — §3.8.1 states the same sentence for a union member.
	// https://spec.graphql.org/draft/#sec-Unions.Result-Coercion
	@Test
	fun testUnionFieldCompletesIdenticallyToTheObjectField() = runTest {
		val odie = Dog(name = "Odie", barks = true)
		val schema = GraphQL.schema {
			val Cat by type
			val Dog by type
			val Pet by type

			Object<Cat>(Cat) {
				field("name" of String) { resolve { it.name } }
				field("meows" of Boolean) { resolve { it.meows } }
			}

			Object<Dog>(Dog) {
				field("name" of String) { resolve { it.name } }
				field("barks" of Boolean) { resolve { it.barks } }
			}

			Union(Pet with Dog or Cat)

			Query {
				field("petAsUnion" of Pet) { resolve { odie } }
				field("petAsObject" of Dog) { resolve { odie } }
			}
		}

		val executor = GExecutor.default(schema = schema)
		val result = executor.serializeResult(
			executor.execute("{ a: petAsUnion { __typename ... on Dog { name barks } } b: petAsObject { __typename name barks } }"),
		)

		@Suppress("UNCHECKED_CAST")
		val data = result["data"] as Map<String, Any?>

		assertEquals(actual = data["a"], expected = data["b"])
		assertEquals(actual = data["b"], expected = mapOf("__typename" to "Dog", "name" to "Odie", "barks" to true))
	}

	@Test
	fun testExecutesUsingUnionTypesWithInlineFragments() = runTest {
		val document = """
			|{
			|  __typename
			|  name
			|  pets {
			|    __typename
			|    ... on Dog {
			|      name
			|      barks
			|    }
			|    ... on Cat {
			|      name
			|      meows
			|    }
			|  }
			|}
		""".trimMargin()

		val executor = GExecutor.default(
			schema = schema,
			rootResolver = GRootResolver.constant(john),
		)
		val result = executor.serializeResult(executor.execute(document))
		assertEquals(
			expected = mapOf(
				"data" to mapOf(
					"__typename" to "Person",
					"name" to "John",
					"pets" to listOf(
						mapOf(
							"__typename" to "Cat",
							"name" to "Garfield",
							"meows" to false,
						),
						mapOf(
							"__typename" to "Dog",
							"name" to "Odie",
							"barks" to true,
						),
					),
				),
			),
			actual = result,
		)
	}

	@Test
	fun testExecutesUsingInterfaceTypesWithInlineFragments() = runTest {
		val document = """
			|{
			|  __typename
			|  name
			|  friends {
			|    __typename
			|    name
			|    ... on Dog {
			|      barks
			|    }
			|    ... on Cat {
			|      meows
			|    }
			|    ... on Mammal {
			|      mother {
			|        __typename
			|        ... on Dog {
			|          name
			|          barks
			|        }
			|        ... on Cat {
			|          name
			|          meows
			|        }
			|      }
			|    }
			|  }
			|}
		""".trimMargin()

		val executor = GExecutor.default(
			schema = schema,
			rootResolver = GRootResolver.constant(john),
		)
		val result = executor.serializeResult(executor.execute(document))
		assertEquals(
			expected = mapOf(
				"data" to mapOf(
					"__typename" to "Person",
					"name" to "John",
					"friends" to listOf(
						mapOf(
							"__typename" to "Person",
							"name" to "Liz",
							"mother" to null,
						),
						mapOf(
							"__typename" to "Dog",
							"name" to "Odie",
							"barks" to true,
							"mother" to mapOf(
								"__typename" to "Dog",
								"name" to "Odie's Mom",
								"barks" to true,
							),
						),
					),
				),
			),
			actual = result,
		)
	}

	@Test
	fun testAcceptsFragmentConditionsOfAbstractTypes() = runTest {
		val document = """
			|{
			|  __typename
			|  name
			|  pets {
			|    ...PetFields,
			|    ...on Mammal {
			|      mother {
			|        ...ProgenyFields
			|      }
			|    }
			|  }
			|  friends { ...FriendFields }
			|}
			|
			|fragment PetFields on Pet {
			|  __typename
			|  ... on Dog {
			|    name
			|    barks
			|  }
			|  ... on Cat {
			|    name
			|    meows
			|  }
			|}
			|
			|fragment FriendFields on Named {
			|  __typename
			|  name
			|  ... on Dog {
			|    barks
			|  }
			|  ... on Cat {
			|    meows
			|  }
			|}
			|
			|fragment ProgenyFields on Life {
			|  progeny {
			|    __typename
			|  }
			|}
		""".trimMargin()

		val executor = GExecutor.default(
			schema = schema,
			rootResolver = GRootResolver.constant(john),
		)
		val result = executor.serializeResult(executor.execute(document))
		assertEquals(
			expected = mapOf(
				"data" to mapOf(
					"__typename" to "Person",
					"name" to "John",
					"pets" to listOf(
						mapOf(
							"__typename" to "Cat",
							"name" to "Garfield",
							"meows" to false,
							"mother" to mapOf(
								"progeny" to listOf(mapOf("__typename" to "Cat")),
							),
						),
						mapOf(
							"__typename" to "Dog",
							"name" to "Odie",
							"barks" to true,
							"mother" to mapOf(
								"progeny" to listOf(mapOf("__typename" to "Dog")),
							),
						),
					),
					"friends" to listOf(
						mapOf(
							"__typename" to "Person",
							"name" to "Liz",
						),
						mapOf(
							"__typename" to "Dog",
							"name" to "Odie",
							"barks" to true,
						),
					),
				),
			),
			actual = result,
		)
	}

	companion object {

		private val garfield = Cat(
			name = "Garfield",
			meows = false,
			mother = Cat(
				name = "Garfield's Mom",
				meows = false,
			),
		)

		private val odie = Dog(
			name = "Odie",
			barks = true,
			mother = Dog(
				name = "Odie's Mom",
				barks = true,
			),
		)

		private val liz = Person(
			name = "Liz",
		)

		private val john = Person(
			name = "John",
			pets = listOf(garfield, odie),
			friends = listOf(liz, odie),
		)

		private val schema = GraphQL.schema {

			val Cat by type
			val Dog by type
			val Life by type
			val Mammal by type
			val Named by type
			val Pet by type
			val Person by type

			Query(Person)

			Object<Person>(Person implements Named and Mammal and Life) {
				field("name" of String) {
					resolve { it.name }
				}
				field("pets" of List(Pet)) {
					resolve { it.pets }
				}
				field("friends" of List(Named)) {
					resolve { it.friends }
				}
				field("progeny" of List(Person)) {
					resolve { it.progeny }
				}
				field("mother" of Person) {
					resolve { it.mother }
				}
				field("father" of Person) {
					resolve { it.father }
				}
			}

			Interface(Named) {
				field("name" of String)
			}

			Interface(Life) {
				field("progeny" of List(Life))
			}

			Interface(Mammal implements Life) {
				field("progeny" of List(Mammal))
				field("mother" of Mammal)
				field("father" of Mammal)
			}

			Object<Dog>(Dog implements Mammal and Life and Named) {
				field("name" of String) {
					resolve { it.name }
				}
				field("barks" of Boolean) {
					resolve { it.barks }
				}
				field("progeny" of List(Dog)) {
					resolve { it.progeny }
				}
				field("mother" of Dog) {
					resolve { it.mother }
				}
				field("father" of Dog) {
					resolve { it.father }
				}
			}

			Object<Cat>(Cat implements Mammal and Life and Named) {
				field("name" of String) {
					resolve { it.name }
				}
				field("meows" of Boolean) {
					resolve { it.meows }
				}
				field("progeny" of List(Cat)) {
					resolve { it.progeny }
				}
				field("mother" of Cat) {
					resolve { it.mother }
				}
				field("father" of Cat) {
					resolve { it.father }
				}
			}

			Union(Pet with Dog or Cat)
		}
	}

	private class Cat(var name: String, var meows: Boolean, var mother: Cat? = null, var father: Cat? = null, var progeny: List<Cat> = emptyList()) {

		init {
			mother?.let { it.progeny += this }
			father?.let { it.progeny += this }
		}

		override fun toString() = "Cat($name)"
	}

	private class Dog(var name: String, var barks: Boolean, var mother: Dog? = null, var father: Dog? = null, var progeny: List<Dog> = emptyList()) {

		init {
			mother?.let { it.progeny += this }
			father?.let { it.progeny += this }
		}

		override fun toString() = "Dog($name)"
	}

	private class Person(
		var name: String,
		var pets: List<Any> = emptyList(),
		var friends: List<Any> = emptyList(),
		var mother: Person? = null,
		var father: Person? = null,
		var progeny: List<Person> = emptyList(),
	) {

		init {
			mother?.let { it.progeny += this }
			father?.let { it.progeny += this }
		}

		override fun toString() = "Person($name)"
	}
}
