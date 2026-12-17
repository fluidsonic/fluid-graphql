package testing
import io.fluidsonic.graphql.GDirectiveLocation
import io.fluidsonic.graphql.GNamedTypeRef
import io.fluidsonic.graphql.GNonNullTypeRef
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GStringValue
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

// GraphQL Spec — Built-in Directives
// https://spec.graphql.org/draft/#sec-Type-System.Directives.Built-in-Directives
class DirectiveDefinitionTests {

	@Test
	fun testSkipDirectiveDefined() {
		val schema = GSchema.parse("type Query { field: String }").valueOrThrow()
		val skipDirective = schema.directiveDefinition("skip")
		assertNotNull(skipDirective)
	}

	@Test
	fun testIncludeDirectiveDefined() {
		val schema = GSchema.parse("type Query { field: String }").valueOrThrow()
		val includeDirective = schema.directiveDefinition("include")
		assertNotNull(includeDirective)
	}

	@Test
	fun testDeprecatedDirectiveDefined() {
		val schema = GSchema.parse("type Query { field: String }").valueOrThrow()
		val deprecatedDirective = schema.directiveDefinition("deprecated")
		assertNotNull(deprecatedDirective)
	}

	@Test
	fun testSkipDirectiveHasIfArg() {
		val schema = GSchema.parse("type Query { field: String }").valueOrThrow()
		val skipDirective = schema.directiveDefinition("skip")
		assertNotNull(skipDirective)
		val ifArg = skipDirective.argumentDefinition("if")
		assertNotNull(ifArg)
		// @skip(if: Boolean!) — the type must be non-null Boolean
		assertIs<GNonNullTypeRef>(ifArg.type)
		val innerType = ifArg.type.nullableRef as? GNamedTypeRef
		assertNotNull(innerType)
		assertEquals("Boolean", innerType.name)
	}

	@Test
	fun testIncludeDirectiveHasIfArg() {
		val schema = GSchema.parse("type Query { field: String }").valueOrThrow()
		val includeDirective = schema.directiveDefinition("include")
		assertNotNull(includeDirective)
		val ifArg = includeDirective.argumentDefinition("if")
		assertNotNull(ifArg)
		// @include(if: Boolean!) — the type must be non-null Boolean
		// https://spec.graphql.org/draft/#sec--include
		assertIs<GNonNullTypeRef>(ifArg.type)
		val innerType = ifArg.type.nullableRef as? GNamedTypeRef
		assertNotNull(innerType)
		assertEquals("Boolean", innerType.name)
	}

	@Test
	fun testDeprecatedDirectiveHasReasonArg() {
		val schema = GSchema.parse("type Query { field: String }").valueOrThrow()
		val deprecatedDirective = schema.directiveDefinition("deprecated")
		assertNotNull(deprecatedDirective)
		val reasonArg = deprecatedDirective.argumentDefinition("reason")
		assertNotNull(reasonArg)
		// @deprecated(reason: String! = "No longer supported")
		// https://spec.graphql.org/draft/#sec--deprecated
		assertIs<GNonNullTypeRef>(reasonArg.type)
		val innerType = reasonArg.type.nullableRef as? GNamedTypeRef
		assertNotNull(innerType)
		assertEquals("String", innerType.name)

		// The exact default text is load-bearing rather than cosmetic: `SchemaPrinter` reads it back and elides the
		// argument when a `@deprecated` carries it, so a different string would silently change what schemas print.
		val defaultValue = reasonArg.defaultValue
		assertIs<GStringValue>(defaultValue)
		assertEquals("No longer supported", defaultValue.value)
	}

	// Example № 92, verbatim: `DirectiveLocations` admits an optional leading `|`. Nothing else pins it, and
	// `parseDirectiveLocations` is a single `expectOptionalToken(TokenKind.PIPE)` a refactor could drop silently.
	// https://spec.graphql.org/draft/#sec-Type-System.Directives
	// https://spec.graphql.org/draft/#DirectiveLocations
	// https://spec.graphql.org/draft/#sec-Type-System.Directives.Custom-Directives
	@Test
	fun testDirectiveLocationsAcceptAnOptionalLeadingPipe() {
		val result = GSchema.parse("type Query { a: Int } directive @example on\n | FIELD\n | FRAGMENT_SPREAD\n | INLINE_FRAGMENT")

		assertEquals(actual = result.errors, expected = emptyList())

		val definition = assertNotNull(result.valueOrThrow().directiveDefinition("example"))

		assertEquals(
			actual = definition.locations,
			expected = setOf(GDirectiveLocation.FIELD, GDirectiveLocation.FRAGMENT_SPREAD, GDirectiveLocation.INLINE_FRAGMENT),
		)
	}

