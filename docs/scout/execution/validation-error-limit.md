# The validation error limit is a stop, not a truncation

How `maxErrors` bounds document validation and what a capped result looks like; matters when a caller sees a suspiciously round error count, or writes a fixture that expects more than 101 errors.

The default is 100 (`Validator.defaultMaxErrors`, matching graphql-js), and it is now reachable: `GDocument.validate(schema, rules, maxErrors)` (`modules/execution/sources/extensions/GDocument.execution.kt`) sets it. The two shorter overloads and every validating `execute` overload use the default, so a request through `GExecutor` is still capped at 100.

Two consequences that surprise readers:

- **A capped result has `maxErrors + 1` entries.** `ValidationContext.collectingErrors` appends a terminal `GError` ("Too many validation errors, error limit reached. Validation aborted.") that carries no nodes and therefore no location block. With `maxErrors = 0` that terminal error is the *only* one reported.
- **It stops the traversal rather than truncating the list.** `ValidationContext.reportError` throws a file-private exception once the limit is reached, unwinding the shared traversal, so rules stop being invoked. `ValidatorErrorLimitTest` asserts the invocation count precisely to distinguish this from an `errors.take(maxErrors)` implementation. Deliberately not a `GErrorException`, since rules and `GSchema.validateValue` raise that for real failures.

The practical trap: a test that pins a rule's full output must pass an uncapped `maxErrors`, or a large fixture silently caps at 101 instead of failing. `assertValidationRule` passes `Int.MAX_VALUE` for exactly that reason — see its comment in `modules/execution/tests/utility/Assertions.kt` and ../testing/validation-test-harness.md.

Errors come out in document order interleaved across rules, so *which* errors survive the cap depends on position in the document, not on registration order.

Related: validation-entry-points.md, validation-rule-authoring.md.
