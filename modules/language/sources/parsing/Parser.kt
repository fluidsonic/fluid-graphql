package io.fluidsonic.graphql

import io.fluidsonic.graphql.Token.Kind as TokenKind

internal class Parser private constructor(source: GDocumentSource.Parsable, maxTokens: Int? = null) {

	private val lexer = Lexer(source = source, maxTokens = maxTokens)

	private inline fun <T> any(openKind: TokenKind, parse: () -> T, closeKind: TokenKind): List<T> {
		expectToken(openKind)

		val elements = mutableListOf<T>()

		while (expectOptionalToken(closeKind) == null) {
			elements += parse()
		}

		return elements
	}

	private fun expectKeyword(keyword: String) {
		lexer.currentToken
			.takeIf { it.kind == TokenKind.NAME && it.value == keyword }
			?.also { lexer.advance() }
			?: unexpectedTokenError(expected = "\"$keyword\"")
	}

	private fun expectOptionalKeyword(keyword: String) = null != lexer.currentToken
		.takeIf { it.kind == TokenKind.NAME && it.value == keyword }
		?.also { lexer.advance() }

	private fun expectOptionalToken(kind: TokenKind) = lexer.currentToken
		.takeIf { it.kind == kind }
		?.also { lexer.advance() }

	private fun expectToken(kind: TokenKind) = lexer.currentToken
		.takeIf { it.kind == kind }
		?.also { lexer.advance() }
		?: unexpectedTokenError(expected = kind.toString())

	private fun makeOrigin(startToken: Token, endToken: Token = lexer.previousToken) = lexer.source.makeOrigin(
		startPosition = startToken.startPosition,
		endPosition = endToken.endPosition,
		column = startToken.startPosition - startToken.linePosition + 1,
		line = startToken.lineNumber,
	)
		?: DocumentPosition(
			source = lexer.source,
			startToken = startToken,
			endToken = endToken,
		)

	private inline fun <T> many(openKind: TokenKind, parse: () -> T, closeKind: TokenKind): List<T> {
		val elements = mutableListOf<T>()

		expectToken(openKind)

		do {
			elements += parse()
		} while (expectOptionalToken(closeKind) == null)

		return elements
	}

	private inline fun <T> optionalMany(openKind: TokenKind, parse: () -> T, closeKind: TokenKind) = if (expectOptionalToken(openKind) != null) {
		val elements = mutableListOf<T>()

		do {
			elements += parse()
		} while (expectOptionalToken(closeKind) == null)

		elements
	} else {
		emptyList()
	}

	/**
	 * Parses one `Argument : Name : Value`, propagating [isConstant] so a `ValueConst` position refuses a variable.
	 *
	 * Also supplies `ObjectField : Name : Value`, which is the same production under a different name.
	 */
	// https://spec.graphql.org/draft/#sec-Language.Arguments
	// https://spec.graphql.org/draft/#Argument
	// https://spec.graphql.org/draft/#ObjectField
	private fun parseArgument(isConstant: Boolean): GArgument {
		val startToken = lexer.currentToken
		val name = parseName()
		expectToken(TokenKind.COLON)
		val value = parseValue(isConstant = isConstant)

		return GArgument(
			name = name,
			origin = makeOrigin(startToken = startToken),
			value = value,
		)
	}

	/** `Arguments : ( Argument+ )` — `optionalMany` is what makes the list optional but never empty. */
	// https://spec.graphql.org/draft/#sec-Language.Arguments
	// https://spec.graphql.org/draft/#Arguments
	private fun parseArguments(isConstant: Boolean) = optionalMany(
		TokenKind.PAREN_L,
		{ parseArgument(isConstant) },
		TokenKind.PAREN_R,
	)

	// The one function behind all three `GArgumentDefinition` subtypes, so it is the single site enforcing the
	// production's `Description? Name : Type DefaultValue? DirectivesConst?` order. `parseValue(isConstant = true)` and
	// `parseDirectives(isConstant = true)` below are what make the default value and the directives `Const`.
	// https://spec.graphql.org/draft/#InputValueDefinition
	// https://spec.graphql.org/draft/#DefaultValue
	private fun parseArgumentDefinition(definitionType: ArgumentDefinitionType): GArgumentDefinition {
		val startToken = lexer.currentToken
		val description = parseDescription()
		val name = parseName()
		expectToken(TokenKind.COLON)
		val type = parseTypeReference()
		val defaultValue = expectOptionalToken(TokenKind.EQUALS)
			?.let { parseValue(isConstant = true) }
		val directives = parseDirectives(isConstant = true)

		return when (definitionType) {
			ArgumentDefinitionType.directiveDefinition ->
				GDirectiveArgumentDefinition(
					defaultValue = defaultValue,
					description = description,
					directives = directives,
					name = name,
					origin = makeOrigin(startToken = startToken),
					type = type,
				)

			ArgumentDefinitionType.fieldDefinition ->
				GFieldArgumentDefinition(
					defaultValue = defaultValue,
					description = description,
					directives = directives,
					name = name,
					origin = makeOrigin(startToken = startToken),
					type = type,
				)

			ArgumentDefinitionType.inputField ->
				GInputObjectArgumentDefinition(
					defaultValue = defaultValue,
					description = description,
					directives = directives,
					name = name,
					origin = makeOrigin(startToken = startToken),
					type = type,
				)
		}
	}

	// One helper serves both productions, selected by `isBlock`: `ArgumentsDefinition` is the parenthesised form and
	// `InputFieldsDefinition` the braced one. `optionalMany`'s do/while is what enforces the shared `+` — the delimiter
	// pair is optional, but once opened it must yield at least one `InputValueDefinition`.
	// https://spec.graphql.org/draft/#ArgumentsDefinition
	// https://spec.graphql.org/draft/#InputFieldsDefinition
	private fun parseArgumentDefinitions(isBlock: Boolean, definitionType: ArgumentDefinitionType) = optionalMany(
		if (isBlock) TokenKind.BRACE_L else TokenKind.PAREN_L,
		{ parseArgumentDefinition(definitionType) },
		if (isBlock) TokenKind.BRACE_R else TokenKind.PAREN_R,
	)

