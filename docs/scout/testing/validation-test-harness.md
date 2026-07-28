# assertValidationRule harness: dual trimming and single-rule isolation

Contracts of the validation test helpers in `modules/execution/tests/utility/Assertions.kt`; getting any of them wrong produces confusing failures.

**Dual whitespace convention in one call.** `document`/`schema` strings are processed with `trimMargin()` (they MUST use `|` line prefixes); expected `errors` strings are compared after `trimIndent()` (they MUST NOT use `|`). Mixing the styles silently changes the effective source text and shifts every line and column in the expected errors. Note `assertExecution` (`modules/execution/tests/utility/ExecutionAssertions.kt`) passes documents verbatim — callers trim themselves.

**One rule, through the public entry point.** The helper now calls `document.validate(schema, rules = listOf(rule), maxErrors = Int.MAX_VALUE)`, so a rule the shared traversal fails to dispatch to can no longer pass its own tests — that hole used to exist and is what the pipeline tests were built for (validator-pipeline-coverage.md). The uncapped `maxErrors` is load-bearing: a rule's expectations are pinned in full, and the default cap would silently truncate a large fixture at 101 errors rather than fail (../execution/validation-error-limit.md).

Only the rule under test runs, so fixtures are deliberately invalid under *other* rules — queries selecting nonexistent fields, SDL inside executable documents. Do not "fix" them. When `schema` is omitted it defaults to `GSchema(document)`, which some tests use to validate schema SDL against itself.

**The `<document>` label lies.** Secondary locations pointing into the schema SDL render with the same `<document>:line:column` label as query locations; only the excerpt's text identifies which source a block indexes.

Related: expected-error-fixtures.md, test-packages-and-helpers.md, validator-pipeline-coverage.md.
