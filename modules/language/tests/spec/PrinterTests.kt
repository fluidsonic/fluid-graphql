package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GNode
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GStringValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

// Printer (roundtrip and output). The printer is the inverse of the `Document` production and of the value
// productions below it, so those are what its goldens pin.
// https://spec.graphql.org/draft/#Document
// https://spec.graphql.org/draft/#sec-String-Value.Escape-Sequences
class PrinterTests {

	// Whitespace-exact throughout this file: GraphQL is whitespace-insensitive, so nothing but an exact comparison
	// can see indentation, separator blank lines or a trailing newline. Matches graphql@17.0.2: no trailing newline
	// after the document, and exactly one blank line between two definitions.
	@Test
	fun testPrintSimpleQuery() {
		val document = GDocument.parse("{ foo }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "{\n\tfoo\n}",
		)
	}

	@Test
	fun testPrintQueryWithArgs() {
		val document = GDocument.parse("{ foo(bar: 42) }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "{\n\tfoo(bar: 42)\n}",
		)
	}

	@Test
	fun testPrintFragment() {
		val document = GDocument.parse("{ ...F } fragment F on Query { field }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "{\n\t...F\n}\n\nfragment F on Query {\n\tfield\n}",
		)
	}

	@Test
	fun testPrintMutation() {
		val document = GDocument.parse("mutation M { field }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "mutation M {\n\tfield\n}",
		)
	}

	@Test
	fun testPrintSubscription() {
		val document = GDocument.parse("subscription S { field }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "subscription S {\n\tfield\n}",
		)
	}

	// A structural roundtrip rather than a field-by-field comparison: `equalsNode` compares the whole AST, so a
	// detail the printer drops cannot slip through a check of four hand-picked properties.
	@Test
	fun testRoundtripSimple() {
		val document = GDocument.parse("query MyQuery(\$x: Int = 5) { alias: field(arg: \"v\") @skip(if: false) { nested } }")
			.valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)
		val reparsedDocument = GDocument.parse(printed).valueWithoutErrorsOrThrow()

