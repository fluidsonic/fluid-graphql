package testing

import kotlin.test.Test

/*
 * What each of §3's SDL grammar productions does *not* derive. A sibling of AstSchemaParsingErrorsTests, split off from
 * it only for size: the two read together, and a refusal belongs in whichever file leaves both inside the project's
 * source-length limit.
 *
 * Every message, line and column below was produced by executing both fluid and graphql@17.0.2 on the same input. Where
 * they differ the comment says so; upstream spells the end-of-input token `<EOF>` where fluid writes `<end of input>`,
 * and upstream's constant-value refusal reads `Unexpected variable "$v" in constant value.` where fluid writes the
 * shorter `Unexpected "$".` — that spelling is the standing divergence pinned by
 * AstParsingErrorsTests.testRejectsNonConstantDefaultValues.
 */
class AstSchemaProductionRefusalTests {

	// `EnumValueDefinition : Description? EnumValue DirectivesConst?` — the order is fixed, so a directive written before
	// the value's name is a syntax error. graphql@17.0.2's message and position are byte-identical.
	// https://spec.graphql.org/draft/#EnumValueDefinition
	@Test
	fun testRejectsAnEnumValueWhoseDirectivePrecedesItsName() {
		assertSyntaxError(
			content = "enum Foo { @d A }",
			message = """Syntax Error: Expected Name, found "@".""",
			line = 1,
			column = 12,
		)
	}

	// `TypeSystemExtension` has no `Description?` slot in any of its three alternatives, so a description in front of
	// `extend` belongs to nothing. graphql@17.0.2 anchors at the same position (line 1, column 1) and says
	// `Unexpected description, only GraphQL definitions support descriptions.`; fluid names the construct instead.
	// https://spec.graphql.org/draft/#TypeSystemExtension
	@Test
	fun testRejectsDescriptionOnATypeSystemExtension() {
		assertSyntaxError(
			content = "\"d\" extend schema @foo",
			message = "Syntax Error: Unexpected description, descriptions are not supported on type system extensions.",
			line = 1,
			column = 1,
		)

		assertSyntaxError(
			content = "\"d\" extend type Foo @x",
			message = "Syntax Error: Unexpected description, descriptions are not supported on type system extensions.",
			line = 1,
			column = 1,
		)
	}

	// The absent `Description?` slot is a property of `TypeExtension` itself, not only of `TypeSystemExtension`.
	// https://spec.graphql.org/draft/#TypeExtension
	@Test
	fun testRejectsDescriptionBeforeTypeExtension() {
		assertSyntaxError(
			content = "\"d\" extend scalar Foo @a",
			message = "Syntax Error: Unexpected description, descriptions are not supported on type system extensions.",
			line = 1,
			column = 1,
		)
	}

	// `ObjectTypeExtension` has no `Description?` slot either.
	// https://spec.graphql.org/draft/#ObjectTypeExtension
	@Test
	fun testRejectsDescriptionOnObjectTypeExtension() {
		assertSyntaxError(
			content = "\"d\" extend type Foo @d",
			message = "Syntax Error: Unexpected description, descriptions are not supported on type system extensions.",
			line = 1,
			column = 1,
		)
	}

	// A keyword that introduces none of the alternatives of `TypeDefinition` (nor `SchemaDefinition` or
	// `DirectiveDefinition`) is not a `TypeSystemDefinition`. Byte-identical to graphql@17.0.2.
	// https://spec.graphql.org/draft/#TypeDefinition
	@Test
	fun testRejectsUnknownTypeSystemKeyword() {
		assertSyntaxError(
			content = "widget Foo { f: Int }",
			message = """Syntax Error: Unexpected Name "widget".""",
			line = 1,
			column = 1,
		)
	}

	// Likewise for `TypeExtension`: `extend` must be followed by one of the eight type keywords. Byte-identical to
	// graphql@17.0.2.
	// https://spec.graphql.org/draft/#TypeExtension
	@Test
	fun testRejectsUnknownTypeExtensionKeyword() {
		assertSyntaxError(
			content = "extend widget Foo",
			message = """Syntax Error: Unexpected Name "widget".""",
			line = 1,
			column = 8,
		)
	}