	// The whole `DirectiveLocation` enumeration in one `on` clause, spelled out literally so the test fails if the
	// specification's list and `GDirectiveLocation` ever diverge in either direction.
	// https://spec.graphql.org/draft/#sec-Type-System.Directives
	// https://spec.graphql.org/draft/#DirectiveLocation
	// https://spec.graphql.org/draft/#ExecutableDirectiveLocation
	// https://spec.graphql.org/draft/#TypeSystemDirectiveLocation
	@Test
	fun testEveryDirectiveLocationOfTheSpecificationIsAccepted() {
		val schema = GSchema.parse(
			"type Query { a: Int } directive @every on QUERY | MUTATION | SUBSCRIPTION | FIELD | FRAGMENT_DEFINITION | " +
				"FRAGMENT_SPREAD | INLINE_FRAGMENT | VARIABLE_DEFINITION | SCHEMA | SCALAR | OBJECT | FIELD_DEFINITION | " +
				"ARGUMENT_DEFINITION | INTERFACE | UNION | ENUM | ENUM_VALUE | INPUT_OBJECT | INPUT_FIELD_DEFINITION | " +
				"DIRECTIVE_DEFINITION",
		).valueWithoutErrorsOrThrow()

		val definition = assertNotNull(schema.directiveDefinition("every"))

		assertEquals(actual = definition.locations, expected = GDirectiveLocation.entries.toSet())
		assertEquals(actual = schema.validate(), expected = emptyList())
	}

	// `DirectiveLocations` derives neither the empty string, a trailing `|`, nor two consecutive `|`: the optional
	// leading pipe is singular and every pipe must be followed by a location name. graphql@17.0.2 rejects all three too.
	// https://spec.graphql.org/draft/#DirectiveLocations
	@Test
	fun testDirectiveLocationsRejectAnEmptyListATrailingPipeAndADoublePipe() {
		assertSyntaxError(
			content = "directive @a on",
			message = "Syntax Error: Expected Name, found <end of input>.",
			line = 1,
			column = 16,
		)
		assertSyntaxError(
			content = "directive @a on FIELD |",
			message = "Syntax Error: Expected Name, found <end of input>.",
			line = 1,
			column = 24,
		)
		assertSyntaxError(
			content = "directive @a on | | FIELD",
			message = """Syntax Error: Expected Name, found "|".""",
			line = 1,
			column = 19,
		)
	}

	// `DirectiveLocation` derives only the literal names of its two halves, so neither a differently-cased spelling nor
	// a name outside the specification is a location. `FRAGMENT_VARIABLE_DEFINITION` is deliberately in this list:
	// graphql@17.0.2 accepts it as an experimental fragment-arguments extension, but the draft's
	// `ExecutableDirectiveLocation` does not list it, so rejecting it is the conformant answer.
	// https://spec.graphql.org/draft/#DirectiveLocation
	@Test
	fun testDirectiveLocationRejectsNamesOutsideTheSpecification() {
		assertSyntaxError(
			content = "directive @a on field",
			message = "Syntax Error: 'field' is not a valid directive location. Valid values are: ARGUMENT_DEFINITION, " +
				"DIRECTIVE_DEFINITION, ENUM, ENUM_VALUE, FIELD, FIELD_DEFINITION, FRAGMENT_DEFINITION, FRAGMENT_SPREAD, " +
				"INLINE_FRAGMENT, INPUT_FIELD_DEFINITION, INPUT_OBJECT, INTERFACE, MUTATION, OBJECT, QUERY, SCALAR, " +
				"SCHEMA, SUBSCRIPTION, UNION, VARIABLE_DEFINITION",
			line = 1,
			column = 17,
		)
		assertSyntaxError(
			content = "directive @a on FRAGMENT_VARIABLE_DEFINITION",
			message = "Syntax Error: 'FRAGMENT_VARIABLE_DEFINITION' is not a valid directive location. Valid values are: " +
				"ARGUMENT_DEFINITION, DIRECTIVE_DEFINITION, ENUM, ENUM_VALUE, FIELD, FIELD_DEFINITION, FRAGMENT_DEFINITION, " +
				"FRAGMENT_SPREAD, INLINE_FRAGMENT, INPUT_FIELD_DEFINITION, INPUT_OBJECT, INTERFACE, MUTATION, OBJECT, QUERY, " +
				"SCALAR, SCHEMA, SUBSCRIPTION, UNION, VARIABLE_DEFINITION",
			line = 1,
			column = 17,
		)
	}
}
