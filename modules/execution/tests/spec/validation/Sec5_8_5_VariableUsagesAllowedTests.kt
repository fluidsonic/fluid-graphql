package testing

import io.fluidsonic.graphql.VariablesInAllowedPositionRule
import kotlin.test.Test

// GraphQL Spec — All Variable Usages Are Allowed
// https://spec.graphql.org/draft/#sec-All-Variable-Usages-Are-Allowed
// https://spec.graphql.org/draft/#sec-All-Variable-Usages-Are-Allowed.Formal-Specification
// https://spec.graphql.org/draft/#sec-All-Variable-Usages-Are-Allowed.Explanatory-Text
// https://spec.graphql.org/draft/#sec-All-Variable-Usages-Are-Allowed.Allowing-Optional-Variables-When-Default-Values-Exist
// https://spec.graphql.org/draft/#IsVariableUsageAllowed()
// https://spec.graphql.org/draft/#IsNonNullPosition()
// https://spec.graphql.org/draft/#AreTypesCompatible()
class Sec5_8_5_VariableUsagesAllowedTests {

	@Test
	fun testAcceptsVariableWithCompatibleType() {
		assertValidationRule(
			rule = ::VariablesInAllowedPositionRule,
			errors = emptyList(),
			document = """
				|query Q(${'$'}x: Int) { field(arg: ${'$'}x) }
			""",
			schema = """
				|type Query { field(arg: Int): String }
			""",
		)
	}

	@Test
	fun testRejectsVariableWithIncompatibleType() {
		assertValidationRule(
			rule = ::VariablesInAllowedPositionRule,
			errors = listOf(
				"""
				Variable '${'$'}x' of type 'String' cannot be used as an argument of type 'Int'.

				<document>:1:9
				1 | query Q(${'$'}x: String) { field(arg: ${'$'}x) }
				  |         ^

				<document>:1:34
				1 | query Q(${'$'}x: String) { field(arg: ${'$'}x) }
				  |                                  ^
			""",
			),
			document = """
				|query Q(${'$'}x: String) { field(arg: ${'$'}x) }
			""",
			schema = """
				|type Query { field(arg: Int): String }
			""",
		)
	}

	@Test
	fun testAcceptsNullableVariableForNullableArg() {
		assertValidationRule(
			rule = ::VariablesInAllowedPositionRule,
			errors = emptyList(),
			document = """
				|query Q(${'$'}x: String) { field(arg: ${'$'}x) }
			""",
			schema = """
				|type Query { field(arg: String): String }
			""",
		)
	}

	@Test
	fun testRejectsNullableVariableForNonNullArg() {
		assertValidationRule(
			rule = ::VariablesInAllowedPositionRule,
			errors = listOf(
				"""
				Variable '${'$'}x' of type 'String' cannot be used as an argument of type 'String!'.

				<document>:1:9
				1 | query Q(${'$'}x: String) { field(arg: ${'$'}x) }
				  |         ^

				<document>:1:34
				1 | query Q(${'$'}x: String) { field(arg: ${'$'}x) }
				  |                                  ^
			""",
			),
			document = """
				|query Q(${'$'}x: String) { field(arg: ${'$'}x) }
			""",
			schema = """
				|type Query { field(arg: String!): String }
			""",
		)
	}

	// §5.8.5's `AreTypesCompatible()`, clause by clause. Counter Example № 191 — an unrelated named type.
	@Test
	fun testRejectsIntVariableForBooleanArgument() = assertUsage(
		document = """
			|query intCannotGoIntoBoolean(${D}intArg: Int) {
			|   arguments { booleanArgField(booleanArg: ${D}intArg) }
			|}
		""",
		errors = listOf(
			"""
				Variable '${'$'}intArg' of type 'Int' cannot be used as an argument of type 'Boolean'.

				<document>:1:30
				1 | query intCannotGoIntoBoolean(${'$'}intArg: Int) {
				  |                              ^
				2 |    arguments { booleanArgField(booleanArg: ${'$'}intArg) }

				<document>:2:44
				1 | query intCannotGoIntoBoolean(${'$'}intArg: Int) {
				2 |    arguments { booleanArgField(booleanArg: ${'$'}intArg) }
				  |                                            ^
				3 | }
			""",
		),
	)