	// `SchemaDefinition : Description? schema DirectivesConst? { RootOperationTypeDefinition+ }` — unlike
	// `SchemaExtension` there is no `[lookahead ≠ {]` alternative, so the brace block is mandatory and non-empty.
	// graphql@17.0.2 emits the identical message and position, spelling the token `<EOF>` where fluid writes
	// `<end of input>`.
	// https://spec.graphql.org/draft/#SchemaDefinition
	@Test
	fun testRejectsSchemaDefinitionWithoutBraces() {
		assertSyntaxError(
			content = "schema",
			message = "Syntax Error: Expected \"{\", found <end of input>.",
			line = 1,
			column = 7,
		)
	}

	// https://spec.graphql.org/draft/#SchemaDefinition
	@Test
	fun testRejectsSchemaDefinitionWithDirectivesButNoBraces() {
		assertSyntaxError(
			content = "schema @foo",
			message = "Syntax Error: Expected \"{\", found <end of input>.",
			line = 1,
			column = 12,
		)
	}

	// https://spec.graphql.org/draft/#SchemaDefinition
	@Test
	fun testRejectsSchemaDefinitionWithEmptyBraces() {
		assertSyntaxError(
			content = "schema { }",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 10,
		)
	}

	// `RootOperationTypeDefinition : OperationType : NamedType` — the right-hand side is `NamedType`, not `Type`, so a
	// wrapping type is a grammar error rather than a schema-validation one. Both messages are verbatim from
	// graphql@17.0.2, the same argument the union-member test above pins.
	// https://spec.graphql.org/draft/#RootOperationTypeDefinition
	@Test
	fun testRejectsRootOperationTypeOfAWrappingType() {
		assertSyntaxError(
			content = "schema { query: [Foo] }",
			message = """Syntax Error: Expected Name, found "[".""",
			line = 1,
			column = 17,
		)

		assertSyntaxError(
			content = "schema { query: Foo! }",
			message = """Syntax Error: Expected Name, found "!".""",
			line = 1,
			column = 20,
		)
	}

	// The left-hand side is `OperationType`, which derives only `query`, `mutation` and `subscription`.
	// https://spec.graphql.org/draft/#RootOperationTypeDefinition
	@Test
	fun testRejectsUnknownRootOperationTypeKeyword() {
		assertSyntaxError(
			content = "schema { badop: Foo }",
			message = """Syntax Error: Unexpected Name "badop".""",
			line = 1,
			column = 10,
		)
	}

	// `ScalarTypeDefinition : Description? scalar Name DirectivesConst?` — `Const` excludes a variable from the directive
	// arguments. graphql@17.0.2 rejects the same position with its longer `Unexpected variable "$v" in constant value.`
	// https://spec.graphql.org/draft/#ScalarTypeDefinition
	@Test
	fun testRejectsVariableInScalarTypeDefinitionDirective() {
		assertSyntaxError(
			content = "scalar Foo @a(b: \$v)",
			message = """Syntax Error: Unexpected "$".""",
			line = 1,
			column = 18,
		)
	}

	// https://spec.graphql.org/draft/#ScalarTypeExtension
	@Test
	fun testRejectsVariableInScalarTypeExtensionDirective() {
		assertSyntaxError(
			content = "extend scalar Foo @a(b: \$v)",
			message = """Syntax Error: Unexpected "$".""",
			line = 1,
			column = 25,
		)
	}

	// `ObjectTypeDefinition` fixes the slot order as `ImplementsInterfaces? DirectivesConst? FieldsDefinition?`, so
	// `implements` after a directive is unreachable. Byte-identical to graphql@17.0.2.
	// https://spec.graphql.org/draft/#ObjectTypeDefinition
	@Test
	fun testRejectsDirectivesBeforeImplements() {
		assertSyntaxError(
			content = "type Foo @a implements B { f: Int }",
			message = """Syntax Error: Unexpected Name "implements".""",
			line = 1,
			column = 13,
		)
	}

	// `FieldsDefinition : { FieldDefinition+ }` — the block is optional, but once opened it needs a field. The sibling
	// `testRejectsObjectTypeExtensionWithEmptyFieldsBlock` above pins the extension form. Byte-identical to
	// graphql@17.0.2.
	// https://spec.graphql.org/draft/#FieldsDefinition
	@Test
	fun testRejectsObjectTypeWithEmptyFieldsBlock() {
		assertSyntaxError(
			content = "type Foo {}",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 11,
		)
	}

