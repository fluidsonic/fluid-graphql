package testing

import kotlin.test.Test

// https://github.com/graphql/graphql-js/blob/master/src/language/__tests__/schema-parser-test.js
class AstSchemaParsingErrorsTests {

	// A Name that is neither an ExecutableDirectiveLocation nor a TypeSystemDirectiveLocation is not a DirectiveLocation.
	// https://spec.graphql.org/draft/#DirectiveLocation
	@Test
	fun testRejectsDirectiveWithIncorrectLocation() {
		assertSyntaxError(
			content = "directive @foo on FIELD | INCORRECT_LOCATION",
			message = "Syntax Error: 'INCORRECT_LOCATION' is not a valid directive location. Valid values are: " +
				"ARGUMENT_DEFINITION, DIRECTIVE_DEFINITION, ENUM, ENUM_VALUE, FIELD, FIELD_DEFINITION, FRAGMENT_DEFINITION, FRAGMENT_SPREAD, " +
				"INLINE_FRAGMENT, INPUT_FIELD_DEFINITION, INPUT_OBJECT, INTERFACE, MUTATION, OBJECT, QUERY, SCALAR, " +
				"SCHEMA, SUBSCRIPTION, UNION, VARIABLE_DEFINITION",
			line = 1,
			column = 27,
		)
	}

	// The members of an `InputFieldsDefinition` are `InputValueDefinition`s, not `FieldDefinition`s, so an argument list
	// cannot appear on one — which is why §3.10's Note calls Object types inappropriate for re-use here.
	// https://spec.graphql.org/draft/#InputFieldsDefinition
	@Test
	fun testRejectsInputObjectWithArgument() {
		assertSyntaxError(
			content = """
				|input Hello {
				|  world(foo: Int): String
				|}
			""",
			message = """Syntax Error: Expected ":", found "(".""",
			line = 2,
			column = 8,
		)
	}

	@Test
	fun testRejectsUnionWithoutTypes() {
		assertSyntaxError(
			content = "union Hello = |",
			message = """Syntax Error: Expected Name, found <end of input>.""",
			line = 1,
			column = 16,
		)
	}

	@Test
	fun tesRejectsUnionWithLeadingDoublePipe() {
		assertSyntaxError(
			content = "union Hello = || Wo | Rld",
			message = """Syntax Error: Expected Name, found "|".""",
			line = 1,
			column = 16,
		)
	}

	@Test
	fun testRejectsUnionWithDoublePipe() {
		assertSyntaxError(
			content = "union Hello = | Wo | Rld |",
			message = """Syntax Error: Expected Name, found <end of input>.""",
			line = 1,
			column = 27,
		)
	}

	// The member types of a Union are NamedType only: a wrapping type is refused by the grammar, not by schema
	// validation. Both messages are verbatim from graphql@17.0.2 as well as fluid.
	// https://spec.graphql.org/draft/#sec-Unions.Type-Validation
	@Test
	fun testRejectsUnionMemberOfAWrappingType() {
		assertSyntaxError(
			content = "union Hello = [Wo]",
			message = """Syntax Error: Expected Name, found "[".""",
			line = 1,
			column = 15,
		)

		assertSyntaxError(
			content = "union Hello = Wo!",
			message = """Syntax Error: Unexpected "!".""",
			line = 1,
			column = 17,
		)
	}

	// The `SchemaExtension` production has no all-empty alternative: it needs directives, an operation-type block, or
	// both. Upstream's equivalent message is `Syntax Error: Unexpected <EOF>.` — fluid spells the token
	// `<end of input>` throughout, which is the only difference.
	// https://spec.graphql.org/draft/#sec-Schema-Extension
	@Test
	fun testRejectsSchemaExtensionWithoutDirectivesOrOperationTypes() {
		assertSyntaxError(
			content = "extend schema",
			message = "Syntax Error: Unexpected <end of input>.",
			line = 1,
			column = 14,
		)
	}

	// Character-identical to upstream.
	// https://spec.graphql.org/draft/#sec-Schema-Extension
	@Test
	fun testRejectsSchemaExtensionWithEmptyBraces() {
		assertSyntaxError(
			content = "extend schema { }",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 17,
		)
	}

	// The production's `[lookahead ≠ {]` alternative and its Note: a directives-only schema extension must not consume a
	// following `{`, so the brace can only open the *next* definition. Here nothing follows that could be one, and the
	// name inside the braces is therefore unexpected — which is exactly what proves the block was not consumed.
	// `directivesOnlySchemaExtensionDoesNotConsumeAFollowingBrace` in AstSchemaParsingTests pins the accepting half.
	// https://spec.graphql.org/draft/#sec-Schema-Extension
	@Test
	fun testRejectsSchemaExtensionWithDirectivesFollowedByABrace() {
		assertSyntaxError(
			content = "extend schema @foo { a }",
			message = """Syntax Error: Unexpected Name "a".""",
			line = 1,
			column = 22,
		)
	}

	// The `ObjectTypeExtension` production has no all-empty alternative either. Upstream: `Syntax Error: Unexpected
	// <EOF>.`
	// https://spec.graphql.org/draft/#sec-Object-Extensions
	@Test
	fun testRejectsBareObjectTypeExtension() {
		assertSyntaxError(
			content = "extend type Foo",
			message = "Syntax Error: Unexpected <end of input>.",
			line = 1,
			column = 16,
		)
	}

	// The `InterfaceTypeExtension` production has no all-empty alternative either. Upstream: `Syntax Error: Unexpected
	// <EOF>.`
	// https://spec.graphql.org/draft/#sec-Interface-Extensions
	@Test
	fun testRejectsBareInterfaceTypeExtension() {
		assertSyntaxError(
			content = "extend interface Foo",
			message = "Syntax Error: Unexpected <end of input>.",
			line = 1,
			column = 21,
		)
	}

	// Byte-identical to upstream.
	// https://spec.graphql.org/draft/#sec-Object-Extensions
	@Test
	fun testRejectsObjectTypeExtensionWithEmptyFieldsBlock() {
		assertSyntaxError(
			content = "extend type Foo {}",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 18,
		)
	}

	// `EnumValue : Name but not true or false or null` — the three reserved names are excluded from the
	// production that `EnumValueDefinition` builds on, so they cannot name an enum value.
	// https://spec.graphql.org/draft/#EnumValue
	@Test
	fun testRejectsReservedEnumValueNames() {
		for (name in listOf("true", "false", "null")) {
			assertSyntaxError(
				content = "enum Hello { $name }",
				message = """Syntax Error: Name "$name" is reserved and cannot be used for an enum value.""",
				line = 1,
				column = 14,
			)
		}
	}
}
