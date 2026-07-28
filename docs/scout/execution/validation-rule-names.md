# Finding validation rules: naming scheme and wrong spec-URL comments

How to locate the rule that implements a given specification section; matters because the names defeat the obvious search strategy.

**Names follow a constraint-noun scheme, not graphql-js names:** `…ExistenceRule`, `…ExclusivityRule`, `…ValidityRule`, `…PossibilityRule`, `…UnambiguityRule`, `…RequirementRule`, `…UsageRule`, `…ExecutabilityRule`. Examples: UniqueOperationNames → `OperationDefinitionNameExclusivityRule`; OverlappingFieldsCanBeMerged → `SelectionUnambiguityRule`; NoUnusedFragments → `FragmentDefinitionUsageRule`; KnownArgumentNames → `ArgumentExistenceRule`. Five keep graphql-js-style names — `AllVariableUsesDefinedRule`, `AllVariablesUsedRule`, `VariablesInAllowedPositionRule`, `MaxIntrospectionDepthRule`, `NoSchemaIntrospectionCustomRule` — plus `FragmentCycleDetectionRule`, matching neither scheme. Searching for a graphql-js rule name otherwise finds nothing.

**The registry, not the rules directory, is the authority on what runs.** `GValidationRule.specified` (`modules/execution/sources/validation/GValidationRule.kt`) is the default set; a rule file absent from it does not run under `GDocument.validate(schema)`. `modules/execution/sources/validation/rules/custom/` holds the rules deliberately *outside* that set, mirroring graphql-js keeping `NoSchemaIntrospectionCustomRule` out of `specifiedRules` — a new opt-in rule belongs there and must be exposed as a `GValidationRule.Companion` property, not added to `specified`.

**Start from the companion, not from the rule files.** `GValidationRule.Companion` carries a named handle per rule, each stating in one line what the rule rejects plus — for every rule the specification actually demands — the anchor it implements. That list is the working index from behaviour to class name.

**The rule files' own spec-URL header comments are not.** They have all been normalized onto `https://spec.graphql.org/draft/#…`, but the copy-paste errors survived the normalization: five rules head with `#sec-Fragment-Name-Uniqueness` while implementing cycle detection, fragment usage, fragment type-condition existence, variable-definition uniqueness and variable-type validity, and several rules carry no link at all. The companion's anchor for each of those five is the correct one, so where the two disagree, trust the companion — and never propagate a file header into a new rule.

Related: validation-rule-authoring.md, validation-rule-quirks.md, ../spec/spec-citations.md.