	// Counter Example № 192 — "variableType is a list, locationType is not".
	@Test
	fun testRejectsListVariableForSingularArgument() = assertUsage(
		document = """
			|query booleanListCannotGoIntoBoolean(${D}booleanListArg: [Boolean]) {
			|   arguments { booleanArgField(booleanArg: ${D}booleanListArg) }
			|}
		""",
		errors = listOf(
			"""
				Variable '${'$'}booleanListArg' of type '[Boolean]' cannot be used as an argument of type 'Boolean'.

				<document>:1:38
				1 | query booleanListCannotGoIntoBoolean(${'$'}booleanListArg: [Boolean]) {
				  |                                      ^
				2 |    arguments { booleanArgField(booleanArg: ${'$'}booleanListArg) }

				<document>:2:44
				1 | query booleanListCannotGoIntoBoolean(${'$'}booleanListArg: [Boolean]) {
				2 |    arguments { booleanArgField(booleanArg: ${'$'}booleanListArg) }
				  |                                            ^
				3 | }
			""",
		),
	)

	// Example № 194 — the variableType-non-null-unwrap clause.
	@Test
	fun testAcceptsNonNullListVariableForNullableListArgument() = assertUsage(
		document = """
			|query nonNullListToList(${D}nonNullBooleanList: [Boolean]!) {
			|   arguments { booleanListArgField(booleanListArg: ${D}nonNullBooleanList) }
			|}
		""",
	)

	// Counter Example № 195, first sentence.
	@Test
	fun testRejectsNullableListVariableForNonNullListArgument() = assertUsage(
		document = """
			|query listToNonNullList(${D}booleanList: [Boolean]) {
			|   arguments { nonNullBooleanListField(nonNullBooleanListArg: ${D}booleanList) }
			|}
		""",
		errors = listOf(
			"""
				Variable '${'$'}booleanList' of type '[Boolean]' cannot be used as an argument of type '[Boolean]!'.

				<document>:1:25
				1 | query listToNonNullList(${'$'}booleanList: [Boolean]) {
				  |                         ^
				2 |    arguments { nonNullBooleanListField(nonNullBooleanListArg: ${'$'}booleanList) }

				<document>:2:63
				1 | query listToNonNullList(${'$'}booleanList: [Boolean]) {
				2 |    arguments { nonNullBooleanListField(nonNullBooleanListArg: ${'$'}booleanList) }
				  |                                                               ^
				3 | }
			""",
		),
	)

	// Counter Example № 195, second sentence — the both-lists recursion on item types.
	@Test
	fun testRejectsNullableItemListVariableForNonNullItemListArgument() = assertUsage(
		document = """
			|query q(${D}booleanList: [Boolean]) {
			|   arguments { nonNullItemListField(arg: ${D}booleanList) }
			|}
		""",
		errors = listOf(
			"""
				Variable '${'$'}booleanList' of type '[Boolean]' cannot be used as an argument of type '[Boolean!]'.

				<document>:1:9
				1 | query q(${'$'}booleanList: [Boolean]) {
				  |         ^
				2 |    arguments { nonNullItemListField(arg: ${'$'}booleanList) }

				<document>:2:42
				1 | query q(${'$'}booleanList: [Boolean]) {
				2 |    arguments { nonNullItemListField(arg: ${'$'}booleanList) }
				  |                                          ^
				3 | }
			""",
		),
	)

	@Test
	fun testAcceptsNonNullItemListVariableForNullableItemListArgument() = assertUsage(
		document = """
			|query q(${D}x: [Boolean!]) {
			|   arguments { booleanListArgField(booleanListArg: ${D}x) }
			|}
		""",
	)

	// The both-non-null recursion.
	@Test
	fun testAcceptsNonNullListOfNonNullVariableForNonNullListArgument() = assertUsage(
		document = """
			|query q(${D}x: [Boolean!]!) {
			|   arguments { nonNullBooleanListField(nonNullBooleanListArg: ${D}x) }
			|}
		""",
	)

