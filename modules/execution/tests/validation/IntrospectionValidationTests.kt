package testing
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GraphQL
import io.fluidsonic.graphql.schema
import io.fluidsonic.graphql.validate
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class IntrospectionValidationTests {

	@Test
	fun testFragments() = runTest {
		val document = """
			|{
			|  __schema {
			|    ...schemaFragment
			|  }
			|}
			|
			|fragment directiveFragment on __Directive {
			|  name
			|}
			|fragment enumValueFragment on __EnumValue {
			|  name
			|}
			|fragment fieldFragment on __Field {
			|  name
			|}
			|fragment inputValueFragment on __InputValue {
			|  name
			|}
			|fragment schemaFragment on __Schema {
			|  directives {
			|    ...directiveFragment
			|  }
			|  types {
			|    ...typeFragment
			|  }
			|}
			|fragment typeFragment on __Type {
			|  enumValues {
			|    ...enumValueFragment
			|  }
			|  fields {
			|    ...fieldFragment
			|  }
			|  inputFields {
			|    ...inputValueFragment
			|  }
			|  name
			|}
		""".trimMargin()

		val errors = GDocument.parse(document).valueOrThrow().validate(schema)
		assertEquals(expected = emptyList(), actual = errors)
	}

	// The default combination was the only one ever checked, which is how `includeDeprecated` going missing from
	// `__Field.args` and `__Directive.args` stayed hidden: only `inputValueDeprecation: true` asks for it, and every
	// codegen tool that wants deprecated input values does.
	@Test
	fun testEveryIntrospectionQueryOptionCombinationValidates() {
		for (options in allIntrospectionQueryOptions) {
			val document = GDocument.parse(introspectionQuery(options)).valueOrThrow()

			assertEquals(
				actual = document.validate(schema).map { it.message },
				expected = emptyList(),
				message = "getIntrospectionQuery($options) must validate against every schema.",
			)
		}
	}

	companion object {

		private val schema = GraphQL.schema {
			Query {}
		}
	}
}
