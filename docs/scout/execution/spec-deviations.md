# Executor conformance: what was already fixed, and what only looks like a deviation

How to read the executor against the specification without filing a defect that is not one; matters when embedding the executor or writing tests.

**Start from the README's "Deliberate Divergences from graphql-js" table**, not from here. That table is the authority and is kept exhaustive, and each row pairs the divergence with its recorded rationale. The three sections below hold only what it does not cover.

## Deviations the register does not list

- **Custom scalars without coercers are identity pass-throughs** for arbitrary Kotlin values — no validation, and no rejection at schema build.
- The `ID`-out-of-`Long`-range refusal (a register row) is pinned by `coerceOutputValue_idRejectsIntegralNumbersBeyondLongRange` in `modules/language/tests/model/BuiltinScalarCoercionTests.kt` — the fixture to update if that decision is ever revisited.

## Fixed — do not re-derive them from an old note

- A non-list value for a list-typed field is now an **execution error** ("Expected Iterable, but did not find one for field …"), not a silent pass-through. `listElementsOrNull` in `DefaultFieldSelectionExecutor` accepts `Iterable`, `Sequence`, `Array` and every primitive array type — the unsigned ones need no arm of their own, since `UIntArray` and its siblings implement `Collection`. A `String` is rejected, matching upstream.
- An omitted nullable argument is now **absent** from the coerced map rather than rejected (variable-coercion.md).
- A `String` resolved for an `Int` or `Float` field is now parsed with JavaScript `Number(string)` semantics rather than passed through — see `jsNumber` in `modules/language/sources/utility/JsNumber.kt` and the matrix in `modules/execution/tests/conversion/OutputCoercionMatrixTests.kt`.

## Conforming — do NOT read these as deviations

- **Field-error null bubbling works as specified** for both channels — a `GErrorException` and a non-null field resolving to `null` both propagate through `nullifyErrors`, which `DefaultFieldSelectionExecutor.complete` applies to its accumulated errors (pinned by `modules/execution/tests/execution/NullPropagationTests.kt`).
- **Argument/input-value deprecation IS implemented** — do not trust the test name `testInputValueIsDeprecatedNotImplemented` (`modules/execution/tests/spec/introspection/InputValueIntrospectionTests.kt`); it is a leftover from before `WithOptionalDeprecation` was added to `GArgumentDefinition` and `__InputValue.isDeprecated`/`deprecationReason` to introspection.

Related: error-classification.md, response-shape.md.
