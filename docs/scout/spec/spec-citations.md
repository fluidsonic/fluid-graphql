# Citing the specification: draft anchors only, and anchors get renamed

How to reference the GraphQL specification in comments and test headers; a wrong reference here rots invisibly and is expensive to re-verify.

**The tree is uniform now**: every citation in sources and tests is `https://spec.graphql.org/draft/#sec-<Slug>` or `#<Algorithm>()`. No `§`-style section numbers and no `June2018`, `October2021` or `graphql.github.io` URLs remain. The anchor form is the only citable one because the specification's source carries no literal section numbers — they are generated from heading depth, so inserting a single heading renumbers everything after it.

**The draft renames anchors, and a renamed one fails quietly.** Some old identifiers survive only as a legacy `<a name>` alias, which still scrolls correctly in a browser while no longer being the canonical `id`; others vanish outright and simply scroll nowhere. Both give no signal. Verified against the draft: `sec-Handling-Field-Errors` is now an alias for `sec-Handling-Execution-Errors` (the draft renamed "field error" to "execution error" throughout, so repository prose still saying "field error" means the same thing), while `sec-Type-Kinds` → `sec-The-__Type-Type`, `sec-Type-System.List` → `sec-List` and `sec-Field-Selections-on-Objects-Interfaces-and-Unions-Types` → `sec-Field-Selections` are gone entirely. Algorithm anchors move too: `ExecuteSelectionSet()` split into `CollectFields()` and `ExecuteCollectedFields()`, and `MergeSelectionSets()` became `CollectSubfields()`.

So resolve a new or suspect anchor against the draft's current `id` attributes rather than trusting that the URL loads, and copy it from the specification rather than from a neighbouring comment — several validation rules head with an anchor for a section they do not implement (../execution/validation-rule-names.md).

Related: graphql-js-parity.md.