		assertTrue(
			reparsedDocument.equalsNode(document),
			"Re-parsing the printed document must yield a structurally equal AST.\nPrinted:\n$printed",
		)
	}

	@Test
	fun testPrintNullValue() {
		val document = GDocument.parse("{ f(a: null) }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "{\n\tf(a: null)\n}",
		)
	}

	@Test
	fun testPrintListValue() {
		val document = GDocument.parse("{ f(a: [1, 2, 3]) }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "{\n\tf(a: [1, 2, 3])\n}",
		)
	}

	@Test
	fun testPrintObjectValue() {
		val document = GDocument.parse("{ f(a: {key: 1}) }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "{\n\tf(a: {\n\t\tkey: 1\n\t})\n}",
		)
	}

	@Test
	fun testPrintBooleanTrue() {
		val document = GDocument.parse("{ f(a: true) }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "{\n\tf(a: true)\n}",
		)
	}

	@Test
	fun testPrintBooleanFalse() {
		val document = GDocument.parse("{ f(a: false) }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "{\n\tf(a: false)\n}",
		)
	}

	@Test
	fun testPrintNonNullType() {
		val document = GDocument.parse("query Q(\$x: String!) { f }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "query Q(\$x: String!) {\n\tf\n}",
		)
	}

	@Test
	fun testPrintListType() {
		val document = GDocument.parse("query Q(\$x: [String]) { f }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "query Q(\$x: [String]) {\n\tf\n}",
		)
	}

	@Test
	fun testPrintDirective() {
		val document = GDocument.parse("{ field @skip(if: false) }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "{\n\tfield @skip(if: false)\n}",
		)
	}

	@Test
	fun testPrintVariableDefinition() {
		val document = GDocument.parse("query Q(\$x: Int = 5) { f }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "query Q(\$x: Int = 5) {\n\tf\n}",
		)
	}

	@Test
	fun testToStringDelegatesToPrint() {
		val doc = GDocument.parse("{ foo }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(doc)
		val toStringResult = doc.toString()
		assertEquals(printed, toStringResult, "toString() should produce the same output as GNode.print()")
	}

	// https://spec.graphql.org/draft/#sec-Objects
	@Test
	fun testPrintObjectType_keepsDirectives() {
		val document = GDocument.parse("type AnnotatedObject @onObject(arg: \"value\") { field: Type }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertTrue(
			printed.contains("@onObject(arg: \"value\")"),
			"Printed object type definition must keep its directives, got:\n$printed",
		)
	}

	// https://spec.graphql.org/draft/#sec-Object-Extensions
	@Test
	fun testPrintObjectTypeExtension_keepsDirectives() {
		val document = GDocument.parse("extend type Foo @onType").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertTrue(
			printed.contains("@onType"),
			"Printed object type extension must keep its directives, got:\n$printed",
		)
	}

	// https://spec.graphql.org/draft/#sec-Union-Extensions
	@Test
	fun testPrintUnionTypeExtension_keepsExtendKeyword() {
		val document = GDocument.parse("extend union Feed = Photo | Video").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertTrue(
			printed.trimStart().startsWith("extend union "),
			"Printed union type extension must start with 'extend union ', got:\n$printed",
		)
	}

	// https://spec.graphql.org/draft/#sec-Type-System.Directives
	@Test
	fun testPrintDirectiveDefinition_keepsRepeatable() {
		val document = GDocument.parse("directive @myRepeatableDir(name: String!) repeatable on OBJECT | INTERFACE").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "directive @myRepeatableDir(name: String!) repeatable on OBJECT | INTERFACE",
			message = "Printed directive definition must keep the 'repeatable' keyword.",
		)
	}

	// https://spec.graphql.org/draft/#sec-Schema
	// Whitespace-exact on purpose: GraphQL is whitespace-insensitive, so a stray space survives a parse/print roundtrip.
	@Test
	fun testPrintSchemaDefinition_spacesDirectivesCorrectly() {
		val document = GDocument.parse("schema @onSchema { query: QueryType }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "schema @onSchema {\n\tquery: QueryType\n}",
			message = "Printed schema definition must have exactly one space around its directives.",
		)
	}

	// https://spec.graphql.org/draft/#sec-Schema-Extension
	@Test
	fun testPrintSchemaExtension_spacesDirectivesCorrectly() {
		val document = GDocument.parse("extend schema @onSchema").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "extend schema @onSchema",
			message = "Printed schema extension must have exactly one space before its directives.",
		)
	}

	// Whitespace-exact and byte-identical to graphql@17.0.2: an enum whose `EnumValuesDefinition` slot is empty prints
	// with no trailing separator, whether or not it carries directives.
	// https://spec.graphql.org/draft/#EnumTypeDefinition
	@Test
	fun testPrintEnumTypeDefinition_spacesDirectivesCorrectly() {
		assertEquals(
			actual = GNode.print(GDocument.parse("enum Foo @d").valueWithoutErrorsOrThrow()),
			expected = "enum Foo @d",
			message = "A valueless enum definition must not print a trailing separator after its directives.",
		)

		assertEquals(
			actual = GNode.print(GDocument.parse("enum Foo").valueWithoutErrorsOrThrow()),
			expected = "enum Foo",
			message = "A valueless enum definition must not print a trailing separator after its name.",
		)
	}

	// https://spec.graphql.org/draft/#EnumTypeExtension
	@Test
	fun testPrintEnumTypeExtension_spacesDirectivesCorrectly() {
		assertEquals(
			actual = GNode.print(GDocument.parse("extend enum Foo @d").valueWithoutErrorsOrThrow()),
			expected = "extend enum Foo @d",
			message = "A valueless enum extension must not print a trailing separator after its directives.",
		)
	}

	// Alternative 2 of `ObjectTypeDefinition` — no `FieldsDefinition` — must print as itself rather than as an illegal
	// `type Hello {}`. Byte-identical to graphql@17.0.2.
	// https://spec.graphql.org/draft/#ObjectTypeDefinition
	@Test
	fun testPrintObjectTypeWithoutFields_omitsBraces() {
		assertEquals(
			actual = GNode.print(GDocument.parse("type Hello").valueWithoutErrorsOrThrow()),
			expected = "type Hello",
		)
	}

	// The production's optional leading `&` is normalised away, matching graphql@17.0.2's
	// `type Foo implements A & B {…}`. Only the kitchen-sink roundtrip touches this today, and a roundtrip cannot see
	// whitespace.
	// https://spec.graphql.org/draft/#ImplementsInterfaces
	@Test
	fun testPrintImplementsInterfaces_dropsOptionalLeadingAmpersand() {
		val printed = GNode.print(GDocument.parse("type Foo implements & A & B { f: Int }").valueWithoutErrorsOrThrow())

		assertEquals(
			actual = printed,
			expected = "type Foo implements A & B {\n\tf: Int\n}",
		)
	}

	// The production's optional leading `|` is normalised away too: `union U = | A` prints as `union U = A` on both sides.
	// https://spec.graphql.org/draft/#UnionMemberTypes
	@Test
	fun testPrintUnionMemberTypes_dropsOptionalLeadingPipe() {
		assertEquals(
			actual = GNode.print(GDocument.parse("union U = | A | B").valueWithoutErrorsOrThrow()),
			expected = "union U = A | B",
		)
	}

	// A block-string description is followed by exactly one linebreak, never two. Each of the 14 description call sites
	// owns its own newline, so `writeNode(value: GStringValue)` must not add one — a rule that also governs a block
	// string used as an argument *value*, where a linebreak would be plain wrong. Exact strings because a roundtrip
	// cannot see the difference (docs/scout/testing/printer-golden-conventions.md).
	// https://spec.graphql.org/draft/#ScalarTypeDefinition
	// https://spec.graphql.org/draft/#ObjectTypeDefinition
	// https://spec.graphql.org/draft/#FieldDefinition
	// https://spec.graphql.org/draft/#InputValueDefinition
	@Test
	fun testPrintBlockStringDescription_emitsExactlyOneLinebreak() {
		assertEquals(
			actual = GNode.print(GDocument.parse("\"\"\"d\"\"\" scalar Foo").valueWithoutErrorsOrThrow()),
			expected = "\"\"\"d\"\"\"\nscalar Foo",
		)

		assertEquals(
			actual = GNode.print(GDocument.parse("\"\"\"d\"\"\" type Foo { f: Int }").valueWithoutErrorsOrThrow()),
			expected = "\"\"\"d\"\"\"\ntype Foo {\n\tf: Int\n}",
		)

		assertEquals(
			actual = GNode.print(GDocument.parse("type Foo { \"\"\"d\"\"\" f: Int }").valueWithoutErrorsOrThrow()),
			expected = "type Foo {\n\t\"\"\"d\"\"\"\n\tf: Int\n}",
		)

		assertEquals(
			actual = GNode.print(GDocument.parse("type Q { f(\"\"\"d\"\"\" a: Int): Int }").valueWithoutErrorsOrThrow()),
			expected = "type Q {\n\tf(\n\t\t\"\"\"d\"\"\"\n\t\ta: Int\n\t): Int\n}",
		)

		assertEquals(
			actual = GNode.print(GDocument.parse("{ foo(bar: \"\"\"x\"\"\") }").valueWithoutErrorsOrThrow()),
			expected = "{\n\tfoo(bar: \"\"\"x\"\"\")\n}",
			message = "A block string in value position must not print a linebreak of its own.",
		)
	}

	// https://spec.graphql.org/draft/#sec-Schema-Extension
	@Test
	fun testPrintSchemaExtension_spacesOperationTypeDefinitions() {
		val document = GDocument.parse("extend schema @onSchema { subscription: SubscriptionType }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)

		assertEquals(
			actual = printed,
			expected = "extend schema @onSchema {\n\tsubscription: SubscriptionType\n}",
			message = "Printed schema extension must separate its operation type definitions from what precedes them.",
		)
	}

	// Gate F: parse -> print -> parse must produce a structurally equal AST.
	@Test
	fun testRoundtripKitchenSinkSchema() {
		val document = GDocument.parse(kitchenSinkSchema.trimMargin()).valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)
		val reparsedDocument = GDocument.parse(printed).valueWithoutErrorsOrThrow()

		assertEquals(
			actual = reparsedDocument.definitions.size,
			expected = document.definitions.size,
			message = "Re-parsing the printed kitchen sink schema must yield the same number of definitions.\nPrinted:\n$printed",
		)

		document.definitions.forEachIndexed { index, definition ->
			val reparsedDefinition = reparsedDocument.definitions[index]

			assertTrue(
				reparsedDefinition.equalsNode(definition),
				"Definition #$index must survive a print/parse roundtrip.\nOriginal:\n$definition\nRoundtripped:\n$reparsedDefinition",
			)
		}

		assertTrue(
			reparsedDocument.equalsNode(document),
			"Re-parsing the printed kitchen sink schema must yield a structurally equal AST.\nPrinted:\n$printed",
		)
	}

	// https://spec.graphql.org/draft/#OperationDefinition
	@Test
	fun testPrintOperationWithDescription() {
		val document = GDocument.parse("\"the op\" query Q { field }").valueWithoutErrorsOrThrow()

		assertEquals(
			actual = GNode.print(document),
			expected = "\"the op\"\nquery Q {\n\tfield\n}",
		)
	}

	// Query shorthand is only available when every slot the long form carries is empty: a name, a variables
	// definition, a directive or a description each disqualify it, as does any operation type other than `query`.
	// Printing shorthand anyway would drop the occupied slot and yield a document that no longer re-parses.
	// https://spec.graphql.org/draft/#sec-Language.Operations.Query-Shorthand
	@Test
	fun testShorthandIsRefusedWheneverASlotIsOccupied() {
		assertTrue(
			GNode.print(GDocument.parse("query (\$x: Int) { f }").valueWithoutErrorsOrThrow()).startsWith("query ("),
			"A variables definition must force the long form.",
		)
		assertTrue(
			GNode.print(GDocument.parse("query @d { f }").valueWithoutErrorsOrThrow()).startsWith("query @d"),
			"A directive must force the long form.",
		)
		assertTrue(
			GNode.print(GDocument.parse("mutation { f }").valueWithoutErrorsOrThrow()).startsWith("mutation {"),
			"A non-query operation type must force the long form.",
		)
		assertTrue(
			GNode.print(GDocument.parse("\"d\" query { f }").valueWithoutErrorsOrThrow()).startsWith("\"d\"\nquery"),
			"A description must force the long form.",
		)
	}

	// -- StringValue escaping --
	//
	// Byte-identical to graphql@17.0.2: the `EscapedCharacter` table's named escapes, `\uXXXX` with upper-case hex for
	// every other C0 or C1 control, and everything else verbatim — `/` included, because `EscapedCharacter` permits
	// but never requires escaping it.
	// https://spec.graphql.org/draft/#sec-String-Value.Escape-Sequences

	@Test
	fun testStringValue_escapesNonPrintableControlCharacters() {
		assertEquals(actual = GNode.print(GStringValue("\u0000")), expected = "\"\\u0000\"")
		assertEquals(actual = GNode.print(GStringValue("\u0007")), expected = "\"\\u0007\"")
		assertEquals(actual = GNode.print(GStringValue("\u007F")), expected = "\"\\u007F\"")
		assertEquals(actual = GNode.print(GStringValue("\u0085")), expected = "\"\\u0085\"")
	}

	@Test
	fun testStringValue_usesNamedEscapesForTheEscapedCharacterTable() {
		assertEquals(actual = GNode.print(GStringValue("\u0008")), expected = "\"\\b\"")
		assertEquals(actual = GNode.print(GStringValue("\u000C")), expected = "\"\\f\"")
		assertEquals(actual = GNode.print(GStringValue("\u000A")), expected = "\"\\n\"")
		assertEquals(actual = GNode.print(GStringValue("\u000D")), expected = "\"\\r\"")
		assertEquals(actual = GNode.print(GStringValue("\u0009")), expected = "\"\\t\"")
		assertEquals(actual = GNode.print(GStringValue("\"")), expected = "\"\\\"\"")
		assertEquals(actual = GNode.print(GStringValue("\\")), expected = "\"\\\\\"")
		assertEquals(actual = GNode.print(GStringValue("/")), expected = "\"/\"")
	}

	@Test
	fun testStringValue_printedDocumentReparsesWhenValueHoldsAControlCharacter() {
		val document = GDocument.parse("{ f(x: \"a\\u0007b\") }").valueWithoutErrorsOrThrow()
		val printed = GNode.print(document)
		val reparsed = GDocument.parse(printed)

		assertTrue(reparsed.errors.isEmpty(), "Printing a control character must yield a re-parsable document, got:\n$printed")
		assertEquals(
			actual = (
				reparsed.valueWithoutErrorsOrThrow()
					.definitions.single()
					.let { it as GOperationDefinition }
					.selectionSet.selections.single()
					.let { it as GFieldSelection }
					.arguments.single()
					.value as GStringValue
				).value,
			expected = "a\u0007b",
		)
	}

	// A supplementary character is printed raw: the specification discourages the fixed-width surrogate-pair escape,
	// and graphql-js never emits it.
	// https://spec.graphql.org/draft/#sec-String-Value.Escape-Sequences
	@Test
	fun testStringValue_leavesSupplementaryCharacterUnescaped() {
		assertEquals(actual = GNode.print(GStringValue("\uD83D\uDCA9")), expected = "\"\uD83D\uDCA9\"")
	}
}
