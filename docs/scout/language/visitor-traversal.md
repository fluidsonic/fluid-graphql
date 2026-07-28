# A VisitorContext advances only under a contextualizing coordinator — otherwise it silently never moves

The one trap in the internal visitor framework (`modules/language/sources/visitors/`) that produces no error when you get it wrong; matters for every visitor typed on `VisitorContext`, which means every validation rule.

`VisitorContext.enter` and `leave` are internal and are called by the *coordinator*, never by a visitor. Exactly two places wire them up — `VisitCoordinator.defaultContextualized` (`DefaultVisitCoordinator.kt`) and `Iterable<Visitor>.parallelizeContextualized()` (`ParallelVisitor.kt`) — plus `Visitor.contextualize(context)` (`ContextInjectingVisitor.kt`), which nests a `defaultContextualized` traversal and aborts the outer one so the wrapper can be handed to `accept(visitor)` with no data argument. Hand a `Visitor<VisitorContext>` to plain `accept(visitor, data)` or to plain `parallelize()` and every `related…` property keeps its initial value for the whole traversal — no exception, no warning.

The failure mode is therefore silence, not a failure: a rule that early-returns on a null `related…` lookup simply reports nothing, and no assertion anywhere says why. `parallelize().contextualize()` is the specific composition to avoid — it typechecks and advances the context for the root node alone. `ValidatorCorpusTest` keeps a `contextDependentRuleMarkers` list precisely because that was verified to bite; its comment records the experiment.

Advancing the context is a coordinator's job because `Visit.visitChildren()` returns long before the subtree is traversed — on **both** paths, since both are iterative over an explicit frame stack. A wrapper visitor could not restore the context at the right moment. Same corollary for any visitor: post-subtree work belongs in `visit.afterChildren { … }`.

Related: nesting-depth-limits.md, ../execution/validation-rule-authoring.md.