	/**
	 * Parses one top-level definition, looking past a leading description to decide which kind it introduces.
	 *
	 * The draft gives `OperationDefinition` and `FragmentDefinition` a `Description?` slot of their own, so a
	 * description no longer implies a type-system definition. It still implies *some* definition: query shorthand and
	 * a type system extension have no `Description?` slot, so a description in front of either is a syntax error.
	 */
	// https://spec.graphql.org/draft/#Definition
	private fun parseDefinition(): GDefinition {
		val hasDescription = peekDescription()
		val descriptionToken = lexer.currentToken
		val keywordToken = if (hasDescription) lexer.lookahead() else descriptionToken

		if (keywordToken.kind == TokenKind.NAME) {
			return when (keywordToken.value) {
				"directive", "input", "enum", "interface", "scalar", "schema", "type", "union" ->
					parseTypeSystemDefinition()

				// `TypeSystemExtension` carries no description, so one written in front of `extend` belongs to nothing. The
				// description is what is unexpected, so it — not the keyword behind it — is what the error blames, which is
				// also where graphql-js anchors.
				// https://spec.graphql.org/draft/#TypeSystemExtension
				"extend" -> {
					if (hasDescription) {
						GError.syntax(
							details = "Unexpected description, descriptions are not supported on type system extensions.",
							origin = makeOrigin(startToken = descriptionToken, endToken = descriptionToken),
						).throwException()
					}

					parseTypeSystemExtension()
				}

				"fragment" ->
					parseFragmentDefinition()

				"mutation", "query", "subscription" ->
					parseOperationDefinition()

				else ->
					unexpectedTokenError(keywordToken)
			}
		}

		if (keywordToken.kind == TokenKind.BRACE_L) {
			// https://spec.graphql.org/draft/#sec-Language.Operations.Query-Shorthand
			if (hasDescription) {
				GError.syntax(
					details = "Unexpected description, descriptions are not supported on shorthand queries.",
					origin = makeOrigin(startToken = descriptionToken, endToken = descriptionToken),
				).throwException()
			}

			return parseOperationDefinition()
		}

		unexpectedTokenError(keywordToken)
	}

	/** `Description :: StringValue`, optional in front of every definition that admits one. */
	// https://spec.graphql.org/draft/#sec-Descriptions
	private fun parseDescription() = peekDescription().thenTake { parseStringValue() }

	// https://spec.graphql.org/draft/#Directive
	private fun parseDirective(isConstant: Boolean): GDirective {
		val startToken = expectToken(TokenKind.AT)
		val name = parseName()
		val arguments = parseArguments(isConstant = isConstant)

		return GDirective(
			arguments = arguments,
			name = name,
			origin = makeOrigin(startToken = startToken),
		)
	}

	// https://spec.graphql.org/draft/#sec-Type-System.Directives
	// https://spec.graphql.org/draft/#DirectiveDefinition
	@Suppress("UNCHECKED_CAST")
	private fun parseDirectiveDefinition(): GDirectiveDefinition {
		val startToken = lexer.currentToken
		val description = parseDescription()
		expectKeyword("directive")
		expectToken(TokenKind.AT)
		val name = parseName()
		val arguments = parseArgumentDefinitions(isBlock = false, definitionType = ArgumentDefinitionType.directiveDefinition)
			as List<GDirectiveArgumentDefinition>

		// `DirectivesConst?` sits between `ArgumentsDefinition?` and `repeatable?`, so a directive written after
		// `repeatable` is a syntax error rather than a differently ordered spelling of the same definition.
		val directives = parseDirectives(isConstant = true)
		val isRepeatable = expectOptionalKeyword("repeatable")
		expectKeyword("on")
		val locations = parseDirectiveLocations()

		return GDirectiveDefinition(
			argumentDefinitions = arguments,
			description = description,
			directives = directives,
			isRepeatable = isRepeatable,
			locations = locations,
			name = name,
			origin = makeOrigin(startToken = startToken),
		)
	}

	/**
	 * Parses `extend directive @ Name DirectivesConst`.
	 *
	 * `DirectivesConst` carries no `?`, so an extension contributing no directive is a syntax error — the same shape
	 * every other extension parser here enforces for its own must-contribute-something rule.
	 */
	// https://spec.graphql.org/draft/#DirectiveExtension
	private fun parseDirectiveExtension(): GDirectiveExtension {
		val startToken = lexer.currentToken
		expectKeyword("extend")
		expectKeyword("directive")
		expectToken(TokenKind.AT)
		val name = parseName()
		val directives = parseDirectives(isConstant = true)

		if (directives.isEmpty()) {
			unexpectedTokenError()
		}

		return GDirectiveExtension(
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
		)
	}

	private fun parseDirectiveLocation(): GName {
		val token = lexer.currentToken
		val name = parseName()

		if (GDirectiveLocation.values().none { it.name == name.value }) {
			GError.syntax(
				details = "'${name.value}' is not a valid directive location. Valid values are: ${GDirectiveLocation.values().sortedBy { it.name }.joinToString()}",
				origin = makeOrigin(startToken = token, endToken = token),
			).throwException()
		}

		return name
	}

