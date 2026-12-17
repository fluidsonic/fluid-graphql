// GraphQL Spec — Schema Coordinates
// https://spec.graphql.org/draft/#sec-Schema-Coordinates
package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GErrorException
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GSchemaCoordinate
import io.fluidsonic.graphql.GSchemaElement
import io.fluidsonic.graphql.resolve
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull

private fun assertGSchemaCoordinateResolutionError(action: () -> Unit) {
	assertFailsWith<GErrorException> { action() }
}

// The schema and coordinates from the specification's own worked example table.
// https://spec.graphql.org/draft/#sec-Schema-Coordinates.Examples
private val exampleSchema = GSchema(
	GDocument.parse(
		"""
		type Query {
			searchBusiness(criteria: SearchCriteria!): [Business]
		}

		input SearchCriteria {
			name: String
			filter: SearchFilter
		}

		enum SearchFilter {
			OPEN_NOW
			DELIVERS_TAKEOUT
			VEGETARIAN_MENU
		}

		type Business {
			id: ID
			name: String
			email: String @private(scope: "loggedIn")
		}

		directive @private(scope: String!) on FIELD_DEFINITION
		""".trimIndent(),
	).valueOrThrow(),
)

class SchemaCoordinateTests {

	@Test
	fun testResolvesNamedType() {
		val element = exampleSchema.resolve(GSchemaCoordinate.parse("Business").valueOrThrow())

		val type = (element as GSchemaElement.Type).type
		assertEquals(actual = type.name, expected = "Business")
	}

	@Test
	fun testResolvesField() {
		val element = exampleSchema.resolve(GSchemaCoordinate.parse("Business.name").valueOrThrow())

		val field = (element as GSchemaElement.Field).field
		assertEquals(actual = field.name, expected = "name")
	}

	@Test
	fun testResolvesInputField() {
		val element = exampleSchema.resolve(GSchemaCoordinate.parse("SearchCriteria.filter").valueOrThrow())

		val inputField = (element as GSchemaElement.InputField).inputField
		assertEquals(actual = inputField.name, expected = "filter")
	}

	@Test
	fun testResolvesEnumValue() {
		val element = exampleSchema.resolve(GSchemaCoordinate.parse("SearchFilter.OPEN_NOW").valueOrThrow())

		val enumValue = (element as GSchemaElement.EnumValue).enumValue
		assertEquals(actual = enumValue.name, expected = "OPEN_NOW")
	}

	@Test
	fun testResolvesFieldArgument() {
		val element = exampleSchema.resolve(GSchemaCoordinate.parse("Query.searchBusiness(criteria:)").valueOrThrow())

		val argument = (element as GSchemaElement.FieldArgument).argument
		assertEquals(actual = argument.name, expected = "criteria")
	}

	@Test
	fun testResolvesDirective() {
		val element = exampleSchema.resolve(GSchemaCoordinate.parse("@private").valueOrThrow())

		val directive = (element as GSchemaElement.Directive).directive
		assertEquals(actual = directive.name, expected = "private")
	}

	@Test
	fun testResolvesDirectiveArgument() {
		val element = exampleSchema.resolve(GSchemaCoordinate.parse("@private(scope:)").valueOrThrow())

		val argument = (element as GSchemaElement.DirectiveArgument).argument
		assertEquals(actual = argument.name, expected = "scope")
	}

	// "If the schema element cannot be found, the resolve function will not yield a value (without raising an error)."
	// https://spec.graphql.org/draft/#sec-Schema-Coordinates.Resolving-a-Schema-Coordinate
	@Test
	fun testMissingLeafFieldResolvesToNull() {
		val element = exampleSchema.resolve(GSchemaCoordinate.parse("Business.nonExistentField").valueOrThrow())

		assertNull(element)
	}

	@Test
	fun testMissingLeafEnumValueResolvesToNull() {
		val element = exampleSchema.resolve(GSchemaCoordinate.parse("SearchFilter.NON_EXISTENT").valueOrThrow())

		assertNull(element)
	}

	@Test
	fun testMissingLeafFieldArgumentResolvesToNull() {
		val element = exampleSchema.resolve(GSchemaCoordinate.parse("Query.searchBusiness(nonExistent:)").valueOrThrow())

		assertNull(element)
	}

	@Test
	fun testMissingLeafDirectiveResolvesToNull() {
		val element = exampleSchema.resolve(GSchemaCoordinate.parse("@nonExistentDirective").valueOrThrow())

		assertNull(element)
	}

	@Test
	fun testMissingLeafDirectiveArgumentResolvesToNull() {
		val element = exampleSchema.resolve(GSchemaCoordinate.parse("@private(nonExistent:)").valueOrThrow())

		assertNull(element)
	}

	// "However, an error will be raised if any non-leaf nodes within a schema coordinate cannot be found in the schema."
	// https://spec.graphql.org/draft/#sec-Schema-Coordinates.Resolving-a-Schema-Coordinate
	@Test
	fun testMissingNonLeafTypeInMemberCoordinateRaisesError() {
		assertGSchemaCoordinateResolutionError { exampleSchema.resolve(GSchemaCoordinate.parse("NonExistentType.field").valueOrThrow()) }
	}

	@Test
	fun testMissingNonLeafTypeInArgumentCoordinateRaisesError() {
		assertGSchemaCoordinateResolutionError {
			exampleSchema.resolve(GSchemaCoordinate.parse("NonExistentType.field(arg:)").valueOrThrow())
		}
	}

	@Test
	fun testMissingNonLeafFieldInArgumentCoordinateRaisesError() {
		assertGSchemaCoordinateResolutionError {
			exampleSchema.resolve(GSchemaCoordinate.parse("Query.nonExistentField(arg:)").valueOrThrow())
		}
	}

	@Test
	fun testMissingNonLeafDirectiveInDirectiveArgumentCoordinateRaisesError() {
		assertGSchemaCoordinateResolutionError {
			exampleSchema.resolve(GSchemaCoordinate.parse("@nonExistentDirective(arg:)").valueOrThrow())
		}
	}

	@Test
	fun testMemberCoordinateOnWrongTypeKindRaisesError() {
		assertGSchemaCoordinateResolutionError { exampleSchema.resolve(GSchemaCoordinate.parse("ID.foo").valueOrThrow()) }
	}

	@Test
	fun testArgumentCoordinateOnWrongTypeKindRaisesError() {
		assertGSchemaCoordinateResolutionError {
			exampleSchema.resolve(GSchemaCoordinate.parse("SearchFilter.foo(arg:)").valueOrThrow())
		}
	}
}