	// The parser path is shared with the object form (`parseFieldDefinitions`), so this pins the host rather than new
	// behaviour. Byte-identical to graphql@17.0.2.
	// https://spec.graphql.org/draft/#InterfaceTypeDefinition
	// https://spec.graphql.org/draft/#FieldsDefinition
	@Test
	fun testRejectsInterfaceTypeDefinitionWithEmptyFieldsBlock() {
		assertSyntaxError(
			content = "interface I {}",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 14,
		)
	}

	// The interface twin of `testRejectsObjectTypeExtensionWithEmptyFieldsBlock`. Byte-identical to graphql@17.0.2.
	// https://spec.graphql.org/draft/#InterfaceTypeExtension
	// https://spec.graphql.org/draft/#FieldsDefinition
	@Test
	fun testRejectsInterfaceTypeExtensionWithEmptyFieldsBlock() {
		assertSyntaxError(
			content = "extend interface I {}",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 21,
		)
	}

	// `DirectivesConst` on `InterfaceTypeDefinition` excludes a variable at any nesting depth.
	// https://spec.graphql.org/draft/#InterfaceTypeDefinition
	@Test
	fun testRejectsNonConstantDirectiveArgumentOnInterfaceTypeDefinition() {
		assertSyntaxError(
			content = "interface I @d(x: \$v) { a: Int }",
			message = """Syntax Error: Unexpected "$".""",
			line = 1,
			column = 19,
		)
	}

	// `FieldDefinition : Description? Name ArgumentsDefinition? : Type DirectivesConst?` — the colon and the type are
	// mandatory and the directives come last. All three messages are byte-identical to graphql@17.0.2.
	// https://spec.graphql.org/draft/#FieldDefinition
	@Test
	fun testRejectsFieldDefinitionWithoutColon() {
		assertSyntaxError(
			content = "type Foo { f Int }",
			message = """Syntax Error: Expected ":", found Name "Int".""",
			line = 1,
			column = 14,
		)
	}

	// https://spec.graphql.org/draft/#FieldDefinition
	// https://spec.graphql.org/draft/#ArgumentsDefinition
	@Test
	fun testRejectsFieldDefinitionWithEmptyArgumentList() {
		assertSyntaxError(
			content = "type Foo { f(): Int }",
			message = """Syntax Error: Expected Name, found ")".""",
			line = 1,
			column = 14,
		)
	}

	// https://spec.graphql.org/draft/#FieldDefinition
	@Test
	fun testRejectsFieldDefinitionDirectivesBeforeType() {
		assertSyntaxError(
			content = "type Foo { f @a: Int }",
			message = """Syntax Error: Expected ":", found "@".""",
			line = 1,
			column = 14,
		)
	}

	// The trailing slot is `DirectivesConst?`, so a variable cannot appear in a field definition's directive arguments.
	// https://spec.graphql.org/draft/#FieldDefinition
	@Test
	fun testRejectsVariableInFieldDefinitionDirective() {
		assertSyntaxError(
			content = "type Foo { f: Int @a(b: \$v) }",
			message = """Syntax Error: Unexpected "$".""",
			line = 1,
			column = 25,
		)
	}

	// `ArgumentsDefinition : ( InputValueDefinition+ )` — one or more, so empty parens are a syntax error. Both cases are
	// byte-identical to graphql@17.0.2.
	// https://spec.graphql.org/draft/#ArgumentsDefinition
	@Test
	fun testRejectsEmptyArgumentsDefinition() {
		assertSyntaxError(
			content = "type Q { f(): Int }",
			message = """Syntax Error: Expected Name, found ")".""",
			line = 1,
			column = 12,
		)

		assertSyntaxError(
			content = "directive @d() on FIELD",
			message = """Syntax Error: Expected Name, found ")".""",
			line = 1,
			column = 14,
		)
	}

