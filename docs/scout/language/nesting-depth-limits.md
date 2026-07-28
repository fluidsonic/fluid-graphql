# What gives way first on a deeply nested document: the parser, not validation

Where the pipeline's nesting ceiling actually sits; matters when a deeply nested document blows the stack and when adding a validation rule.

Both traversal paths are iterative over an explicit heap frame stack — `DefaultVisit.step` (`modules/language/sources/visitors/DefaultVisitCoordinator.kt`) and `ParallelVisit.step` (`ParallelVisitor.kt`). The single-visitor path was mutually recursive until the traversal rewrite, so an older note claiming only the parallel path is iterative is stale. Nesting therefore costs heap, and the recursive-descent parser is the binding limit: a document deep enough to fail does so in `GDocument.parse`, before any rule runs. Do not go looking inside validation first.

Deliberate recursion survives in a handful of hand-written walks, most carrying the comment `Deliberately recursive` — **grep for `recursive` to enumerate them**, rather than trusting a list here; not every one uses that exact phrase. Only two scale with *document* nesting: the `findConflict`/`findConflictsBetweenSubSelectionSets` mutual recursion in `SelectionUnambiguityRule`, which needs a duplicated response name at every level and so is exponential in depth, and `collectValueErrors` (`modules/language/sources/model/SchemaValueValidation.kt`, one frame per level of list or input-object literal). The rest walk the schema's type graph and are bounded by the schema, not the request.

**Nesting is only one of the two axes**, and the parser bounds the other one not at all — see ../execution/fragment-chain-traversal.md before writing any walk that follows a fragment spread.

A new rule that walks selection sets itself lowers the nesting ceiling again; prefer the shared traversal's per-node hooks. `ValidatorNestingDepthTest` (`modules/execution/tests/validation/`) pins 1000 parsed levels; `VisitNestingDepthTest` (`modules/language/tests/visitors/`) pins 100,000 and *builds* the tree rather than parsing it, so that it measures the traversal and not the parser. Its header records the parser's own measured ceiling.

Concrete depths are heap- and stack-size dependent, so treat only the *ordering* as durable.

Related: parser-input-limits.md, visitor-traversal.md, ../execution/validation-rule-authoring.md.
