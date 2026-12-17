package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFragmentDefinition
import io.fluidsonic.graphql.GOperationDefinition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// GraphQL Spec — Descriptions
// https://spec.graphql.org/draft/#sec-Descriptions
class DescriptionTests {

	// Example № 3 verbatim: a described operation whose variable definitions and companion fragment each carry their
	// own description. `Description :: StringValue` admits both the block form used for the operation and the
	// single-quoted form used for the variables and the fragment.
	@Test
	fun testExample3ParsesWithDescriptionsOnOperationVariablesAndFragment() {
		val document = GDocument.parse(
			"\"\"\"\n" +
				"Request the current status of a time machine and its operator.\n" +
				"You can also check the status for a particular year.\n" +
				"**Warning:** certain years may trigger an anomaly in the space-time continuum.\n" +
				"\"\"\"\n" +
				"query GetTimeMachineStatus(\n" +
				"  \"The unique serial number of the time machine to inspect.\"\n" +
				"  \$machineId: ID!\n" +
				"  \"The year to check the status for.\"\n" +
				"  \$year: Int\n" +
				") {\n" +
				"  timeMachine(id: \$machineId) {\n" +
				"    ...TimeMachineDetails\n" +
				"    status(year: \$year)\n" +
				"  }\n" +
				"}\n" +
				"\n" +
				"\"Details about a time machine and its operator.\"\n" +
				"fragment TimeMachineDetails on TimeMachine {\n" +
				"  id\n" +
				"  model\n" +
				"  lastMaintenance\n" +
				"  operator {\n" +
				"    name\n" +
				"    licenseLevel\n" +
				"  }\n" +
				"}",
		).valueWithoutErrorsOrThrow()

		val operation = document.definitions[0] as GOperationDefinition

		assertEquals(
			actual = operation.description,
			expected = "Request the current status of a time machine and its operator.\n" +
				"You can also check the status for a particular year.\n" +
				"**Warning:** certain years may trigger an anomaly in the space-time continuum.",
		)
		assertEquals(
			actual = operation.variableDefinitions.map { it.description },
			expected = listOf(
				"The unique serial number of the time machine to inspect.",
				"The year to check the status for.",
			),
		)

		assertEquals(
			actual = (document.definitions[1] as GFragmentDefinition).description,
			expected = "Details about a time machine and its operator.",
		)
	}

	// "Description strings … occur immediately before the definition they describe" — a string anywhere else is not a
	// description but a syntax error.
	@Test
	fun testDescriptionMustPrecedeTheDefinition() {
		assertTrue(GDocument.parse("query \"desc\" Q { f }").errors.isNotEmpty(), "A string after the keyword is not a description.")
		assertTrue(GDocument.parse("{ \"d\" f }").errors.isNotEmpty(), "A string in a selection set is not a description.")
	}
}