	// https://spec.graphql.org/draft/#sec-Type-System.Directives
	// https://spec.graphql.org/draft/#DirectiveLocations
	// https://spec.graphql.org/draft/#DirectiveLocation
	private fun parseDirectiveLocations(): List<GName> {
		val locations = mutableListOf<GName>()

		// `DirectiveLocations: `|`? DirectiveLocation` — the leading pipe is optional, as in Example № 92.
		expectOptionalToken(TokenKind.PIPE)

		do {
			locations += parseDirectiveLocation()
		} while (expectOptionalToken(TokenKind.PIPE) != null)

		return locations
	}

	// https://spec.graphql.org/draft/#Directives
	// https://spec.graphql.org/draft/#sec-Language.Directives.Directive-Order-Is-Significant
	private fun parseDirectives(isConstant: Boolean): List<GDirective> {
		val directives = mutableListOf<GDirective>()

		while (peek(TokenKind.AT)) {
			directives += parseDirective(isConstant = isConstant)
		}

		return directives
	}

	/**
	 * Parses the whole source into exactly one `Document`.
	 *
	 * `many` runs from `START_OF_INPUT` to `END_OF_INPUT`, so the Ignored-stripped token sequence must be described by a
	 * single `Document` and nothing may trail it — a stray token is a syntax error rather than a second document.
	 */
	// https://spec.graphql.org/draft/#sec-Language
	// https://spec.graphql.org/draft/#sec-Document
	private fun parseDocument(): GDocument {
		val startToken = lexer.currentToken
		val definitions = many(
			TokenKind.START_OF_INPUT,
			this::parseDefinition,
			TokenKind.END_OF_INPUT,
		)

		return GDocument(
			definitions = definitions,
			origin = makeOrigin(startToken = startToken),
		)
	}

	@Suppress("UNUSED_EXPRESSION") // https://youtrack.jetbrains.com/issue/KT-21282
	private inline fun <Result> parseEntireInput(parse: Parser.() -> Result): Result {
		expectToken(TokenKind.START_OF_INPUT)
		val result = parse()
		expectToken(TokenKind.END_OF_INPUT)

		return result
	}

	// https://spec.graphql.org/draft/#EnumTypeDefinition
	private fun parseEnumTypeDefinition(): GEnumType {
		val startToken = lexer.currentToken
		val description = parseDescription()
		expectKeyword("enum")
		val name = parseName()
		val directives = parseDirectives(isConstant = true)
		val values = parseEnumValueDefinitions()

		return GEnumType(
			description = description,
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
			values = values,
		)
	}

	// Both alternatives require at least one of `DirectivesConst` or `EnumValuesDefinition`, which is what the guard
	// below enforces.
	// https://spec.graphql.org/draft/#EnumTypeExtension
	private fun parseEnumTypeExtension(): GEnumTypeExtension {
		val startToken = lexer.currentToken
		expectKeyword("extend")
		expectKeyword("enum")
		val name = parseName()
		val directives = parseDirectives(isConstant = true)
		val values = parseEnumValueDefinitions()

		if (directives.isEmpty() && values.isEmpty()) {
			unexpectedTokenError()
		}

		return GEnumTypeExtension(
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
			values = values,
		)
	}

	// https://spec.graphql.org/draft/#EnumValueDefinition
	private fun parseEnumValueDefinition(): GEnumValueDefinition {
		val startToken = lexer.currentToken
		val description = parseDescription()
		val nameToken = lexer.currentToken
		val name = parseName()

		// `EnumValue : Name but not true or false or null`, and `EnumValueDefinition` names its value with
		// `EnumValue`, so the three reserved names are rejected here rather than by any later validation.
		// https://spec.graphql.org/draft/#EnumValue
		if (name.value in reservedEnumValueNames) {
			GError.syntax(
				details = "Name \"${name.value}\" is reserved and cannot be used for an enum value.",
				origin = makeOrigin(startToken = nameToken, endToken = nameToken),
			).throwException()
		}

		val directives = parseDirectives(isConstant = true)

		return GEnumValueDefinition(
			description = description,
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
		)
	}

	// https://spec.graphql.org/draft/#EnumValuesDefinition
	private fun parseEnumValueDefinitions() = optionalMany(
		TokenKind.BRACE_L,
		this::parseEnumValueDefinition,
		TokenKind.BRACE_R,
	)

	/** `Field : Alias? Name Arguments? Directives? SelectionSet?` — all four optional slots are parsed below. */
	// https://spec.graphql.org/draft/#sec-Language.Fields
	// https://spec.graphql.org/draft/#Field
	// https://spec.graphql.org/draft/#Alias
	private fun parseFieldSelection(): GFieldSelection {
		val startToken = lexer.currentToken
		val nameOrAlias = parseName()

		val alias: GName?
		val name: GName

		if (expectOptionalToken(TokenKind.COLON) != null) {
			alias = nameOrAlias
			name = parseName()
		} else {
			alias = null
			name = nameOrAlias
		}

		val arguments = parseArguments(isConstant = false)
		val directives = parseDirectives(isConstant = false)
		val selectionSet = peek(TokenKind.BRACE_L).thenTake { parseSelectionSet() }

		return GFieldSelection(
			arguments = arguments,
			alias = alias,
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
			selectionSet = selectionSet,
		)
	}

	// https://spec.graphql.org/draft/#FieldDefinition
	@Suppress("UNCHECKED_CAST")
	private fun parseFieldDefinition(): GFieldDefinition {
		val startToken = lexer.currentToken
		val description = parseDescription()
		val name = parseName()
		val arguments = parseArgumentDefinitions(isBlock = false, definitionType = ArgumentDefinitionType.fieldDefinition)
			as List<GFieldArgumentDefinition>
		expectToken(TokenKind.COLON)
		val type = parseTypeReference()
		val directives = parseDirectives(isConstant = true)

		return GFieldDefinition(
			argumentDefinitions = arguments,
			description = description,
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
			type = type,
		)
	}

