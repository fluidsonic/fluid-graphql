# The pinned specification index

`SpecIndex.tsv` is the element index of the GraphQL specification's Working Draft, pinned as a committed
fixture. `SpecCoverageTest` reads it and nothing else: **the build never fetches the specification.**

## What an "element" is

Every addressable, normative unit of the draft, in three kinds:

| kind | extracted from | count |
|---|---|---|
| `section` | `<section id="sec-…">` — numbered sections and their `class="subsec"` subsections | 347 |
| `algorithm` | `<div class="spec-algo" id="…()">` | 39 |
| `production` | `<div class="spec-production" id="…">` — the grammar of §2 and §3 | 122 |

508 elements in total, of which 454 are in scope.

Appendix C restates every §2 and §3 production verbatim under the *same* `id`, so those repeats collapse into
the canonical §2/§3 rows rather than appearing twice; the same holds for Appendix B's notation examples. This
is why the raw draft yields 238 `spec-production` divs but only 122 distinct production anchors.

## Columns

`kind`, `anchor`, `chapter`, `secid`, `title`, `exclusion-reason` — tab-separated, `#` lines are comments.

`chapter` is `2`…`7` for the numbered sections, `A`…`E` for the appendices, and `intro` for the preamble.
`secid` is the draft's own generated section number (`7.1.6`), present only on numbered sections; it is
recorded for human orientation and is **not** citable — the draft generates it from heading depth, so
inserting one heading renumbers everything after it.

`exclusion-reason` is empty for an in-scope element and otherwise states why the element is excluded. An
exclusion is a recorded decision, never a silence: `SpecCoverageTest` fails if any excluded row has an empty
reason.

## What is excluded, and why

| what | elements | reason |
|---|---|---|
| Preamble, §1 Overview, Appendix A, Appendix B, Appendix E | 1 + 1 + 3 + 26 + 3 | Prose, conformance boilerplate, notation and licensing — nothing for an implementation to do. Appendix B's 26 elements include its 11 notation-example productions and `Fibonacci()`, the draft's own worked example. |
| Appendix C, Grammar Summary | 6 | Restates the §2 and §3 productions, which are covered directly. Only its six section headings remain distinct; its productions deduplicate away. |
| Subscription *execution* | 14 | Out of scope by decision: the `sec-Subscription.*`, `sec-Source-Stream` and `sec-Unsubscribe` subtree and the seven subscription algorithms. Subscription **validation** stays in scope — `sec-Single-Root-Field` and `SubscriptionRootFieldExclusivityRule` are implemented and verified. |

## Refreshing

1. Fetch a fresh copy of the draft:
   ```
   curl -sS -o draft.html https://spec.graphql.org/draft/
   ```
2. Note the revision the draft was built from — its `last-modified` header matches a commit on
   `graphql/graphql-spec@main`:
   ```
   curl -sSI https://spec.graphql.org/draft/ | grep -i last-modified
   curl -sS 'https://api.github.com/repos/graphql/graphql-spec/commits?sha=main&per_page=1'
   ```
   Update the `revision` and `fetched` lines at the top of `spec-index.mjs`.
3. Regenerate, from this directory:
   ```
   node spec-index.mjs draft.html > SpecIndex.tsv
   ```
4. Run `./gradlew :fluid-graphql-execution:jvmTest --tests '*SpecCoverageTest*' --rerun`. It will name every
   element the draft added — each needs a citation at its implementing site — and every citation that now
   points at an anchor the draft renamed or removed. Renames are silent in a browser (some survive only as a
   legacy `<a name>` alias) which is exactly why the gate exists; see `docs/scout/spec/spec-citations.md`.
