# Schema validation: where it lives, and why touching it breaks execution fixtures

How a `GSchema` is checked against the specification's type-system rules, and the cross-module blast radius of changing one of those rules.

The rules are spread over the `SchemaValidation*.kt` files in `modules/language/sources/model/` — names, fields, interfaces, members, member uniqueness, directives, input-object cycles — driven by the single internal `validateSchema` entry point in `SchemaValidation.kt`. The public surface is `GSchema.validate()` and `GSchema.assertValid()` in that same file, and the result is memoized: `GSchema.validationErrors` is a `by lazy`, so only the first call pays and there is nothing to invalidate.

**Do not guess which problems are validated versus refused outright.** A structural problem — duplicate or reserved type name, a type reference naming no definition, an `extend` with nothing to extend, two directive definitions of one name, a second `schema { … }` — makes the `GSchema` factory *throw*, so no such schema exists to validate. `validateStructure` (`SchemaStructure.kt`) is the authoritative enumeration; it collects all of them in one document-order pass, so the throw reports every problem rather than the first. The `GSchema.validate` documentation enumerates the split and the one upstream rule deliberately deferred to document validation; read it rather than re-deriving it.

**Every request re-asserts, so a schema rule change breaks execution fixtures.** `DefaultExecutor.execute(document = …)` calls `schema.assertValid()`, and does so *outside* its `catch` on purpose — a broken schema is not something a client can cause, so it escapes as a thrown `GErrorException` rather than becoming a response error. Consequence: tightening or adding a schema rule fails execution tests whose fixture schemas were merely *executable*, not *valid* — an unimplemented interface field, a type with no members. Budget for that fallout when touching these rules.

A rule must not read a type's members directly — duplicate-member-declarations.md.

Related: gschema-quirks.md, type-system-extension-merging.md, ../execution/validation-entry-points.md.