	// Example № 198 — the *location's* default relaxes a non-null position.
	@Test
	fun testAcceptsNullableVariableForNonNullArgumentWithSchemaDefault() = assertUsage(
		document = """
			|query booleanArgQueryWithDefault(${D}booleanArg: Boolean) {
			|   arguments { optionalNonNullBooleanArgField(optionalBooleanArg: ${D}booleanArg) }
			|}
		""",
	)

	// Example № 199 — the *variable's* non-null default relaxes a non-null position.
	@Test
	fun testAcceptsNullableVariableWithNonNullDefaultForNonNullArgument() = assertUsage(
		document = """
			|query booleanArgQueryWithDefault(${D}booleanArg: Boolean = true) {
			|   arguments { nonNullBooleanArgField(nonNullBooleanArg: ${D}booleanArg) }
			|}
		""",
	)

	// `hasNonNullVariableDefaultValue`'s "and is not the value null" clause — the only test that pins it.
	@Test
	fun testRejectsNullableVariableWhoseDefaultIsNullForNonNullArgument() = assertUsage(
		document = """
			|query q(${D}x: Boolean = null) {
			|   arguments { nonNullBooleanArgField(nonNullBooleanArg: ${D}x) }
			|}
		""",
		errors = listOf(
			"""
				Variable '${'$'}x' of type 'Boolean' cannot be used as an argument of type 'Boolean!'.

				<document>:1:9
				1 | query q(${'$'}x: Boolean = null) {
				  |         ^
				2 |    arguments { nonNullBooleanArgField(nonNullBooleanArg: ${'$'}x) }

				<document>:2:58
				1 | query q(${'$'}x: Boolean = null) {
				2 |    arguments { nonNullBooleanArgField(nonNullBooleanArg: ${'$'}x) }
				  |                                                          ^
				3 | }
			""",
		),
	)

	// A ListValue entry's location type is the list's ITEM type, which `VisitorContext.applyTypeState` used not to
	// unwrap: every case below was checked against the list type instead. graphql@17.0.2 agrees with each verdict.
	@Test
	fun testAcceptsNullableVariableInNullableListEntry() = assertUsage(
		document = """
			|query q(${D}b: Boolean) {
			|   arguments { booleanListArgField(booleanListArg: [${D}b]) }
			|}
		""",
	)

	@Test
	fun testAcceptsNonNullVariableInNonNullListEntry() = assertUsage(
		document = """
			|query q(${D}b: Boolean!) {
			|   arguments { nonNullItemListField(arg: [${D}b]) }
			|}
		""",
	)

	@Test
	fun testRejectsNullableVariableInNonNullListEntry() = assertUsage(
		document = """
			|query q(${D}b: Boolean) {
			|   arguments { nonNullItemListField(arg: [${D}b]) }
			|}
		""",
		errors = listOf(
			"""
				Variable '${'$'}b' of type 'Boolean' cannot be used as an argument of type 'Boolean!'.

				<document>:1:9
				1 | query q(${'$'}b: Boolean) {
				  |         ^
				2 |    arguments { nonNullItemListField(arg: [${'$'}b]) }

				<document>:2:43
				1 | query q(${'$'}b: Boolean) {
				2 |    arguments { nonNullItemListField(arg: [${'$'}b]) }
				  |                                           ^
				3 | }
			""",
		),
	)

	@Test
	fun testAcceptsNullableVariableWithDefaultInNonNullListEntry() = assertUsage(
		document = """
			|query q(${D}b: Boolean = true) {
			|   arguments { nonNullItemListField(arg: [${D}b]) }
			|}
		""",
	)

