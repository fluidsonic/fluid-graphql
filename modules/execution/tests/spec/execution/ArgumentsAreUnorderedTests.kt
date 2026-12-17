package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GFieldResolver
import io.fluidsonic.graphql.GSchema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

// GraphQL Spec — Arguments Are Unordered
// https://spec.graphql.org/draft/#sec-Language.Arguments.Arguments-Are-Unordered
class ArgumentsAreUnorderedTests {

	// Examples № 11 and № 12 are the same field written with its two arguments in either order, and must be
	// "semantically identical". The key-order assertion is what actually pins that: `assertEquals` on a `Map` ignores
	// ordering, so an equality check alone would pass even if the syntactic order leaked into the coerced map.
	//
	// Uses the `execute(document: GDocument)` overload, which does not validate, so the subject is coercion itself.
	@Test
	fun testExamples11And12CoerceIdentically() = runTest {
		for (document in listOf("{ picture(width: 200, height: 100) }", "{ picture(height: 100, width: 200) }")) {
			var captured: Map<String, Any?>? = null

			val executor = GExecutor.default(
				schema = GSchema.parse("type Query { picture(width: Int, height: Int): String }").valueOrThrow(),
				fieldResolver = GFieldResolver<Any> {
					captured = arguments

					"resolved"
				},
			)

			val result = executor.execute(GDocument.parse(document).valueOrThrow())

			assertTrue(result.errors.isEmpty(), "Expected no errors for `$document`, got: ${result.errors}")

			val arguments = assertNotNull(captured, "The field resolver was not invoked for `$document`.")

			assertEquals(actual = arguments, expected = mapOf("width" to 200, "height" to 100), message = "coerced map for `$document`")
			assertEquals(actual = arguments.keys.toList(), expected = listOf("width", "height"), message = "key order for `$document`")
		}
	}
}
