# binary-compatibility-validator: committed API dumps that exclude @InternalGraphqlApi

version: 0.18.1 (as of this pass); how the published API surface is frozen, and the one annotation habit it forces on every new nested class.

Wired in the root `build.gradle.kts`: pulled in through a `buildscript` block with `mavenCentral()` and then `apply(plugin = "binary-compatibility-validator")`. It is not in the `plugins` block for any load-bearing reason — the Gradle Plugin Portal does publish a marker for it, and the comment there says so. See plugin-resolution.md.

The committed dumps are `api/fluid-graphql.api` plus `modules/*/api/*.api`; the umbrella one is empty by design (its only source is `Dummy.kt`). Changing any public declaration fails `check` until `./gradlew apiDump` is re-run and the dump is committed.

The configured `nonPublicMarkers += "io.fluidsonic.graphql.InternalGraphqlApi"` keeps opt-in-only declarations out of the dump — **but it matches per class file and does not propagate from an outer class to its nested classes.** Marking `Visitor` alone therefore leaks `Visitor$Typed`, `Visitor$Hierarchical`, `Visitor$Companion` and friends into the dump. That is why `modules/language/sources/visitors/Visitor.kt` repeats `@InternalGraphqlApi` on every nested class and companion even though Kotlin already requires the opt-in through the outer class. Replicate that when adding one. The custom `checkApiDumpExcludesInternalApi` task guards the regression: it discovers `@InternalGraphqlApi` declarations by regex rather than naming them and compares each dump entry on its *outermost* class segment, so a new internal type needs no task edit (check-task-composition.md).

`@Deprecated(level = HIDDEN)` members still appear in the dump, marked `synthetic` — they are not excluded.

**Moving a public top-level declaration to another file is a binary-compatibility break,** not a refactor: Kotlin names the JVM facade class after the file, so the dump gains and loses a `…Kt` entry (`GSchemaKt`, `SchemaValidationKt`, …). `apiCheck` catches it — but this repository splits large files often, so choose such a function's file deliberately.

Related: fluid-gradle-plugin.md, check-task-composition.md, plugin-resolution.md.
