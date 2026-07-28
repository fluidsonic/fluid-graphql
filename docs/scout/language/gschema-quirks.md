# GSchema value validation quirks

Silent failure modes in the public `GSchema.validateValue` and in directive modelling; matters when a value that should have been rejected sails through.

**`validateValue` can "pass" without checking anything.** It delegates to `collectValueErrors` (`modules/language/sources/model/SchemaValueValidation.kt`), which returns `null` — flattened to an empty error list by the public wrapper — when the value is a `GVariableRef` and when the type reference resolves to nothing. That `null`-versus-empty-list distinction is the whole signal, and `validateValue` throws it away: a typo'd type name in an SDL argument definition silently disables value validation for that position, indistinguishably from a clean pass. Output composite types always pass. Per single-value list coercion, a non-list scalar validates against a list type.

**Scalar literals are validated by coercing them.** `reportRejectedScalarLiteral` runs the scalar's own coercion and reports whatever bare message it raises, so a validation message carries the scalar's wording, not the schema's, and the raised `GError` is kept whole (extensions included) with only a location added. Every literal kind is listed explicitly in the `GScalarType` branch rather than defaulted, so a new kind must be decided on there. An executor that lets a coercer be attached to a type must call the `@InternalGraphqlApi` `validateValueForExecution` (`GSchema.kt`) and pass its own override lookup, or validation accepts literals that execution then rejects.

**The `@oneOf` check here is one of five enforcement sites**, deliberately duplicated because syntactic counting cannot see variable values, and its wording is shared from `modules/language/sources/GLanguage.kt` — read ../execution/oneof-enforcement.md before changing either.

**`GDirectiveDefinition` drops unknown locations.** Its constructor resolves location names via `mapNotNullTo` against the `GDirectiveLocation` enum (`modules/language/sources/model/nodes/GNode.kt`); unrecognized names are silently omitted from `locations` while remaining in `locationNodes` — printed SDL and resolved semantics diverge with no error.

Related: schema-validation.md, type-system-extension-merging.md, nonstandard-spec-extensions.md, scalar-coercion.md, ../execution/oneof-enforcement.md.
