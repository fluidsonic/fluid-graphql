package testing

import io.fluidsonic.graphql.GSchemaCoordinate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GSchemaCoordinateTests {

	@Test
	fun testParseTypeCoordinate() {
		val coordinate = GSchemaCoordinate.parse("Business").valueOrThrow()

		assertEquals(actual = coordinate, expected = GSchemaCoordinate.TypeCoordinate(typeName = "Business"))
	}

	@Test
	fun testParseMemberCoordinate() {
		val coordinate = GSchemaCoordinate.parse("Business.name").valueOrThrow()

		assertEquals(
			actual = coordinate,
			expected = GSchemaCoordinate.MemberCoordinate(typeName = "Business", memberName = "name"),
		)
	}

	@Test
	fun testParseArgumentCoordinate() {
		val coordinate = GSchemaCoordinate.parse("Query.searchBusiness(criteria:)").valueOrThrow()

		assertEquals(
			actual = coordinate,
			expected = GSchemaCoordinate.ArgumentCoordinate(typeName = "Query", fieldName = "searchBusiness", argumentName = "criteria"),
		)
	}

	@Test
	fun testParseDirectiveCoordinate() {
		val coordinate = GSchemaCoordinate.parse("@private").valueOrThrow()

		assertEquals(actual = coordinate, expected = GSchemaCoordinate.DirectiveCoordinate(directiveName = "private"))
	}

	@Test
	fun testParseDirectiveArgumentCoordinate() {
		val coordinate = GSchemaCoordinate.parse("@private(scope:)").valueOrThrow()

		assertEquals(
			actual = coordinate,
			expected = GSchemaCoordinate.DirectiveArgumentCoordinate(directiveName = "private", argumentName = "scope"),
		)
	}

	@Test
	fun testParseRejectsEmptyString() {
		val result = GSchemaCoordinate.parse("")

		assertTrue(result.errors.isNotEmpty())
	}

	@Test
	fun testParseRejectsWhitespaceInsideTypeCoordinate() {
		val result = GSchemaCoordinate.parse("Business name")

		assertTrue(result.errors.isNotEmpty())
	}

	@Test
	fun testParseRejectsWhitespaceInsideArgumentCoordinate() {
		val result = GSchemaCoordinate.parse("Query.searchBusiness(criteria: )")

		assertTrue(result.errors.isNotEmpty())
	}

	@Test
	fun testParseRejectsLeadingWhitespace() {
		val result = GSchemaCoordinate.parse(" Business")

		assertTrue(result.errors.isNotEmpty())
	}

	@Test
	fun testParseRejectsTrailingWhitespace() {
		val result = GSchemaCoordinate.parse("Business ")

		assertTrue(result.errors.isNotEmpty())
	}

	@Test
	fun testParseRejectsMissingClosingParenthesisInArgumentCoordinate() {
		val result = GSchemaCoordinate.parse("Query.searchBusiness(criteria:")

		assertTrue(result.errors.isNotEmpty())
	}

	@Test
	fun testParseRejectsMissingColonInArgumentCoordinate() {
		val result = GSchemaCoordinate.parse("Query.searchBusiness(criteria)")

		assertTrue(result.errors.isNotEmpty())
	}

	@Test
	fun testParseRejectsMissingArgumentNameInDirectiveArgumentCoordinate() {
		val result = GSchemaCoordinate.parse("@private()")

		assertTrue(result.errors.isNotEmpty())
	}

	@Test
	fun testParseRejectsDoubleAt() {
		val result = GSchemaCoordinate.parse("@@private")

		assertTrue(result.errors.isNotEmpty())
	}

	@Test
	fun testParseRejectsTrailingGarbageAfterTypeCoordinate() {
		val result = GSchemaCoordinate.parse("Business!")

		assertTrue(result.errors.isNotEmpty())
	}

	@Test
	fun testPrintTypeCoordinateRoundTrips() {
		assertEquals(actual = GSchemaCoordinate.TypeCoordinate(typeName = "Business").toString(), expected = "Business")
	}

	@Test
	fun testPrintMemberCoordinateRoundTrips() {
		assertEquals(
			actual = GSchemaCoordinate.MemberCoordinate(typeName = "Business", memberName = "name").toString(),
			expected = "Business.name",
		)
	}

	@Test
	fun testPrintArgumentCoordinateRoundTrips() {
		assertEquals(
			actual = GSchemaCoordinate.ArgumentCoordinate(typeName = "Query", fieldName = "searchBusiness", argumentName = "criteria").toString(),
			expected = "Query.searchBusiness(criteria:)",
		)
	}

	@Test
	fun testPrintDirectiveCoordinateRoundTrips() {
		assertEquals(actual = GSchemaCoordinate.DirectiveCoordinate(directiveName = "private").toString(), expected = "@private")
	}

	@Test
	fun testPrintDirectiveArgumentCoordinateRoundTrips() {
		assertEquals(
			actual = GSchemaCoordinate.DirectiveArgumentCoordinate(directiveName = "private", argumentName = "scope").toString(),
			expected = "@private(scope:)",
		)
	}
}
