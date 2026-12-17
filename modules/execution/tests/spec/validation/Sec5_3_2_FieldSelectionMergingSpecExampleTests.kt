package testing

import io.fluidsonic.graphql.SelectionUnambiguityRule
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.schema
import kotlin.test.Test

// GraphQL Spec — Field Selection Merging
// https://spec.graphql.org/draft/#sec-Field-Selection-Merging.Explanatory-Text
//
// §5.3.2's own worked examples, on the Dog/Cat/Pet type system the section is written against. Every expectation here
// was confirmed against graphql@17.0.2 on the same input — same message, same count, same locations.
class Sec5_3_2_FieldSelectionMergingSpecExampleTests {

	// Example № 127, `mergeIdenticalFieldsWithIdenticalValues`.
	@Test
	fun testAcceptsMergeIdenticalFieldsWithIdenticalValues() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = emptyList(),
			document = """
				|fragment f on Dog { doesKnowCommand(dogCommand: ${'$'}dogCommand) doesKnowCommand(dogCommand: ${'$'}dogCommand) }
			""",
			schema = DOG_CAT_SCHEMA,
		)
	}

	// Counter Example № 128, `conflictingBecauseAlias`.
	@Test
	fun testRejectsConflictingBecauseAlias() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = conflictingBecauseAliasErrors,
			document = """
				|fragment conflictingBecauseAlias on Dog { name: nickname name }
			""",
			schema = DOG_CAT_SCHEMA,
		)
	}

	// Counter Example № 129, `conflictingArgsOnValues`.
	@Test
	fun testRejectsConflictingArgsOnValues() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = conflictingArgsOnValuesErrors,
			document = """
				|fragment f on Dog { doesKnowCommand(dogCommand: SIT) doesKnowCommand(dogCommand: HEEL) }
			""",
			schema = DOG_CAT_SCHEMA,
		)
	}

	// Counter Example № 129, `conflictingArgsValueAndVar`.
	@Test
	fun testRejectsConflictingArgsValueAndVar() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = conflictingArgsValueAndVarErrors,
			document = """
				|fragment f on Dog { doesKnowCommand(dogCommand: SIT) doesKnowCommand(dogCommand: ${'$'}dogCommand) }
			""",
			schema = DOG_CAT_SCHEMA,
		)
	}

	// Counter Example № 129, `conflictingArgsWithVars`.
	@Test
	fun testRejectsConflictingArgsWithVars() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = conflictingArgsWithVarsErrors,
			document = """
				|fragment f on Dog { doesKnowCommand(dogCommand: ${'$'}varOne) doesKnowCommand(dogCommand: ${'$'}varTwo) }
			""",
			schema = DOG_CAT_SCHEMA,
		)
	}

	// Counter Example № 129, `differingArgs` — omitting the argument altogether conflicts too.
	@Test
	fun testRejectsDifferingArgs() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = differingArgsErrors,
			document = """
				|fragment f on Dog { doesKnowCommand(dogCommand: SIT) doesKnowCommand }
			""",
			schema = DOG_CAT_SCHEMA,
		)
	}

	// Example № 130, `safeDifferingFields` — two mutually exclusive object types, so the field names need not match.
	@Test
	fun testAcceptsSafeDifferingFields() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = emptyList(),
			document = """
				|fragment f on Pet { ... on Dog { volume: barkVolume } ... on Cat { volume: meowVolume } }
			""",
			schema = DOG_CAT_SCHEMA,
		)
	}

	// Example № 130, `safeDifferingArgs`.
	@Test
	fun testAcceptsSafeDifferingArgs() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = emptyList(),
			document = """
				|fragment f on Pet { ... on Dog { doesKnowCommand(dogCommand: SIT) } ... on Cat { doesKnowCommand(catCommand: JUMP) } }
			""",
			schema = DOG_CAT_SCHEMA,
		)
	}

	// Counter Example № 131, `conflictingDifferingResponses` — mutual exclusivity waives the name and argument checks
	// but never the response shape.
	@Test
	fun testRejectsConflictingDifferingResponses() {
		assertValidationRule(
			rule = ::SelectionUnambiguityRule,
			errors = conflictingDifferingResponsesErrors,
			document = """
				|fragment f on Pet { ... on Dog { someValue: nickname } ... on Cat { someValue: meowVolume } }
			""",
			schema = DOG_CAT_SCHEMA,
		)
	}
}