	// `DefaultValue : = Value[Const]` and `Directives[Const]` — a variable is excluded from `Value[Const]` at any nesting
	// depth, in an argument definition, an input field and a directive argument alike. graphql@17.0.2 rejects all three
	// at the same positions with `Unexpected variable "$v" in constant value.`; fluid's shorter spelling is the standing
	// divergence pinned by `AstParsingErrorsTests.testRejectsNonConstantDefaultValues`.
	// https://spec.graphql.org/draft/#InputValueDefinition
	@Test
	fun testRejectsNonConstantDefaultValueOnAnInputValueDefinition() {
		assertSyntaxError(
			content = "type Q { f(a: Int = \$v): Int }",
			message = """Syntax Error: Unexpected "$".""",
			line = 1,
			column = 21,
		)

		assertSyntaxError(
			content = "input I { a: Int = \$v }",
			message = """Syntax Error: Unexpected "$".""",
			line = 1,
			column = 20,
		)

		assertSyntaxError(
			content = "type Q { f(a: Int @d(x: \$v)): Int }",
			message = """Syntax Error: Unexpected "$".""",
			line = 1,
			column = 25,
		)
	}

	// `ImplementsInterfaces : implements &? NamedType | ImplementsInterfaces & NamedType` — the leading `&` is optional
	// and singular, every `&` must be followed by a named type, and a comma is not a separator here. All three messages
	// are byte-identical to graphql@17.0.2.
	// https://spec.graphql.org/draft/#ImplementsInterfaces
	@Test
	fun testRejectsImplementsWithTrailingAmpersand() {
		assertSyntaxError(
			content = "type Foo implements A & { f: Int }",
			message = """Syntax Error: Expected Name, found "{".""",
			line = 1,
			column = 25,
		)
	}

	// https://spec.graphql.org/draft/#ImplementsInterfaces
	@Test
	fun testRejectsCommaSeparatedImplementsInterfaces() {
		assertSyntaxError(
			content = "type Foo implements A, B { f: Int }",
			message = """Syntax Error: Unexpected Name "B".""",
			line = 1,
			column = 24,
		)
	}

	// https://spec.graphql.org/draft/#ImplementsInterfaces
	@Test
	fun testRejectsImplementsWithoutNamedType() {
		assertSyntaxError(
			content = "type Foo implements & { f: Int }",
			message = """Syntax Error: Expected Name, found "{".""",
			line = 1,
			column = 23,
		)
	}

	// `UnionTypeDefinition` has no `ImplementsInterfaces?` slot, and `UnionMemberTypes` needs a named type once the `=`
	// is written. Both messages are byte-identical to graphql@17.0.2 apart from its `<EOF>` spelling.
	// https://spec.graphql.org/draft/#UnionTypeDefinition
	@Test
	fun testRejectsImplementsOnAUnion() {
		assertSyntaxError(
			content = "union U implements X = A",
			message = """Syntax Error: Unexpected Name "implements".""",
			line = 1,
			column = 9,
		)
	}

	// https://spec.graphql.org/draft/#UnionTypeDefinition
	// https://spec.graphql.org/draft/#UnionMemberTypes
	@Test
	fun testRejectsUnionTypeDefinitionWithBareEquals() {
		assertSyntaxError(
			content = "union U =",
			message = "Syntax Error: Expected Name, found <end of input>.",
			line = 1,
			column = 10,
		)
	}

	// The `UnionTypeExtension` production has no all-empty alternative either. Upstream: `Syntax Error: Unexpected
	// <EOF>.`
	// https://spec.graphql.org/draft/#UnionTypeExtension
	@Test
	fun testRejectsBareUnionTypeExtension() {
		assertSyntaxError(
			content = "extend union U",
			message = "Syntax Error: Unexpected <end of input>.",
			line = 1,
			column = 15,
		)
	}

	// https://spec.graphql.org/draft/#UnionTypeExtension
	// https://spec.graphql.org/draft/#UnionMemberTypes
	@Test
	fun testRejectsUnionTypeExtensionWithBareEquals() {
		assertSyntaxError(
			content = "extend union U =",
			message = "Syntax Error: Expected Name, found <end of input>.",
			line = 1,
			column = 17,
		)
	}

	// https://spec.graphql.org/draft/#UnionTypeExtension
	@Test
	fun testRejectsImplementsOnAUnionTypeExtension() {
		assertSyntaxError(
			content = "extend union U implements X",
			message = """Syntax Error: Unexpected Name "implements".""",
			line = 1,
			column = 16,
		)
	}