	// https://spec.graphql.org/draft/#FieldsDefinition
	private fun parseFieldDefinitions() = optionalMany(
		TokenKind.BRACE_L,
		this::parseFieldDefinition,
		TokenKind.BRACE_R,
	)

	// https://spec.graphql.org/draft/#FragmentSpread
	// https://spec.graphql.org/draft/#TypeCondition
	private fun parseFragmentSelection(): GSelection {
		val startToken = expectToken(TokenKind.SPREAD)

		// TypeCondition : on NamedType — the type after 'on' is a bare NamedType, never List/NonNull.
		// https://spec.graphql.org/draft/#sec-Type-Conditions
		val hasTypeCondition = expectOptionalKeyword("on")
		if (!hasTypeCondition && peek(TokenKind.NAME)) {
			val name = parseFragmentName()
			val directives = parseDirectives(isConstant = false)

			return GFragmentSelection(
				directives = directives,
				name = name,
				origin = makeOrigin(startToken = startToken),
			)
		}

		val typeCondition = hasTypeCondition.thenTake { parseNamedType() }
		val directives = parseDirectives(isConstant = false)
		val selectionSet = parseSelectionSet()

		// https://spec.graphql.org/draft/#sec-Inline-Fragments
		return GInlineFragmentSelection(
			directives = directives,
			selectionSet = selectionSet,
			origin = makeOrigin(startToken = startToken),
			typeCondition = typeCondition,
		)
	}

	// https://spec.graphql.org/draft/#TypeCondition
	private fun parseFragmentDefinition(): GFragmentDefinition {
		val startToken = lexer.currentToken
		val description = parseDescription()
		expectKeyword("fragment")
		val name = parseFragmentName()
		val variableDefinitions = parseVariableDefinitions()
		// TypeCondition : on NamedType
		// https://spec.graphql.org/draft/#sec-Type-Conditions
		expectKeyword("on")
		val typeCondition = parseNamedType()
		val directives = parseDirectives(isConstant = false)
		val selectionSet = parseSelectionSet()

		return GFragmentDefinition(
			description = description,
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
			selectionSet = selectionSet,
			typeCondition = typeCondition,
			variableDefinitions = variableDefinitions,
		)
	}

	// https://spec.graphql.org/draft/#FragmentName
	private fun parseFragmentName() = lexer.currentToken
		.takeIf { it.value != "on" }
		?.let { parseName() }
		?: unexpectedTokenError()

	// The single `expectOptionalToken(TokenKind.AMP)` before the loop is what implements the `&?` — one optional leading
	// ampersand, never two — and the do/while implements the `+`, so `implements` with no named type is a syntax error.
	// https://spec.graphql.org/draft/#ImplementsInterfaces
	private fun parseImplementsInterfaces(): List<GNamedTypeRef> {
		if (!expectOptionalKeyword("implements")) {
			return emptyList()
		}

		val interfaces = mutableListOf<GNamedTypeRef>()

		expectOptionalToken(TokenKind.AMP)
		do {
			interfaces += parseNamedType()
		} while (expectOptionalToken(TokenKind.AMP) != null)

		return interfaces
	}

	// https://spec.graphql.org/draft/#InputObjectTypeDefinition
	@Suppress("UNCHECKED_CAST")
	private fun parseInputObjectTypeDefinition(): GInputObjectType {
		val startToken = lexer.currentToken
		val description = parseDescription()
		expectKeyword("input")
		val name = parseName()
		val directives = parseDirectives(isConstant = true)
		val arguments = parseArgumentDefinitions(isBlock = true, definitionType = ArgumentDefinitionType.inputField)
			as List<GInputObjectArgumentDefinition>

		return GInputObjectType(
			argumentDefinitions = arguments,
			description = description,
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
		)
	}

	// Both alternatives require at least one of `DirectivesConst` or `InputFieldsDefinition` — neither carries a `?` in
	// its own alternative — which is what the guard below enforces.
	// https://spec.graphql.org/draft/#InputObjectTypeExtension
	@Suppress("UNCHECKED_CAST")
	private fun parseInputObjectTypeExtension(): GInputObjectTypeExtension {
		val startToken = lexer.currentToken
		expectKeyword("extend")
		expectKeyword("input")
		val name = parseName()
		val directives = parseDirectives(isConstant = true)
		val arguments = parseArgumentDefinitions(isBlock = true, definitionType = ArgumentDefinitionType.inputField)
			as List<GInputObjectArgumentDefinition>

		if (directives.isEmpty() && arguments.isEmpty()) {
			unexpectedTokenError()
		}

		return GInputObjectTypeExtension(
			argumentDefinitions = arguments,
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
		)
	}

	// `FieldsDefinition` is optional here, so an interface with no fields parses and is refused later by §3.7.4 rather
	// than by the grammar.
	// https://spec.graphql.org/draft/#InterfaceTypeDefinition
	private fun parseInterfaceTypeDefinition(): GInterfaceType {
		val startToken = lexer.currentToken
		val description = parseDescription()
		expectKeyword("interface")
		val name = parseName()
		val interfaces = parseImplementsInterfaces()
		val directives = parseDirectives(isConstant = true)
		val fields = parseFieldDefinitions()

		return GInterfaceType(
			description = description,
			directives = directives,
			fieldDefinitions = fields,
			interfaces = interfaces,
			name = name,
			origin = makeOrigin(startToken = startToken),
		)
	}

