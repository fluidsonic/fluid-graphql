package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GFieldResolver
import io.fluidsonic.graphql.GSchema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// GraphQL Spec — Resolving Abstract Types
// A value whose concrete object type cannot be determined is a *field* error at the position of the field that
// holds it, so the nearest nullable position absorbs the null and the error's path names that position — exactly
// like any other execution error. The error must therefore not escape the field frame, because only that frame
// knows the field's own nullability and, inside a list, its index.
//
// The schema is parsed from SDL so that no type carries a `kotlinType`, which makes fluid's `kotlinType`-based
// matching fail for every value — the only way to reach this branch deliberately.
//
// Verified against graphql@17.0.2 with the same SDL and documents (its resolution fails for the same reason:
// neither `resolveType` nor `isTypeOf` is provided):
//   { wrapper { pet { name } } }   -> data= {"wrapper":{"pet":null}}     ERROR path= ["wrapper","pet"]
//   { wrapper { pets { name } } }  -> data= {"wrapper":{"pets":[null]}}  ERROR path= ["wrapper","pets",0]
//   { wrapper { petNN { name } } } -> data= {"wrapper":null}             ERROR path= ["wrapper","petNN"]
// Upstream's message names `resolveType`/`isTypeOf`; fluid's names the Kotlin class it could not match, which is
// the actionable detail on this platform, so only the shape and the path are asserted here.
// A UNION reaches the very same `resolveAbstractType`, and the failure shape was re-measured against fluid rather
// than argued from the shared code path: nullable -> data {wrapper:{petUnion:null}} path [wrapper,petUnion];
// non-null -> data {wrapper:null} path [wrapper,petUnionNN]; list element -> data {wrapper:{petUnions:[null]}}
// path [wrapper,petUnions,0]. graphql@17.0.2 answers the identical shape (`data = {"firstSearchResult":null}` plus
// one error for the nullable case); only the message wording differs, which is the divergence noted above.
// https://spec.graphql.org/draft/#sec-Value-Completion.Resolving-Abstract-Types
// https://spec.graphql.org/draft/#ResolveAbstractType()
// https://spec.graphql.org/draft/#sec-Handling-Execution-Errors
// https://spec.graphql.org/draft/#sec-Interfaces.Result-Coercion
// https://spec.graphql.org/draft/#sec-Unions.Result-Coercion
class AbstractTypeResolutionTests {

	private val schema: GSchema = GSchema.parse(
		"""
		|interface Pet { name: String }
		|type Dog implements Pet { name: String }
		|type Cat { name: String }
		|union Pets = Dog | Cat
		|type Wrapper {
		|  pet: Pet, petNN: Pet!, pets: [Pet], petTyped: Pet
		|  petUnion: Pets, petUnionNN: Pets!, petUnions: [Pets], petUnionTyped: Pets
		|}
		|type Query { wrapper: Wrapper }
		""".trimMargin(),
	).valueOrThrow()

	private val resolver = GFieldResolver<Any> { parent ->
		when (fieldDefinition.name) {
			"wrapper" -> emptyMap<String, Any?>()
			"pet", "petNN", "petUnion", "petUnionNN" -> mapOf("name" to "Rex")
			"pets", "petUnions" -> listOf(mapOf("name" to "Rex"))
			// The value graphql-js's `defaultTypeResolver` resolves without any hook at all.
			"petTyped", "petUnionTyped" -> mapOf("__typename" to "Dog", "name" to "Rex")
			// This executor-level resolver intercepts every field unconditionally, introspection fields included, so
			// `__typename` must be delegated rather than treated like an ordinary field — otherwise it hits the `else`
			// branch below, whose `parent as Map<*, *>` cast fails once resolution actually reaches a `__typename`
			// selection under `petTyped`/`petUnionTyped`, which no test did before the default resolver existed.
			"__typename" -> next()
			else -> (parent as Map<*, *>)["name"]
		}
	}

	private suspend fun serialize(documentSource: String): Map<String, Any?> {
		val executor = GExecutor.default(schema = schema, fieldResolver = resolver)

		return executor.serializeResult(executor.execute(GDocument.parse(documentSource).valueOrThrow()))
	}

	// Every one of these is a field error, never a request error, so the "data" key must be present throughout.
	private fun assertSingleFieldErrorPath(result: Map<String, Any?>, expected: List<Any>) {
		assertTrue(result.containsKey("data"), "expected the 'data' key to be present but got: $result")

		val errors = result["errors"] as List<*>
		assertEquals(actual = errors.size, expected = 1, message = "expected exactly one error but got: $result")
		assertEquals(actual = (errors.single() as Map<*, *>)["path"], expected = expected)
	}