// §5.3.2's own type system, as the section's examples assume it.
private const val DOG_CAT_SCHEMA = """
	|enum DogCommand { SIT DOWN HEEL }
	|enum CatCommand { JUMP }
	|interface Pet { name: String }
	|type Dog implements Pet { name: String nickname: String barkVolume: Int doesKnowCommand(dogCommand: DogCommand): Boolean }
	|type Cat implements Pet { name: String nickname: String meowVolume: Int doesKnowCommand(catCommand: CatCommand): Boolean }
	|type Query { pet: Pet }
"""

private const val DIFFERING_ARGUMENTS_REASON =
	"""Fields "doesKnowCommand" conflict because they have differing arguments. Use different aliases on the fields to fetch both if this was intentional."""

private val conflictingBecauseAliasErrors = listOf(
	"""
	Fields "name" conflict because "nickname" and "name" are different fields. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:43
	1 | fragment conflictingBecauseAlias on Dog { name: nickname name }
	  |                                           ^

	<document>:1:58
	1 | fragment conflictingBecauseAlias on Dog { name: nickname name }
	  |                                                          ^
""",
)

private val conflictingArgsOnValuesErrors = listOf(
	"""
	$DIFFERING_ARGUMENTS_REASON

	<document>:1:21
	1 | fragment f on Dog { doesKnowCommand(dogCommand: SIT) doesKnowCommand(dogCommand: HEEL) }
	  |                     ^

	<document>:1:54
	1 | fragment f on Dog { doesKnowCommand(dogCommand: SIT) doesKnowCommand(dogCommand: HEEL) }
	  |                                                      ^
""",
)

private val conflictingArgsValueAndVarErrors = listOf(
	"""
	$DIFFERING_ARGUMENTS_REASON

	<document>:1:21
	1 | fragment f on Dog { doesKnowCommand(dogCommand: SIT) doesKnowCommand(dogCommand: ${'$'}dogCommand) }
	  |                     ^

	<document>:1:54
	1 | fragment f on Dog { doesKnowCommand(dogCommand: SIT) doesKnowCommand(dogCommand: ${'$'}dogCommand) }
	  |                                                      ^
""",
)

private val conflictingArgsWithVarsErrors = listOf(
	"""
	$DIFFERING_ARGUMENTS_REASON

	<document>:1:21
	1 | fragment f on Dog { doesKnowCommand(dogCommand: ${'$'}varOne) doesKnowCommand(dogCommand: ${'$'}varTwo) }
	  |                     ^

	<document>:1:58
	1 | fragment f on Dog { doesKnowCommand(dogCommand: ${'$'}varOne) doesKnowCommand(dogCommand: ${'$'}varTwo) }
	  |                                                          ^
""",
)

private val differingArgsErrors = listOf(
	"""
	$DIFFERING_ARGUMENTS_REASON

	<document>:1:21
	1 | fragment f on Dog { doesKnowCommand(dogCommand: SIT) doesKnowCommand }
	  |                     ^

	<document>:1:54
	1 | fragment f on Dog { doesKnowCommand(dogCommand: SIT) doesKnowCommand }
	  |                                                      ^
""",
)

private val conflictingDifferingResponsesErrors = listOf(
	"""
	Fields "someValue" conflict because they return conflicting types "String" and "Int". Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:34
	1 | fragment f on Pet { ... on Dog { someValue: nickname } ... on Cat { someValue: meowVolume } }
	  |                                  ^

	<document>:1:69
	1 | fragment f on Pet { ... on Dog { someValue: nickname } ... on Cat { someValue: meowVolume } }
	  |                                                                     ^
""",
)
