package testing

import io.fluidsonic.graphql.VariablesInAllowedPositionRule
import kotlin.test.Test

// https://spec.graphql.org/draft/#sec-All-Variable-Usages-Are-Allowed
class VariablesInAllowedPositionRuleTest {

	private val oneOfSchema = """
		|input Input @oneOf { a: Int b: Int }
		|type Query { field(input: Input): String }
	"""

	// The two nullability rules for OneOf input objects point in opposite directions, which is easy to get
	// backwards: the *fields* must be nullable — upstream rejects `a: Int!` with "OneOf input field In.a
	// must be nullable." — because all but one are absent on any given request. A *variable* supplying such
	// a field must nevertheless be non-nullable, since a nullable one could carry `null` at runtime and
	// break the "exactly one field, non-null" invariant that validation cannot otherwise see.
	//
	// So validation rejects the variable's nullability independently of whether a value is supplied.
	//
	// Verified against graphql@17.0.2, which reports this from its own
	// `VariablesInAllowedPositionRule` and reports it for a value, for an explicit null, and for an
	// omitted variable alike:
	//   query ($v: Int)  { f(in: { a: $v }) }  -> Variable "$v" is of type "Int" but must be
	//                                             non-nullable to be used for OneOf Input Object "In".
	//   query ($v: Int!) { f(in: { a: $v }) }  -> no errors
	@Test
	fun testRejectsNullableVariableForOneOfInputObjectField() {
		assertValidationRule(
			rule = ::VariablesInAllowedPositionRule,
			errors = listOf(
				"""
					Variable "${'$'}a" is of type "Int" but must be non-nullable to be used for OneOf Input Object "Input".

					<document>:1:17
					1 | query someQuery(${'$'}a: Int) { field(input: { a: ${'$'}a }) }
					  |                 ^

					<document>:1:46
					1 | query someQuery(${'$'}a: Int) { field(input: { a: ${'$'}a }) }
					  |                                              ^
				""",
			),
			document = "query someQuery(${'$'}a: Int) { field(input: { a: ${'$'}a }) }",
			schema = oneOfSchema,
		)
	}

	@Test
	fun testAcceptsNonNullVariableForOneOfInputObjectField() {
		assertValidationRule(
			rule = ::VariablesInAllowedPositionRule,
			errors = emptyList(),
			document = "query someQuery(${'$'}a: Int!) { field(input: { a: ${'$'}a }) }",
			schema = oneOfSchema,
		)
	}

	// A nullable variable in an ordinary nullable position stays legal — the rule above must not
	// generalise to every input object.
	@Test
	fun testAcceptsNullableVariableForOrdinaryInputObjectField() {
		assertValidationRule(
			rule = ::VariablesInAllowedPositionRule,
			errors = emptyList(),
			document = "query someQuery(${'$'}a: Int) { field(input: { a: ${'$'}a }) }",
			schema = """
				|input Input { a: Int b: Int }
				|type Query { field(input: Input): String }
			""",
		)
	}

	private val oneOfListSchema = """
		|input OneOfL @oneOf { xs: [Int] y: Int }
		|input OneOf @oneOf { a: Int }
		|type Query { field(inp: OneOfL): String  other(inp: OneOf): String }
	"""

	private val oneOfObjectSchema = """
		|input CatInput { name: String }
		|input PetInput @oneOf { cat: CatInput dog: CatInput }
		|type Query { addPet(pet: PetInput): String }
	"""

	// `IsNonNullPosition()`'s second clause requires the location to be an ObjectField. A ListValue entry is not one,
	// so the OneOf ban does not reach into it. Verified against graphql@17.0.2, which reports nothing here either.
	@Test
	fun testAcceptsNullableVariableInListEntryOfOneOfInputObjectField() {
		assertValidationRule(
			rule = ::VariablesInAllowedPositionRule,
			errors = emptyList(),
			document = "query q(${'$'}v: Int) { field(inp: { xs: [${'$'}v] }) }",
			schema = oneOfListSchema,
		)
	}

