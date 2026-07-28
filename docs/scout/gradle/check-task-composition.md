# `check` runs more than CLAUDE.md advertises — including a coverage gate

What `./gradlew check` actually verifies; matters because CLAUDE.md lists only tests, ktlint and detekt, so two other gates fail the build with no warning that they exist.

Two extra verifications are bound to `check` in the root `build.gradle.kts`, both by lazy name matching (`tasks.matching { it.name == "check" }`) rather than by `tasks.named`. The comments at both sites give the reason: `check` is contributed by the Kotlin plugin *after* those blocks run, so it cannot be resolved eagerly. Copy that idiom for any further gate:

- **`checkApiDumpExcludesInternalApi`**, the custom task guarding the committed API dumps — see binary-compatibility-validator.md.
- **`koverVerify`**, applied to the three modules but deliberately not to the root project (whose only source is `Dummy.kt`). Kover does not wire its own verification into `check`, hence the explicit dependency.

**The coverage floors are a ratchet, and the value is measured, never chosen.** `minimumLineCoveragePercentByModule` in the root build script holds one line-coverage minimum per module. Deleting a test or adding an unreachable guard can therefore fail `check` on code that compiles and passes. To move a floor, read the real number off `./gradlew :<module>:koverLog` — the comment above the map says so explicitly. The floors differ widely between the three modules, and a lower one is not a statement about a module's quality; do not compare them or "level them up".

**`koverLog` cannot tell you *which* lines are missing** — only the percentage. Attributing a floor to specific uncovered code needs `koverXmlReport`, which is why the comment on execution's floor says to re-measure before restating what it lists rather than trusting the list itself.

Related: fluid-gradle-plugin.md, binary-compatibility-validator.md, plugin-resolution.md.