	@Test
	fun testUnresolvableAbstractTypeInNullablePosition_nullifiesOnlyThatField() = runTest {
		val result = serialize("{ wrapper { pet { name } } }")

		assertEquals(actual = result["data"], expected = mapOf("wrapper" to mapOf("pet" to null)))
		assertSingleFieldErrorPath(result, listOf("wrapper", "pet"))
	}

	// The list-element frame must keep its index, so the failure nullifies that one element rather than the list.
	@Test
	fun testUnresolvableAbstractTypeInListElement_nullifiesOnlyThatElement() = runTest {
		val result = serialize("{ wrapper { pets { name } } }")

		assertEquals(actual = result["data"], expected = mapOf("wrapper" to mapOf("pets" to listOf(null))))
		assertSingleFieldErrorPath(result, listOf("wrapper", "pets", 0))
	}

	@Test
	fun testUnresolvableAbstractTypeInNonNullPosition_nullifiesTheParent() = runTest {
		val result = serialize("{ wrapper { petNN { name } } }")

		assertEquals(actual = result["data"], expected = mapOf("wrapper" to null))
		assertSingleFieldErrorPath(result, listOf("wrapper", "petNN"))
	}

	// The union half of R1, in all three nullability positions. One `resolveAbstractType` serves §3.7.3 and §3.8.1,
	// so these pin that the union arm really does take the same path the interface arm does.
	// https://spec.graphql.org/draft/#sec-Unions.Result-Coercion
	@Test
	fun testUnresolvableUnionMemberInNullablePosition_nullifiesOnlyThatField() = runTest {
		val result = serialize("{ wrapper { petUnion { ... on Dog { name } } } }")

		assertEquals(actual = result["data"], expected = mapOf("wrapper" to mapOf("petUnion" to null)))
		assertSingleFieldErrorPath(result, listOf("wrapper", "petUnion"))
	}

	// https://spec.graphql.org/draft/#sec-Unions.Result-Coercion
	@Test
	fun testUnresolvableUnionMemberInListElement_nullifiesOnlyThatElement() = runTest {
		val result = serialize("{ wrapper { petUnions { ... on Dog { name } } } }")

		assertEquals(actual = result["data"], expected = mapOf("wrapper" to mapOf("petUnions" to listOf(null))))
		assertSingleFieldErrorPath(result, listOf("wrapper", "petUnions", 0))
	}

	// https://spec.graphql.org/draft/#sec-Unions.Result-Coercion
	@Test
	fun testUnresolvableUnionMemberInNonNullPosition_nullifiesTheParent() = runTest {
		val result = serialize("{ wrapper { petUnionNN { ... on Dog { name } } } }")

		assertEquals(actual = result["data"], expected = mapOf("wrapper" to null))
		assertSingleFieldErrorPath(result, listOf("wrapper", "petUnionNN"))
	}

	// Task #58's default resolver: a resolved `Map` carrying a `"__typename"` string entry names its own concrete
	// object type outright, taking precedence over `kotlinType`-based matching — exactly what graphql-js's
	// `defaultTypeResolver` resolves with no author-supplied hook whatsoever. Measured against graphql@17.0.2 on
	// this very shape, upstream answers `{"pet":{"name":"Rex","__typename":"Dog","barks":"woof"}}` with no errors,
	// for an interface and for a union alike; fluid now answers the analogous shape the same way. These two tests
	// used to be a DIVERGENCE PIN asserting the old field-error shape — see git history for that version — and are
	// rewritten here to assert success now that the default resolver has landed.
	// https://spec.graphql.org/draft/#sec-Interfaces.Result-Coercion
	@Test
	fun testTypenameCarryingValueResolvesForAnInterface() = runTest {
		val result = serialize("{ wrapper { petTyped { __typename name } } }")

		assertEquals(actual = result["data"], expected = mapOf("wrapper" to mapOf("petTyped" to mapOf("__typename" to "Dog", "name" to "Rex"))))
		assertEquals(actual = result["errors"], expected = null)
	}

	// https://spec.graphql.org/draft/#sec-Unions.Result-Coercion
	@Test
	fun testTypenameCarryingValueResolvesForAUnion() = runTest {
		val result = serialize("{ wrapper { petUnionTyped { __typename ... on Dog { name } } } }")

		assertEquals(actual = result["data"], expected = mapOf("wrapper" to mapOf("petUnionTyped" to mapOf("__typename" to "Dog", "name" to "Rex"))))
		assertEquals(actual = result["errors"], expected = null)
	}
}
