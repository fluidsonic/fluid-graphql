# Only the documentSource execute() overloads validate — the GDocument one skips silently

Which entry point validates, and what an unvalidated document does instead of erroring; matters for every comparison of executor behaviour and for reading test fixtures.

`modules/execution/sources/execution/GExecutor.kt` declares three `execute` overloads with deliberately different contracts, implemented in `modules/execution/sources/execution/DefaultExecutor.kt`:

- the two `documentSource` overloads parse, then `document.validate(schema)`, and abort without executing if that reports anything (mirrors `graphql()` in graphql-js),
- `execute(document: GDocument)` never validates (mirrors `execute()` in graphql-js).

So the *same* document answers differently depending on the overload — the `documentSource` path returns request errors and `serializeResult` omits the `"data"` key entirely, while the `GDocument` path returns `{"data": {}}`. Pinned by `ValidationContractTests`; a comparison that mixes the two produces contradictory conclusions.

**Schema validation splits the same way, with a different failure mode.** Both paths check the schema on every request, but the `documentSource` path turns schema errors into request errors in the result while the `GDocument` path lets them escape as a thrown `GErrorException` — see ../language/schema-validation.md.

An unvalidated document does not error for what validation would have caught: an unknown field, a spread of an undefined fragment, and an unresolvable type condition are all **skipped**, leaving the response key absent rather than present-and-null. Two mechanisms do it: an unknown field selection yields the shared `NoValue` sentinel (`modules/execution/sources/utility/NoValue.kt`) from `DefaultFieldSelectionExecutor.executeField`, which `isAbsent` filters out of the result map, while the fragment cases return early during `collectFieldSelections` in `DefaultSelectionSetExecutor`. Pinned by `modules/execution/tests/execution/SkippedSelectionTests.kt`.

`GDocument.validate(schema)` (`modules/execution/sources/extensions/GDocument.execution.kt`) flags every error it returns as `isRequestError` and caps the result at 101 errors; the overload taking `maxErrors` lifts the cap, but no `execute` overload passes it — see validation-error-limit.md.

Related: error-classification.md, error-channels.md, validation-error-limit.md, ../language/schema-validation.md, ../spec/graphql-js-parity.md.