	// The `InterfaceTypeExtension` production, including its refusal of an all-empty extension below: every
	// alternative requires at least one of `ImplementsInterfaces`, `DirectivesConst` or `FieldsDefinition`.
	// https://spec.graphql.org/draft/#sec-Interface-Extensions
	// https://spec.graphql.org/draft/#InterfaceTypeExtension
	private fun parseInterfaceTypeExtension(): GInterfaceTypeExtension {
		val startToken = lexer.currentToken
		expectKeyword("extend")
		expectKeyword("interface")
		val name = parseName()
		val interfaces = parseImplementsInterfaces()
		val directives = parseDirectives(isConstant = true)
		val fields = parseFieldDefinitions()

		if (interfaces.isEmpty() && directives.isEmpty() && fields.isEmpty()) {
			unexpectedTokenError()
		}

		return GInterfaceTypeExtension(
			directives = directives,
			fieldDefinitions = fields,
			interfaces = interfaces,
			name = name,
			origin = makeOrigin(startToken = startToken),
		)
	}

	/**
	 * Parses `ListValue : [ ] | [ Value+ ]`. `any` supplies both alternatives at once, since it admits an empty list.
	 *
	 * Commas between elements never reach here — they are `Ignored` and the lexer has already dropped them.
	 */
	// https://spec.graphql.org/draft/#sec-List-Value
	// https://spec.graphql.org/draft/#ListValue
	private fun parseList(isConstant: Boolean): GListValue {
		val startToken = lexer.currentToken
		val elements = any(
			TokenKind.BRACKET_L,
			{ parseValue(isConstant = isConstant) },
			TokenKind.BRACKET_R,
		)

		return GListValue(
			elements = elements,
			origin = makeOrigin(startToken = startToken),
		)
	}

	private fun parseName(): GName {
		val startToken = expectToken(TokenKind.NAME)

		return GName(
			origin = makeOrigin(startToken = startToken),
			value = startToken.value!!,
		)
	}

	// https://spec.graphql.org/draft/#NamedType
	private fun parseNamedType(): GNamedTypeRef {
		val startToken = lexer.currentToken
		val name = parseName()

		return GNamedTypeRef(
			name = name,
			origin = makeOrigin(startToken = startToken),
		)
	}

	// `FieldsDefinition` is optional (alternative 2), so `type Hello` parses and is refused later by §3.6.1 rather than
	// by the grammar. The slot order is fixed: `ImplementsInterfaces?` precedes `DirectivesConst?`.
	// https://spec.graphql.org/draft/#ObjectTypeDefinition
	private fun parseObjectTypeDefinition(): GObjectType {
		val startToken = lexer.currentToken
		val description = parseDescription()
		expectKeyword("type")
		val name = parseName()
		val interfaces = parseImplementsInterfaces()
		val directives = parseDirectives(isConstant = true)
		val fields = parseFieldDefinitions()

		return GObjectType(
			description = description,
			directives = directives,
			fieldDefinitions = fields,
			interfaces = interfaces,
			name = name,
			origin = makeOrigin(startToken = startToken),
		)
	}

	// All three alternatives require at least one of `ImplementsInterfaces`, `DirectivesConst` or `FieldsDefinition`,
	// which is what the guard below enforces.
	// https://spec.graphql.org/draft/#ObjectTypeExtension
	private fun parseObjectTypeExtension(): GObjectTypeExtension {
		val startToken = lexer.currentToken
		expectKeyword("extend")
		expectKeyword("type")
		val name = parseName()
		val interfaces = parseImplementsInterfaces()
		val directives = parseDirectives(true)
		val fields = parseFieldDefinitions()

		if (interfaces.isEmpty() && directives.isEmpty() && fields.isEmpty()) {
			unexpectedTokenError()
		}

		return GObjectTypeExtension(
			directives = directives,
			fieldDefinitions = fields,
			interfaces = interfaces,
			name = name,
			origin = makeOrigin(startToken = startToken),
		)
	}

	/**
	 * Parses `ObjectValue : { } | { ObjectField+ }`; `any` supplies both alternatives.
	 *
	 * [parseArgument] supplies `ObjectField : Name : Value` and propagates [isConstant] into the field's value.
	 */
	// https://spec.graphql.org/draft/#sec-Input-Object-Values
	// https://spec.graphql.org/draft/#ObjectValue
	private fun parseObjectValue(isConstant: Boolean): GObjectValue {
		val startToken = lexer.currentToken
		val arguments = any(
			TokenKind.BRACE_L,
			{ parseArgument(isConstant = isConstant) },
			TokenKind.BRACE_R,
		)

		return GObjectValue(
			arguments = arguments,
			origin = makeOrigin(startToken = startToken),
		)
	}

	private fun parseOperationDefinition(): GOperationDefinition {
		val startToken = lexer.currentToken

		if (peek(TokenKind.BRACE_L)) {
			val selectionSet = parseSelectionSet()

			return GOperationDefinition(
				directives = emptyList(),
				name = null,
				origin = makeOrigin(startToken = startToken),
				selectionSet = selectionSet,
				type = GOperationType.query,
				variableDefinitions = emptyList(),
			)
		}

		val description = parseDescription()
		val type = parseOperationType()
		val name = peek(TokenKind.NAME).thenTake { parseName() }
		val variableDefinitions = parseVariableDefinitions()
		val directives = parseDirectives(isConstant = false)
		val selectionSet = parseSelectionSet()

		return GOperationDefinition(
			description = description,
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
			selectionSet = selectionSet,
			type = type,
			variableDefinitions = variableDefinitions,
		)
	}

	// https://spec.graphql.org/draft/#OperationType
	private fun parseOperationType(): GOperationType {
		val token = expectToken(TokenKind.NAME)

		return when (token.value) {
			"mutation" -> GOperationType.mutation
			"query" -> GOperationType.query
			"subscription" -> GOperationType.subscription
			else -> unexpectedTokenError(token)
		}
	}