	// The *argument's* default must not relax a list-entry position: `hasLocationDefaultValue` is defined for an
	// Argument or an ObjectField location, never for a ListValue entry.
	@Test
	fun testRejectsNullableVariableInNonNullListEntryDespiteArgumentDefault() = assertUsage(
		document = """
			|query q(${D}b: Boolean) {
			|   arguments { nonNullItemListWithDefaultField(arg: [${D}b]) }
			|}
		""",
		errors = listOf(
			"""
				Variable '${'$'}b' of type 'Boolean' cannot be used as an argument of type 'Boolean!'.

				<document>:1:9
				1 | query q(${'$'}b: Boolean) {
				  |         ^
				2 |    arguments { nonNullItemListWithDefaultField(arg: [${'$'}b]) }

				<document>:2:54
				1 | query q(${'$'}b: Boolean) {
				2 |    arguments { nonNullItemListWithDefaultField(arg: [${'$'}b]) }
				  |                                                      ^
				3 | }
			""",
		),
	)

	@Test
	fun testRejectsListVariableInListEntryPosition() = assertUsage(
		document = """
			|query q(${D}b: [Boolean!]) {
			|   arguments { nonNullItemListField(arg: [${D}b]) }
			|}
		""",
		errors = listOf(
			"""
				Variable '${'$'}b' of type '[Boolean!]' cannot be used as an argument of type 'Boolean!'.

				<document>:1:9
				1 | query q(${'$'}b: [Boolean!]) {
				  |         ^
				2 |    arguments { nonNullItemListField(arg: [${'$'}b]) }

				<document>:2:43
				1 | query q(${'$'}b: [Boolean!]) {
				2 |    arguments { nonNullItemListField(arg: [${'$'}b]) }
				  |                                           ^
				3 | }
			""",
		),
	)

	@Test
	fun testAcceptsNullableVariableInNestedListEntry() = assertUsage(
		document = """
			|query q(${D}b: Boolean) {
			|   arguments { nestedListField(nestedList: [[${D}b]]) }
			|}
		""",
	)

	@Test
	fun testAcceptsListVariableInOuterNestedListEntry() = assertUsage(
		document = """
			|query q(${D}b: [Boolean]) {
			|   arguments { nestedListField(nestedList: [${D}b]) }
			|}
		""",
	)

	// `AreTypesCompatible()`: "if locationType is a list type and variableType is not, return false". A bare value is
	// coerced into a one-element list at *execution* time, but a variable's declared type still has to be a list.
	@Test
	fun testRejectsSingularVariableForListArgument() = assertUsage(
		document = """
			|query q(${D}b: Boolean) {
			|   arguments { booleanListArgField(booleanListArg: ${D}b) }
			|}
		""",
		errors = listOf(
			"""
				Variable '${'$'}b' of type 'Boolean' cannot be used as an argument of type '[Boolean]'.

				<document>:1:9
				1 | query q(${'$'}b: Boolean) {
				  |         ^
				2 |    arguments { booleanListArgField(booleanListArg: ${'$'}b) }

				<document>:2:52
				1 | query q(${'$'}b: Boolean) {
				2 |    arguments { booleanListArgField(booleanListArg: ${'$'}b) }
				  |                                                    ^
				3 | }
			""",
		),
	)

	// The other direction is upstream's `TypeInfo.enterList` fallback: a list literal at a *non-list* position keeps
	// the position's own type rather than unwrapping something that is not a list. Verified against graphql@17.0.2.
	@Test
	fun testAcceptsNullableVariableInListLiteralAtSingularArgument() = assertUsage(
		document = """
			|query q(${D}b: Boolean) {
			|   arguments { booleanArgField(booleanArg: [${D}b]) }
			|}
		""",
	)

	// `hasLocationDefaultValue` for an ObjectField location.
	@Test
	fun testRejectsNullableVariableForNonNullInputObjectFieldWithoutDefault() = assertUsage(
		document = """
			|query q(${D}b: Boolean) {
			|   arguments { complexField(complex: { requiredField: ${D}b }) }
			|}
		""",
		errors = listOf(
			"""
				Variable '${'$'}b' of type 'Boolean' cannot be used as an argument of type 'Boolean!'.

				<document>:1:9
				1 | query q(${'$'}b: Boolean) {
				  |         ^
				2 |    arguments { complexField(complex: { requiredField: ${'$'}b }) }

				<document>:2:55
				1 | query q(${'$'}b: Boolean) {
				2 |    arguments { complexField(complex: { requiredField: ${'$'}b }) }
				  |                                                       ^
				3 | }
			""",
		),
	)

