# Conventions for writing a document validation rule

Unstated contracts every rule in `modules/execution/sources/validation/rules/` follows, on top of what the `GValidationRule` and `GValidationVisitor` documentation already states; matters when adding or modifying a rule.

**Built-in rules do not use the public shape.** A shipped rule is an `internal class X(context: GValidationContext) : ValidationRule(context)` (`modules/execution/sources/validation/ValidationRule.kt` — that base supplies nothing but the `context` property). An externally contributed rule extends `GValidationVisitor` directly instead. There is no longer a singleton/factory distinction: a visitor is created per validation either way, so state in a rule is safe by construction.

**Shipping one means editing four places, two of them tests.** Declare a named `GValidationRule(::X)` handle on `GValidationRule.Companion`, list *that handle* in `specified`, add it to the hand-maintained `handles` list in `GValidationRuleHandleTest`, and add a `RuleCase` to `ValidatorRuleCoverageTest`; skipping either test fails `check` (../testing/validator-pipeline-coverage.md). Never construct the rule inline inside `specified` — callers select and drop rules by handle identity, so there must be exactly one instance. `specified` is genuinely not a `MutableList` and must stay that way: the default validator holds that same instance.

**Granularity convention, which nothing enforces:** a uniqueness or exclusivity violation produces one `GError` listing *every* occurrence — including the first — as location blocks, while independent violations each produce their own `GError`. Copy the shape of a neighbouring `…ExclusivityRule` rather than inventing one.

**Introspection meta-fields resolve only because the context injects them.** `ValidationContext` passes `schema::fieldDefinition` — the execution module's extension in `modules/execution/sources/extensions/GSchema.execution.kt` — into `VisitorContext`, whose own default only consults the parent type. Without it, `__typename`, `__schema` and `__type` selections would be reported as nonexistent fields.

A rule that resolves anything through fragment spreads has one further hard constraint — fragment-chain-traversal.md.

Related: validation-rule-names.md, validation-rule-quirks.md, selection-unambiguity-rule.md, ../language/visitor-traversal.md.