	// `parseNamedType()` rather than `parseTypeReference()` is deliberate: the production's right-hand side is
	// `NamedType`, not `Type`, so `[Foo]` and `Foo!` are grammar errors here rather than schema-validation errors.
	// https://spec.graphql.org/draft/#RootOperationTypeDefinition
	private fun parseOperationTypeDefinition(): GOperationTypeDefinition {
		val startToken = lexer.currentToken
		val operation = parseOperationType()
		expectToken(TokenKind.COLON)
		val type = parseNamedType()

		return GOperationTypeDefinition(
			operationType = operation,
			origin = makeOrigin(startToken = startToken),
			type = type,
		)
	}

	// `DirectivesConst` carries no `?`, so an extension contributing no directive is a syntax error.
	// https://spec.graphql.org/draft/#ScalarTypeExtension
	private fun parseScalarTypeExtension(): GScalarTypeExtension {
		val startToken = lexer.currentToken
		expectKeyword("extend")
		expectKeyword("scalar")
		val name = parseName()
		val directives = parseDirectives(isConstant = true)

		if (directives.isEmpty()) {
			unexpectedTokenError()
		}

		return GScalarTypeExtension(
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
		)
	}

	// `optionalMany` is what implements the production's `[lookahead ≠ {]` alternative and the Note that goes with it:
	// a directives-only `extend schema @foo` does not consume a following `{`, so the brace opens the next definition
	// rather than an empty operation-type block.
	// https://spec.graphql.org/draft/#sec-Schema-Extension
	// https://spec.graphql.org/draft/#SchemaExtension
	private fun parseSchemaExtension(): GSchemaExtension {
		val startToken = lexer.currentToken
		expectKeyword("extend")
		expectKeyword("schema")
		val directives = parseDirectives(isConstant = true)
		val operationTypes = optionalMany(
			TokenKind.BRACE_L,
			this::parseOperationTypeDefinition,
			TokenKind.BRACE_R,
		)

		if (directives.isEmpty() && operationTypes.isEmpty()) {
			unexpectedTokenError()
		}

		return GSchemaExtension(
			directives = directives,
			operationTypeDefinitions = operationTypes,
			origin = makeOrigin(startToken = startToken),
		)
	}

	// https://spec.graphql.org/draft/#ScalarTypeDefinition
	private fun parseScalarTypeDefinition(): GCustomScalarType {
		val startToken = lexer.currentToken
		val description = parseDescription()
		expectKeyword("scalar")
		val name = parseName()
		val directives = parseDirectives(isConstant = true)

		return GCustomScalarType(
			description = description,
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
		)
	}

	// `many(…)` rather than `optionalMany(…)` — the asymmetry with `parseSchemaExtension` above — is what makes the brace
	// block mandatory and its list non-empty: `SchemaDefinition` has no `[lookahead ≠ {]` alternative.
	// https://spec.graphql.org/draft/#SchemaDefinition
	private fun parseSchemaDefinition(): GSchemaDefinition {
		val startToken = lexer.currentToken
		val descriptionNode = parseDescription()
		expectKeyword("schema")
		val directives = parseDirectives(isConstant = true)
		val operationTypes = many(
			TokenKind.BRACE_L,
			this::parseOperationTypeDefinition,
			TokenKind.BRACE_R,
		)

		return GSchemaDefinition(
			descriptionNode = descriptionNode,
			directives = directives,
			operationTypeDefinitions = operationTypes,
			origin = makeOrigin(startToken = startToken),
		)
	}

	/** `Selection : Field | FragmentSpread | InlineFragment` — only the first cannot start with `...`. */
	// https://spec.graphql.org/draft/#sec-Selection-Sets
	// https://spec.graphql.org/draft/#Selection
	private fun parseSelection() = if (peek(TokenKind.SPREAD)) {
		parseFragmentSelection()
	} else {
		parseFieldSelection()
	}

	/** `SelectionSet : { Selection+ }` — `many` is what forbids the empty `{ }`. */
	// https://spec.graphql.org/draft/#sec-Selection-Sets
	// https://spec.graphql.org/draft/#SelectionSet
	private fun parseSelectionSet(): GSelectionSet {
		val startToken = lexer.currentToken
		val selections = many(
			TokenKind.BRACE_L,
			this::parseSelection,
			TokenKind.BRACE_R,
		)

		return GSelectionSet(
			origin = makeOrigin(startToken = startToken),
			selections = selections,
		)
	}

	/** `StringValue` in either spelling; the lexer has already applied `BlockStringValue()` to a `BlockString`. */
	// https://spec.graphql.org/draft/#sec-String-Value
	// https://spec.graphql.org/draft/#StringValue
	private fun parseStringValue(): GStringValue {
		val startToken = lexer.currentToken
		lexer.advance()

		return GStringValue(
			isBlock = startToken.kind == TokenKind.BLOCK_STRING,
			origin = makeOrigin(startToken = startToken),
			value = startToken.value!!,
		)
	}

	// https://spec.graphql.org/draft/#Type
	private fun parseTypeReference(): GTypeRef {
		val startToken = lexer.currentToken

		var type: GTypeRef
		// https://spec.graphql.org/draft/#ListType
		if (expectOptionalToken(TokenKind.BRACKET_L) != null) {
			type = parseTypeReference()
			expectToken(TokenKind.BRACKET_R)

			type = GListTypeRef(
				elementType = type,
				origin = makeOrigin(startToken = startToken),
			)
		} else {
			type = parseNamedType()
		}

		// Exactly one bang is consumed, never a second: that is what makes `String!!` a syntax error rather than
		// a doubly wrapped reference the model would then have to reject.
		// https://spec.graphql.org/draft/#sec-Non-Null.Type-Validation
		// https://spec.graphql.org/draft/#NonNullType
		if (expectOptionalToken(TokenKind.BANG) != null) {
			type = GNonNullTypeRef(
				nullableRef = type,
				origin = makeOrigin(startToken = startToken),
			)
		}

		return type
	}

