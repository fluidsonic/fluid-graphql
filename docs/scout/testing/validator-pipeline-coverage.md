# The pipeline-level validation tests, and what each one is actually for

Why `modules/execution/tests/validation/` holds whole-pipeline tests on top of the per-rule cases; matters before adding a rule or reorganising the shared traversal.

- **`ValidatorRuleCoverageTest`** — every rule must fire *through* `Validator`, both alone and alongside the whole set. `testEveryRegisteredRuleHasACase` fails when a rule in `GValidationRule.specified` has no `RuleCase`, and `testNoRuleIsCoveredTwice` fails on a duplicate, so **adding a rule means adding a fixture**. It identifies a rule by instantiating its visitor and reading `simpleName` (`ruleName()`), which is why a rule's visitor class name is effectively part of this test's contract.
- **`ValidatorCorpusTest`** — pins the exact message set the whole rule set produces through the public `GDocument.validate`. Messages are compared **sorted**, deliberately: firing order is expected to change when the traversal is reorganised, and a separate case pins document order on its own. Its `contextDependentRuleMarkers` list exists because a broken `VisitorContext` leaves rules *silent* rather than failing (../language/visitor-traversal.md); the file's comment records that `SelectionUnambiguityRule` is **not** a canary there, because it resolves types itself.
- **`ValidatorNestingDepthTest`** — a 1000-level nested selection must validate, pinning that the shared traversal is iterative rather than recursive per rule (../language/nesting-depth-limits.md).
- **`ValidatorFragmentChainDepthTest`** — the *other* depth axis, unbounded by the parser: a long chain of fragments each spreading the next, one test per spread-following rule and a different length per rule (../execution/fragment-chain-traversal.md).
- **`GValidationRuleHandleTest`** — `specified` and the named companion handles must be the same set by identity, and `specified` must reject in-place mutation. Its `handles` list is by hand, so **adding a rule means editing it too**.

The per-rule harness now also goes through the public entry point, so it no longer leaves the "rule never dispatched" hole these tests were originally built to close (validation-test-harness.md) — but they remain the only coverage of rules interacting.

Related: ../execution/validation-rule-authoring.md, ../execution/validation-error-limit.md.