	// `EnumValuesDefinition : { EnumValueDefinition+ }` — the block is optional, but once opened it needs a value, with
	// or without preceding directives. Both messages are byte-identical to graphql@17.0.2.
	// https://spec.graphql.org/draft/#EnumTypeDefinition
	// https://spec.graphql.org/draft/#EnumValuesDefinition
	@Test
	fun testRejectsEnumTypeDefinitionWithEmptyValuesBlock() {
		assertSyntaxError(
			content = "enum Foo {}",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 11,
		)

		assertSyntaxError(
			content = "enum Foo @d {}",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 14,
		)
	}

	// The `EnumTypeExtension` production has no all-empty alternative either — neither `DirectivesConst` nor
	// `EnumValuesDefinition` carries a `?` in its own alternative. Upstream: `Syntax Error: Unexpected <EOF>.`
	// https://spec.graphql.org/draft/#EnumTypeExtension
	@Test
	fun testRejectsBareEnumTypeExtension() {
		assertSyntaxError(
			content = "extend enum Foo",
			message = "Syntax Error: Unexpected <end of input>.",
			line = 1,
			column = 16,
		)
	}

	// https://spec.graphql.org/draft/#EnumTypeExtension
	// https://spec.graphql.org/draft/#EnumValuesDefinition
	@Test
	fun testRejectsEnumTypeExtensionWithEmptyValuesBlock() {
		assertSyntaxError(
			content = "extend enum Foo {}",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 18,
		)

		assertSyntaxError(
			content = "extend enum Foo @d {}",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 21,
		)
	}

	// `InputFieldsDefinition : { InputValueDefinition+ }` — same one-or-more rule as its parenthesised twin.
	// Byte-identical to graphql@17.0.2.
	// https://spec.graphql.org/draft/#InputObjectTypeDefinition
	// https://spec.graphql.org/draft/#InputFieldsDefinition
	@Test
	fun testRejectsInputObjectDefinitionWithEmptyFieldsBlock() {
		assertSyntaxError(
			content = "input Foo {}",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 12,
		)
	}

	// `ConstDirectives` in the second alternative carries no `?`, so an extension contributing nothing is a syntax error.
	// Upstream: `Syntax Error: Unexpected <EOF>.`
	// https://spec.graphql.org/draft/#InputObjectTypeExtension
	@Test
	fun testRejectsBareInputObjectTypeExtension() {
		assertSyntaxError(
			content = "extend input Foo",
			message = "Syntax Error: Unexpected <end of input>.",
			line = 1,
			column = 17,
		)
	}

	// https://spec.graphql.org/draft/#InputObjectTypeExtension
	// https://spec.graphql.org/draft/#InputFieldsDefinition
	@Test
	fun testRejectsInputObjectTypeExtensionWithEmptyFieldsBlock() {
		assertSyntaxError(
			content = "extend input Foo {}",
			message = """Syntax Error: Expected Name, found "}".""",
			line = 1,
			column = 19,
		)
	}

	// `DirectiveDefinition : Description? directive @ Name ArgumentsDefinition? DirectivesConst? repeatable? on
	// DirectiveLocations` — the `@` is mandatory, `on DirectiveLocations` carries no `?`, and `ArgumentsDefinition` is
	// parenthesised so a brace block cannot stand in for it. All three messages match graphql@17.0.2, which spells the
	// token `<EOF>` where fluid writes `<end of input>`.
	// https://spec.graphql.org/draft/#DirectiveDefinition
	@Test
	fun testRejectsDirectiveDefinitionWithoutTheAtSign() {
		assertSyntaxError(
			content = "directive a on FIELD",
			message = """Syntax Error: Expected "@", found Name "a".""",
			line = 1,
			column = 11,
		)
	}

	// https://spec.graphql.org/draft/#DirectiveDefinition
	@Test
	fun testRejectsDirectiveDefinitionWithoutLocations() {
		assertSyntaxError(
			content = "directive @a repeatable",
			message = """Syntax Error: Expected "on", found <end of input>.""",
			line = 1,
			column = 24,
		)
	}

	// https://spec.graphql.org/draft/#DirectiveDefinition
	@Test
	fun testRejectsDirectiveDefinitionWithBracedArguments() {
		assertSyntaxError(
			content = "directive @a { x: Int } on FIELD",
			message = """Syntax Error: Expected "on", found "{".""",
			line = 1,
			column = 14,
		)
	}
}