	// Dispatches exactly the three alternatives of the `TypeSystemDefinition` production —
	// SchemaDefinition | TypeDefinition | DirectiveDefinition — which together with the executable definitions is
	// what makes a `TypeSystemDocument` a plain `Document` here rather than a separate parse entry point.
	// https://spec.graphql.org/draft/#TypeSystemDocument
	// https://spec.graphql.org/draft/#TypeSystemDefinition
	// https://spec.graphql.org/draft/#TypeDefinition
	private fun parseTypeSystemDefinition(): GTypeSystemDefinition {
		val keywordToken =
			if (peekDescription()) {
				lexer.lookahead()
			} else {
				lexer.currentToken
			}

		if (keywordToken.kind != TokenKind.NAME) {
			unexpectedTokenError(keywordToken)
		}

		return when (keywordToken.value) {
			"directive" -> parseDirectiveDefinition()
			"enum" -> parseEnumTypeDefinition()
			"input" -> parseInputObjectTypeDefinition()
			"interface" -> parseInterfaceTypeDefinition()
			"scalar" -> parseScalarTypeDefinition()
			"schema" -> parseSchemaDefinition()
			"type" -> parseObjectTypeDefinition()
			"union" -> parseUnionTypeDefinition()
			else -> unexpectedTokenError(keywordToken)
		}
	}

	// Dispatches exactly the three alternatives of the `TypeSystemExtension` production —
	// SchemaExtension | TypeExtension | DirectiveExtension. A `TypeSystemExtensionDocument` is a plain `Document` here
	// rather than a separate parse entry point, which is what makes `TypeSystemDefinitionOrExtension` simply the set of
	// alternatives `parseDefinition` above dispatches over.
	// https://spec.graphql.org/draft/#TypeSystemExtensionDocument
	// https://spec.graphql.org/draft/#TypeSystemDefinitionOrExtension
	// https://spec.graphql.org/draft/#TypeSystemExtension
	// https://spec.graphql.org/draft/#TypeExtension
	private fun parseTypeSystemExtension(): GTypeSystemExtension {
		val keywordToken = lexer.lookahead()
		if (keywordToken.kind != TokenKind.NAME) {
			unexpectedTokenError(keywordToken)
		}

		return when (keywordToken.value) {
			"directive" -> parseDirectiveExtension()
			"schema" -> parseSchemaExtension()
			"scalar" -> parseScalarTypeExtension()
			"type" -> parseObjectTypeExtension()
			"interface" -> parseInterfaceTypeExtension()
			"union" -> parseUnionTypeExtension()
			"enum" -> parseEnumTypeExtension()
			"input" -> parseInputObjectTypeExtension()
			else -> unexpectedTokenError(keywordToken)
		}
	}

	// The single `expectOptionalToken(TokenKind.PIPE)` before the loop is what implements the `|?` — one optional leading
	// pipe, never two.
	// https://spec.graphql.org/draft/#UnionMemberTypes
	private fun parseUnionMemberTypes(): List<GNamedTypeRef> {
		if (expectOptionalToken(TokenKind.EQUALS) == null) {
			return emptyList()
		}

		val types = mutableListOf<GNamedTypeRef>()

		expectOptionalToken(TokenKind.PIPE)
		do {
			types += parseNamedType()
		} while (expectOptionalToken(TokenKind.PIPE) != null)

		return types
	}

	// `UnionMemberTypes` is the only optional-and-absent-is-legal member list among the type definitions: `union Hello`
	// parses, and the empty case is caught by §3.8.1 instead. There is no `ImplementsInterfaces?` slot.
	// https://spec.graphql.org/draft/#UnionTypeDefinition
	private fun parseUnionTypeDefinition(): GUnionType {
		val startToken = lexer.currentToken
		val description = parseDescription()
		expectKeyword("union")
		val name = parseName()
		val directives = parseDirectives(isConstant = true)
		val types = parseUnionMemberTypes()

		return GUnionType(
			description = description,
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
			possibleTypes = types,
		)
	}

	// Both alternatives require at least one of `DirectivesConst` or `UnionMemberTypes`, which is what the guard below
	// enforces.
	// https://spec.graphql.org/draft/#UnionTypeExtension
	private fun parseUnionTypeExtension(): GUnionTypeExtension {
		val startToken = lexer.currentToken
		expectKeyword("extend")
		expectKeyword("union")
		val name = parseName()
		val directives = parseDirectives(isConstant = true)
		val types = parseUnionMemberTypes()

		if (directives.isEmpty() && types.isEmpty()) {
			unexpectedTokenError()
		}

		return GUnionTypeExtension(
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
			possibleTypes = types,
		)
	}

