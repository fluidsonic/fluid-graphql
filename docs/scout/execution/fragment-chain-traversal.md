# Never follow a fragment spread by recursing — the parser does not bound chain length

The one hard constraint on any validation walk that expands fragment spreads; matters when writing or refactoring a rule that resolves fields or variables through fragments.

Selection-set nesting is bounded by the recursive-descent parser (../language/nesting-depth-limits.md), so it is tempting to treat a spread as just more nesting. It is not: N fragments each spreading the next have a **parse nesting of 1**, so `GDocument.parse` accepts a chain of any length and a walk that recursed once per spread was bounded by the thread stack alone. The failure was not a reported error at all — a `StackOverflowError` is an `Error`, so it escaped `GDocument.validate` past its error collector and past any `catch (e: Exception)` around the call, turning a function documented to *return* violations into one that killed the request.

Every spread-following walk therefore drains an explicit work list. Grep for `ArrayDeque` in `modules/execution/sources/validation/rules/` to see the shape; `collectVariableRefs` (`VariableRefCollector.kt`) carries the reasoning in a comment. Follow the established shape: children pushed **reversed** onto a last-in-first-out deque, which reproduces the visiting order the recursion had — a plain queue would silently reorder reported errors.

`ValidatorFragmentChainDepthTest` isolates one rule per test on purpose, with a different chain length per rule — `SelectionUnambiguityRule` is quadratic in chain length, so it cannot be driven as deep. Do not "simplify" it into one shared document.

The README's divergence register holds the measured upstream comparison. Related: validation-rule-authoring.md, validation-rule-quirks.md.
