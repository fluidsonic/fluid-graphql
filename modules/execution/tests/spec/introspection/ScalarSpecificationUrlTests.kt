// GraphQL Spec — Custom Scalars
// https://spec.graphql.org/draft/#sec-Scalars.Custom-Scalars
// `builtinScalar_cannotBeGivenASpecificationUrl` and `builtinScalars_mustNotReportASpecificationUrl` pin §3.13.4's
// own "must not appear on built-in scalar types" clause.
// https://spec.graphql.org/draft/#sec--specifiedBy
// Every expectation was produced by executing graphql@17.0.2.
package testing

import io.fluidsonic.graphql.GErrorException
import io.fluidsonic.graphql.GExecutor
import io.fluidsonic.graphql.GSchema
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

@Suppress("UNCHECKED_CAST")
private suspend fun introspect(sdl: String, document: String): Map<String, Any?> {
	val executor = GExecutor.default(schema = GSchema.parse(sdl).valueOrThrow())

	return executor.serializeResult(executor.execute(document))["data"] as Map<String, Any?>
}

class ScalarSpecificationUrlTests {

	// "Custom scalar specification URLs … should be provided via the `@specifiedBy` directive or the `specifiedByURL`
	// introspection field." A custom scalar without the directive reports `null`, the same as upstream.
	@Test
	fun customScalarWithSpecifiedBy_reportsItsUrl() = runTest {
		val data = introspect(
			sdl = "scalar UUID @specifiedBy(url: \"https://tools.ietf.org/html/rfc4122\") scalar Bare type Query { f: UUID, g: Bare }",
			document = "{ uuid: __type(name: \"UUID\") { specifiedByURL } bare: __type(name: \"Bare\") { specifiedByURL } }",
		)

		assertEquals(actual = (data["uuid"] as Map<*, *>)["specifiedByURL"], expected = "https://tools.ietf.org/html/rfc4122")
		assertEquals(actual = (data["bare"] as Map<*, *>)["specifiedByURL"], expected = null)
	}

	// "Built-in scalar types must not provide a `specifiedByURL`." Upstream reports
	// `Int: { name: 'Int', specifiedByURL: null }` and `GraphQLInt.specifiedByURL` is `undefined` on the type object.
	@Suppress("UNCHECKED_CAST")
	@Test
	fun builtinScalars_mustNotReportASpecificationUrl() = runTest {
		val data = introspect(
			sdl = "scalar UUID @specifiedBy(url: \"https://tools.ietf.org/html/rfc4122\") type Query { a: Int, b: Float, c: String, d: Boolean, e: ID, f: UUID }",
			document = "{ __schema { types { name specifiedByURL } } }",
		)
		val urlsByName = ((data["__schema"] as Map<String, Any?>)["types"] as List<Map<String, Any?>>)
			.associate { it["name"] as String to it["specifiedByURL"] as String? }

		assertEquals(
			actual = listOf("Boolean", "Float", "ID", "Int", "String").associateWith { urlsByName.getValue(it) },
			expected = mapOf("Boolean" to null, "Float" to null, "ID" to null, "Int" to null, "String" to null),
		)

		// The control: the custom scalar in the very same schema does report one, so the nulls above are not vacuous.
		assertEquals(actual = urlsByName.getValue("UUID"), expected = "https://tools.ietf.org/html/rfc4122")
	}

	// A built-in scalar cannot be given one at all: neither by extending it nor by redefining it. The extension message
	// is byte-identical to graphql@17.0.2's. The redefinition is where fluid is deliberately stricter — upstream
	// discards an SDL redefinition of a built-in scalar silently.
	@Test
	fun builtinScalar_cannotBeGivenASpecificationUrl() {
		assertEquals(
			actual = assertFailsWith<GErrorException> {
				GSchema.parse("extend scalar Int @specifiedBy(url: \"https://example.com\")\ntype Query { a: Int }").valueOrThrow()
			}.errors.single().message,
			expected = "Cannot extend type \"Int\" because it is not defined.",
		)

		assertEquals(
			actual = assertFailsWith<GErrorException> {
				GSchema.parse("scalar Int @specifiedBy(url: \"https://example.com\")\ntype Query { a: Int }").valueOrThrow()
			}.errors.single().message,
			expected = "Cannot redefine built-in scalar type \"Int\".",
		)
	}
}