	// https://spec.graphql.org/draft/#Value
	private fun parseValue(isConstant: Boolean): GValue {
		val startToken = lexer.currentToken

		return when (startToken.kind) {
			TokenKind.BRACKET_L ->
				parseList(isConstant)

			TokenKind.BRACE_L ->
				parseObjectValue(isConstant)

			TokenKind.FLOAT -> {
				val stringValue = startToken.value!!

				// A syntactically valid *FloatValue* may still exceed the range of a double-precision number — e.g.
				// `1e400` rounds to infinity, which `GFloatValue` cannot represent. Reject it here so that untrusted
				// input surfaces as a syntax error rather than crashing the parser.
				// https://spec.graphql.org/draft/#FloatValue
				val floatValue = stringValue.toDoubleOrNull()?.takeIf { it.isFinite() }
					?: GError.syntax(
						details = "Invalid Float value '$stringValue'.",
						origin = makeOrigin(startToken = startToken, endToken = startToken),
					).throwException()

				lexer.advance()

				GFloatValue(
					origin = makeOrigin(startToken = startToken),
					value = floatValue,
				)
			}

			TokenKind.INT -> {
				// The raw digit string, not a parsed number: the 32-bit bound is `Int`'s input-coercion rule, not a
				// lexical one, and enforcing any bound here — even `Long`'s — would put a ceiling on a production that
				// has none, and would also keep an out-of-range integer literal away from `Float`, which must accept it.
				// The lexer has already validated the token's shape, so there is no failure path left to take here.
				// https://spec.graphql.org/draft/#IntValue
				val stringValue = startToken.value!!

				lexer.advance()

				GIntValue(
					origin = makeOrigin(startToken = startToken),
					value = stringValue,
				)
			}

			TokenKind.STRING,
			TokenKind.BLOCK_STRING,
			->
				parseStringValue()

			TokenKind.NAME -> {
				lexer.advance()

				when (startToken.value) {
					// `BooleanValue :: one of true false` — exactly these two lowercase keywords, so `True` is an EnumValue.
					// https://spec.graphql.org/draft/#sec-Boolean-Value
					// https://spec.graphql.org/draft/#BooleanValue
					"true", "false" ->
						GBooleanValue(
							origin = makeOrigin(startToken = startToken),
							value = startToken.value == "true",
						)

					// `NullValue :: null` — the lowercase keyword only, so `NULL` is an EnumValue.
					// https://spec.graphql.org/draft/#sec-Null-Value
					// https://spec.graphql.org/draft/#NullValue
					"null" ->
						GNullValue(
							origin = makeOrigin(startToken = startToken),
						)

					else ->
						GEnumValue(
							name = startToken.value!!,
							origin = makeOrigin(startToken = startToken),
						)
				}
			}

			TokenKind.DOLLAR ->
				if (isConstant) {
					unexpectedTokenError()
				} else {
					parseVariable()
				}

			else ->
				unexpectedTokenError()
		}
	}

	// https://spec.graphql.org/draft/#Variable
	private fun parseVariable(): GVariableRef {
		val startToken = lexer.currentToken
		expectToken(TokenKind.DOLLAR)
		val name = parseName()

		return GVariableRef(
			name = name,
			origin = makeOrigin(startToken = startToken),
		)
	}

	private fun parseVariableDefinition(): GVariableDefinition {
		val startToken = lexer.currentToken
		val description = parseDescription()
		expectToken(TokenKind.DOLLAR)
		val name = parseName()
		expectToken(TokenKind.COLON)
		val type = parseTypeReference()
		// `DefaultValue : = ValueConst` in full: `isConstant = true` is what refuses a variable at every nesting depth.
		// https://spec.graphql.org/draft/#sec-Language.Variables
		// https://spec.graphql.org/draft/#DefaultValue
		val defaultValue = expectOptionalToken(TokenKind.EQUALS)?.let { parseValue(isConstant = true) }
		val directives = parseDirectives(isConstant = true)

		return GVariableDefinition(
			defaultValue = defaultValue,
			description = description,
			directives = directives,
			name = name,
			origin = makeOrigin(startToken = startToken),
			type = type,
		)
	}

	/**
	 * Parses `VariablesDefinition : ( VariableDefinition+ )`. `optionalMany`'s do/while enforces the one-or-more, so
	 * `query Q()` is a syntax error.
	 *
	 * fluid deliberately calls this from `parseFragmentDefinition` too, contrary to this section's "at the top of an
	 * operation" wording — a recorded decision, see README.md's fragment-variables note. Do not "fix" the parser.
	 */
	// https://spec.graphql.org/draft/#sec-Language.Variables
	// https://spec.graphql.org/draft/#VariablesDefinition
	private fun parseVariableDefinitions() = optionalMany(
		TokenKind.PAREN_L,
		this::parseVariableDefinition,
		TokenKind.PAREN_R,
	)

	private fun peek(kind: TokenKind) = lexer.currentToken.kind == kind

	/** `Description :: StringValue` admits both spellings, so both token kinds open a description. */
	// https://spec.graphql.org/draft/#sec-Descriptions
	private fun peekDescription() = peek(TokenKind.STRING) || peek(TokenKind.BLOCK_STRING)

	private fun unexpectedTokenError(token: Token = lexer.currentToken, expected: String? = null): Nothing = GError.syntax(
		details = when (expected) {
			null -> "Unexpected $token."
			else -> "Expected $expected, found $token."
		},
		origin = makeOrigin(startToken = token, endToken = token),
	).throwException()

	companion object {

		/** The names `EnumValue` excludes from `Name`, and therefore the names an enum value must not use. */
		// https://spec.graphql.org/draft/#EnumValue
		private val reservedEnumValueNames = setOf("true", "false", "null")

		fun parseDocument(source: GDocumentSource.Parsable, maxTokens: Int? = null): GResult<GDocument> = GResult.catchErrors {
			Parser(source = source, maxTokens = maxTokens).parseDocument()
		}

		fun parseTypeReference(source: GDocumentSource.Parsable): GResult<GTypeRef> = GResult.catchErrors {
			Parser(source = source).parseEntireInput {
				parseTypeReference()
			}
		}

		fun parseValue(source: GDocumentSource.Parsable): GResult<GValue> = GResult.catchErrors {
			Parser(source = source).parseEntireInput {
				parseValue(isConstant = true)
			}
		}
	}

	private enum class ArgumentDefinitionType {

		directiveDefinition,
		fieldDefinition,
		inputField,
	}

	private data class DocumentPosition(override val source: GDocumentSource, val startToken: Token, val endToken: Token) : GDocumentPosition {

		override val column: Int
			get() = startToken.startPosition - startToken.linePosition + 1

		override val endPosition
			get() = endToken.endPosition

		override val line
			get() = startToken.lineNumber

		override val startPosition
			get() = startToken.startPosition

		override fun toString() = "$startPosition .. ${endPosition - 1}"
	}
}