	@Test
	fun testAcceptsNullableVariableForInputObjectFieldWithDefault() = assertUsage(
		document = """
			|query q(${D}b: Boolean) {
			|   arguments { complexField(complex: { requiredField: true, defaultedField: ${D}b }) }
			|}
		""",
	)

	// An input object field's list-entry position: the ObjectField's default cannot reach into it either.
	@Test
	fun testRejectsNullableVariableForNonNullListItemPositionOfInputObjectField() = assertUsage(
		document = """
			|query q(${D}b: Boolean) {
			|   arguments { complexField(complex: { requiredField: true, nested: [${D}b] }) }
			|}
		""",
		errors = listOf(
			"""
				Variable '${'$'}b' of type 'Boolean' cannot be used as an argument of type 'Boolean!'.

				<document>:1:9
				1 | query q(${'$'}b: Boolean) {
				  |         ^
				2 |    arguments { complexField(complex: { requiredField: true, nested: [${'$'}b] }) }

				<document>:2:70
				1 | query q(${'$'}b: Boolean) {
				2 |    arguments { complexField(complex: { requiredField: true, nested: [${'$'}b] }) }
				  |                                                                      ^
				3 | }
			""",
		),
	)

	// The Formal Specification enumerates "every variableUsage in operation" *including* the usages of every
	// transitively referenced fragment, so the check belongs to the operation rather than to the traversal position.
	@Test
	fun testChecksVariableUsageInsideFragment() = assertUsage(
		document = """
			|query q(${D}b: Boolean) { arguments { ...F } }
			|fragment F on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${D}b) }
		""",
		errors = listOf(
			"""
				Variable '${'$'}b' of type 'Boolean' cannot be used as an argument of type 'Boolean!'.

				<document>:1:9
				1 | query q(${'$'}b: Boolean) { arguments { ...F } }
				  |         ^
				2 | fragment F on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${'$'}b) }

				<document>:2:69
				1 | query q(${'$'}b: Boolean) { arguments { ...F } }
				2 | fragment F on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${'$'}b) }
				  |                                                                     ^
			""",
		),
	)

	@Test
	fun testChecksVariableUsageInsideTwoHopFragment() = assertUsage(
		document = """
			|query q(${D}b: Boolean) { arguments { ...F } }
			|fragment F on Arguments { ...G }
			|fragment G on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${D}b) }
		""",
		errors = listOf(
			"""
				Variable '${'$'}b' of type 'Boolean' cannot be used as an argument of type 'Boolean!'.

				<document>:1:9
				1 | query q(${'$'}b: Boolean) { arguments { ...F } }
				  |         ^
				2 | fragment F on Arguments { ...G }

				<document>:3:69
				2 | fragment F on Arguments { ...G }
				3 | fragment G on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${'$'}b) }
				  |                                                                     ^
			""",
		),
	)

	// A fragment written *before* the operation that spreads it. Reacting to the traversal position alone missed this
	// entirely, because the fragment's usages were met before any variable definition had been seen.
	@Test
	fun testRejectsTransitiveUsageWhenFragmentIsDefinedBeforeTheOperation() = assertUsage(
		document = """
			|fragment F on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${D}b) }
			|query q(${D}b: Boolean) { arguments { ...F } }
		""",
		errors = listOf(
			"""
				Variable '${'$'}b' of type 'Boolean' cannot be used as an argument of type 'Boolean!'.

				<document>:2:9
				1 | fragment F on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${'$'}b) }
				2 | query q(${'$'}b: Boolean) { arguments { ...F } }
				  |         ^

				<document>:1:69
				1 | fragment F on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${'$'}b) }
				  |                                                                     ^
				2 | query q(${'$'}b: Boolean) { arguments { ...F } }
			""",
		),
	)

