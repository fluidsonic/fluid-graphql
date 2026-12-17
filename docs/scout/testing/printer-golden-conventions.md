# Printer formatting rules locked by golden-string tests

Undocumented formatting contracts any new golden-string test must reproduce exactly; recovered only by diffing inputs against expected strings.

**First establish which printer the test exercises.** `schema.toString()` and `modules/language/tests/spec/SchemaPrinterTests.kt` go through `SchemaPrinter`; `GDocument.toString()`, `Printer.print(...)` and `PrinterTests.kt` go through `Printer`. They format differently on purpose (../language/schema-printing.md), so a rule learnt from one does not transfer. The DSL suites `modules/dsl/tests/SchemaTests.kt` and `SchemaBuilderTests.kt` assert `schema.toString()` and therefore pin `SchemaPrinter` — which is why their expectations spell descriptions as block strings via a local `tripleQuote` constant, and why applied directives are absent from them.

Contracts that hold for `Printer`:

- `GDocument.toString()` output ends with a trailing newline; schema `toString()` output does not — an invisible difference that produces baffling failures.
- Definitions in a printed document are separated by TWO blank lines; type definitions in a printed schema by one.
- An enum where any value has a description prints blank lines between ALL its values; directives alone do NOT trigger this (`writeEnumValueDefinitions` in `modules/language/sources/printing/Printer.kt` checks descriptions only). `SchemaPrinter` never does this.
- Object values in documents print multiline, one field per line, with a comma ending every line except the last; list values print inline.
- Field arguments carrying descriptions print multiline with the description above the argument. More than three arguments also forces the multiline form even without descriptions (`writeArgumentDefinitions` in `Printer.kt`) — `SchemaPrinter` wraps only for descriptions.
- A field whose description is present — or whose immediate neighbour on either side has one — gets a blank line before it, so one described field spaces out its neighbours too (`writeFieldDefinitions` in `Printer.kt`). `SchemaPrinter` does not do this.
- A block-string description emits its closing `"""` and nothing more; the newline after it belongs to each of the 14 description call sites. `writeNode(value: GStringValue)` must not add one, because the same function prints a block string in argument *value* position, where a newline would be wrong.
- The separating space before a braced block belongs inside the block writer, after its emptiness guard — `writeFieldDefinitions`, `writeInputObjectTypeArguments` and `writeEnumValueDefinitions` all do this. A caller that writes the space itself leaves trailing whitespace whenever the block is absent (`enum Foo @d ` was exactly that bug).

**A round-trip test cannot catch a spacing defect.** `PrinterTests.testRoundtripKitchenSinkSchema` parses, prints, re-parses and compares with `equalsNode` — GraphQL ignores whitespace *between* tokens, so `schema  @onSchema` round-trips green. Every whitespace fix needs an exact-string assertion next to it.

Related: ../language/printer-lossiness.md, ../language/schema-printing.md.