	@Test
	fun testAcceptsNonNullVariableInListEntryOfOneOfInputObjectField() {
		assertValidationRule(
			rule = ::VariablesInAllowedPositionRule,
			errors = emptyList(),
			document = "query q(${'$'}v: Int!) { field(inp: { xs: [${'$'}v] }) }",
			schema = oneOfListSchema,
		)
	}

	// The ObjectField itself IS a non-null position even when its own type is a list.
	@Test
	fun testRejectsNullableListVariableForOneOfInputObjectField() {
		assertValidationRule(
			rule = ::VariablesInAllowedPositionRule,
			errors = listOf(
				"""
					Variable "${'$'}v" is of type "[Int]" but must be non-nullable to be used for OneOf Input Object "OneOfL".

					<document>:1:9
					1 | query q(${'$'}v: [Int]) { field(inp: { xs: ${'$'}v }) }
					  |         ^

					<document>:1:39
					1 | query q(${'$'}v: [Int]) { field(inp: { xs: ${'$'}v }) }
					  |                                       ^
				""",
			),
			document = "query q(${'$'}v: [Int]) { field(inp: { xs: ${'$'}v }) }",
			schema = oneOfListSchema,
		)
	}

	// Pins that clause 2 requires an ObjectField location, not merely a OneOf-typed position: a whole OneOf input
	// object may arrive in a nullable variable.
	@Test
	fun testAcceptsNullableVariableAsArgumentOfOneOfInputObjectType() {
		assertValidationRule(
			rule = ::VariablesInAllowedPositionRule,
			errors = emptyList(),
			document = "query q(${'$'}v: OneOf) { other(inp: ${'$'}v) }",
			schema = oneOfListSchema,
		)
	}

	// Where fluid follows graphql@17.0.2 rather than the literal `IsVariableUsageAllowed()`: the algorithm's
	// default-value relaxation would admit this, and upstream rejects it. A default does not relax the OneOf ban.
	@Test
	fun testRejectsNullableVariableWithNonNullDefaultForOneOfInputObjectField() {
		assertValidationRule(
			rule = ::VariablesInAllowedPositionRule,
			errors = listOf(
				"""
					Variable "${'$'}v" is of type "Int" but must be non-nullable to be used for OneOf Input Object "OneOf".

					<document>:1:9
					1 | query q(${'$'}v: Int = 1) { other(inp: { a: ${'$'}v }) }
					  |         ^

					<document>:1:40
					1 | query q(${'$'}v: Int = 1) { other(inp: { a: ${'$'}v }) }
					  |                                        ^
				""",
			),
			document = "query q(${'$'}v: Int = 1) { other(inp: { a: ${'$'}v }) }",
			schema = oneOfListSchema,
		)
	}

	// Example № 196, second half.
	@Test
	fun testAcceptsNonNullVariableWithDefaultForOneOfInputObjectField() {
		assertValidationRule(
			rule = ::VariablesInAllowedPositionRule,
			errors = emptyList(),
			document = """query q(${'$'}cat: CatInput! = { name: "Brontie" }) { addPet(pet: { cat: ${'$'}cat }) }""",
			schema = oneOfObjectSchema,
		)
	}

	// Same shape with a nullable variable — again a default does not relax the ban.
	@Test
	fun testRejectsNullableVariableWithDefaultForOneOfInputObjectFieldOfObjectType() {
		assertValidationRule(
			rule = ::VariablesInAllowedPositionRule,
			errors = listOf(
				"""
					Variable "${'$'}cat" is of type "CatInput" but must be non-nullable to be used for OneOf Input Object "PetInput".

					<document>:1:9
					1 | query q(${'$'}cat: CatInput = { name: "x" }) { addPet(pet: { cat: ${'$'}cat }) }
					  |         ^

					<document>:1:62
					1 | query q(${'$'}cat: CatInput = { name: "x" }) { addPet(pet: { cat: ${'$'}cat }) }
					  |                                                              ^
				""",
			),
			document = """query q(${'$'}cat: CatInput = { name: "x" }) { addPet(pet: { cat: ${'$'}cat }) }""",
			schema = oneOfObjectSchema,
		)
	}
}