	// Two operations spreading one fragment: the usage is checked against each operation's own definitions, so only
	// the one whose variable is incompatible is reported.
	@Test
	fun testRejectsTransitiveUsageForTheOperationThatDefinesTheIncompatibleVariable() = assertUsage(
		document = """
			|query a(${D}x: Int) { arguments { ...F } }
			|query b(${D}x: Boolean!) { arguments { ...F } }
			|fragment F on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${D}x) }
		""",
		errors = listOf(
			"""
				Variable '${'$'}x' of type 'Int' cannot be used as an argument of type 'Boolean!'.

				<document>:1:9
				1 | query a(${'$'}x: Int) { arguments { ...F } }
				  |         ^
				2 | query b(${'$'}x: Boolean!) { arguments { ...F } }

				<document>:3:69
				2 | query b(${'$'}x: Boolean!) { arguments { ...F } }
				3 | fragment F on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${'$'}x) }
				  |                                                                     ^
			""",
		),
	)

	// One usage, two including operations, two errors — one per (operation, usage) pair.
	@Test
	fun testChecksFragmentUsagesAgainstEveryIncludingOperation() = assertUsage(
		document = """
			|query a(${D}v: String) { arguments { ...F } }
			|query b(${D}v: Boolean) { arguments { ...F } }
			|fragment F on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${D}v) }
		""",
		errors = listOf(
			"""
				Variable '${'$'}v' of type 'String' cannot be used as an argument of type 'Boolean!'.

				<document>:1:9
				1 | query a(${'$'}v: String) { arguments { ...F } }
				  |         ^
				2 | query b(${'$'}v: Boolean) { arguments { ...F } }

				<document>:3:69
				2 | query b(${'$'}v: Boolean) { arguments { ...F } }
				3 | fragment F on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${'$'}v) }
				  |                                                                     ^
			""",
			"""
				Variable '${'$'}v' of type 'Boolean' cannot be used as an argument of type 'Boolean!'.

				<document>:2:9
				1 | query a(${'$'}v: String) { arguments { ...F } }
				2 | query b(${'$'}v: Boolean) { arguments { ...F } }
				  |         ^
				3 | fragment F on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${'$'}v) }

				<document>:3:69
				2 | query b(${'$'}v: Boolean) { arguments { ...F } }
				3 | fragment F on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${'$'}v) }
				  |                                                                     ^
			""",
		),
	)

	// A fragment no operation reaches has no operation scope to be checked against.
	@Test
	fun testIgnoresUsagesInFragmentsNoOperationReaches() = assertUsage(
		document = """
			|query q(${D}b: Boolean) { arguments { booleanArgField(booleanArg: ${D}b) } }
			|fragment unreached on Arguments { nonNullBooleanArgField(nonNullBooleanArg: ${D}b) }
		""",
	)

	private fun assertUsage(document: String, errors: List<String> = emptyList()) =
		assertValidationRule(rule = ::VariablesInAllowedPositionRule, errors = errors, document = document, schema = schema)
}

private const val D = "$"

private const val schema = """
	|type Arguments {
	|   booleanArgField(booleanArg: Boolean): Boolean
	|   intArgField(intArg: Int): Int
	|   optionalNonNullBooleanArgField(optionalBooleanArg: Boolean! = false): Boolean
	|   nonNullBooleanArgField(nonNullBooleanArg: Boolean!): Boolean
	|   booleanListArgField(booleanListArg: [Boolean]): [Boolean]
	|   nonNullBooleanListField(nonNullBooleanListArg: [Boolean]!): [Boolean]
	|   nonNullItemListField(arg: [Boolean!]): [Boolean]
	|   nonNullItemListWithDefaultField(arg: [Boolean!] = [true]): Boolean
	|   nestedListField(nestedList: [[Boolean]]): Boolean
	|   complexField(complex: ComplexInput): String
	|}
	|
	|input ComplexInput {
	|   requiredField: Boolean!
	|   defaultedField: Boolean! = true
	|   nested: [Boolean!]
	|}
	|
	|type Query { arguments: Arguments }
"""
