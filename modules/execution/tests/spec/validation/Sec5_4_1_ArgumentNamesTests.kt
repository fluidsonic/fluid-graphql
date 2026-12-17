package testing

import io.fluidsonic.graphql.ArgumentExistenceRule
import io.fluidsonic.graphql.document
import io.fluidsonic.graphql.schema
import kotlin.test.Test

// GraphQL Spec — Argument Names
// https://spec.graphql.org/draft/#sec-Argument-Names
// https://spec.graphql.org/draft/#sec-Argument-Names.Explanatory-Text
class Sec5_4_1_ArgumentNamesTests {

	@Test
	fun testAcceptsKnownArgOnField() {
		assertValidationRule(
			rule = ::ArgumentExistenceRule,
			errors = emptyList(),
			document = """
				|{ field(arg: "value") }
			""",
			schema = """
				|type Query { field(arg: String): String }
			""",
		)
	}

	@Test
	fun testAcceptsKnownArgOnDirective() {
		assertValidationRule(
			rule = ::ArgumentExistenceRule,
			errors = emptyList(),
			document = """
				|{ field @skip(if: false) }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	@Test
	fun testRejectsUnknownArgOnField() {
		assertValidationRule(
			rule = ::ArgumentExistenceRule,
			errors = listOf(
				"""
				Unknown argument 'unknown' for field 'Query.field'.

				<document>:1:9
				1 | { field(unknown: "value") }
				  |         ^
			""",
			),
			document = """
				|{ field(unknown: "value") }
			""",
			schema = """
				|type Query { field(arg: String): String }
			""",
		)
	}

	@Test
	fun testRejectsUnknownArgOnDirective() {
		assertValidationRule(
			rule = ::ArgumentExistenceRule,
			errors = listOf(
				"""
				Unknown argument 'unknown' for directive 'skip'.

				<document>:1:15
				1 | { field @skip(unknown: false) }
				  |               ^
			""",
			),
			document = """
				|{ field @skip(unknown: false) }
			""",
			schema = """
				|type Query { field: String }
			""",
		)
	}

	// §5.4.1 is about arguments of fields and directives. An input object's fields are an Argument-Set lookalike in the
	// AST but a different requirement — §5.6.2 Input Object Field Names, which `ObjectFieldExistenceRule` owns — so
	// this rule must report nothing for one. graphql@17.0.2's `KnownArgumentNamesRule` likewise reports 0.
	@Test
	fun testIgnoresInputObjectFields() {
		assertValidationRule(
			rule = ::ArgumentExistenceRule,
			errors = emptyList(),
			document = """
				|{ obj(i: { zz: 1 }) }
			""",
			schema = """
				|type Query { obj(i: Inp): String }
				|input Inp { a: Int }
			""",
		)
	}

	@Test
	fun testAcceptsMultipleValidArgs() {
		assertValidationRule(
			rule = ::ArgumentExistenceRule,
			errors = emptyList(),
			document = """
				|{ field(arg1: "a", arg2: 1) }
			""",
			schema = """
				|type Query { field(arg1: String, arg2: Int): String }
			""",
		)
	}

	// Example № 138, verbatim.
	@Test
	fun testAcceptsKnownArgumentsVerbatim() {
		assertValidationRule(
			rule = ::ArgumentExistenceRule,
			errors = emptyList(),
			document = """
				|fragment argOnRequiredArg on Dog { doesKnowCommand(dogCommand: SIT) }
				|fragment argOnOptional on Dog { isHouseTrained(atOtherHomes: true) @include(if: true) }
			""",
			schema = DOG_SCHEMA,
		)
	}

	// Counter Example № 139, verbatim. graphql@17.0.2:
	// `Unknown argument "command" on field "Dog.doesKnowCommand". Did you mean "dogCommand"?`
	@Test
	fun testRejectsUndefinedArgumentOnField() {
		assertValidationRule(
			rule = ::ArgumentExistenceRule,
			errors = undefinedArgumentOnFieldErrors,
			document = """
				|fragment invalidArgName on Dog { doesKnowCommand(command: CLEAN_UP_HOUSE) }
			""",
			schema = DOG_SCHEMA,
		)
	}

	// Counter Example № 140, verbatim. graphql@17.0.2: `Unknown argument "unless" on directive "@include".`
	@Test
	fun testRejectsUndefinedArgumentOnDirective() {
		assertValidationRule(
			rule = ::ArgumentExistenceRule,
			errors = undefinedArgumentOnDirectiveErrors,
			document = """
				|fragment invalidArgName on Dog { isHouseTrained(atOtherHomes: true) @include(unless: false) }
			""",
			schema = DOG_SCHEMA,
		)
	}

	// Example № 142, verbatim — "Order does not matter in arguments", against the Example № 141 type system.
	@Test
	fun testAcceptsArgumentsInEitherOrder() {
		assertValidationRule(
			rule = ::ArgumentExistenceRule,
			errors = emptyList(),
			document = """
				|fragment multipleArgs on Arguments { multipleRequirements(x: 1, y: 2) }
				|fragment multipleArgsReverseOrder on Arguments { multipleRequirements(y: 2, x: 1) }
			""",
			schema = DOG_SCHEMA,
		)
	}

	// With no field or directive definition to compare against there is no set of possible arguments, so the rule
	// reports nothing and the rules that own the unknown field and the unknown directive report instead.
	// graphql@17.0.2 also reports 0 for both documents.
	@Test
	fun testIgnoresArgumentOnUnknownFieldOrDirective() {
		assertValidationRule(
			rule = ::ArgumentExistenceRule,
			errors = emptyList(),
			document = """
				|{ nope(unknown: 1) }
			""",
			schema = """
				|type Query { plain: String }
			""",
		)

		assertValidationRule(
			rule = ::ArgumentExistenceRule,
			errors = emptyList(),
			document = """
				|{ plain @nope(unknown: 1) }
			""",
			schema = """
				|type Query { plain: String }
			""",
		)
	}
}

private val undefinedArgumentOnFieldErrors = listOf(
	"""
	Unknown argument 'command' for field 'Dog.doesKnowCommand'.

	<document>:1:50
	1 | fragment invalidArgName on Dog { doesKnowCommand(command: CLEAN_UP_HOUSE) }
	  |                                                  ^
""",
)

private val undefinedArgumentOnDirectiveErrors = listOf(
	"""
	Unknown argument 'unless' for directive 'include'.

	<document>:1:78
	1 | fragment invalidArgName on Dog { isHouseTrained(atOtherHomes: true) @include(unless: false) }
	  |                                                                              ^
""",
)
