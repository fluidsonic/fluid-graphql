# A member declared twice: the *last* one wins, and the public accessors disagree

Which declaration survives when a type names a field, argument, input field or enum value twice — `type Foo { a: String a: Int }`; matters for any schema validation rule and for anything that resolves a member by name.

graphql-js resolves such a declaration into a map keyed by name, so the **later** member replaces the earlier one, keeps the earlier one's position, and is the only one ever validated. `modules/language/sources/model/SchemaMemberShadowing.kt` ports that as `lastOfEachName()` (the surviving list) and `lastNamed(name)` (one lookup), and every schema validation site reads members through them — fields, field arguments, input fields, directive-definition arguments and enum values.

**The public accessors do the opposite.** `GNode`'s `fieldDefinition(name)` and the `argumentDefinition(name)` overloads are `firstOrNull { it.name == name }`, so they answer the member a duplicate declaration shadows. Reading a type's members directly, or through those accessors, inside validation therefore reports a problem upstream sees nothing of and misses one it does — with no test failure unless a fixture happens to declare a duplicate.

That the name is declared twice at all is a separate error, raised by `validateMemberNameUniqueness`, which deliberately reads the declarations as written.

Related: schema-validation.md, type-system-extension-merging.md.
