package io.fluidsonic.graphql

/**
 * A check that a document must pass before it is executed, expressed as a factory for the visitor that performs it.
 *
 * Pass rules to `GDocument.validate(schema, rules)`. All rules of one validation share a single traversal of the
 * document, so adding a rule does not cost another walk, and the reported errors come out in document order rather
 * than grouped by rule.
 *
 * A rule is a factory rather than a visitor so that a visitor is never shared: [createVisitor] is called once per
 * validation, which makes it safe for a visitor to accumulate state across the nodes of the document it is walking —
 * and impossible for that state to leak into another document's validation, including a concurrent one. A rule itself
 * must therefore be stateless and safe to reuse and to share between threads.
 *
 * This governs **document** validation only. A schema is checked by an independent, non-extensible set of rules
 * reachable through `GSchema.validate()`; rules declared here never see it.
 *
 * The interface is a functional one, so a rule is usually written as `GValidationRule(::MyRule)` — applying the
 * interface to a reference to the visitor's constructor — or as `GValidationRule { context -> MyRule(context) }`.
 * Naming the interface is required: Kotlin converts a bare `::MyRule` only where the expected type is already known,
 * which it is not inside a `listOf(…)`.
 */
public fun interface GValidationRule {

	/**
	 * Creates the visitor that checks one document.
	 *
	 * Called exactly once per validation. The returned visitor reports violations through [context], which stays valid
	 * for as long as that validation runs.
	 */
	public fun createVisitor(context: GValidationContext): GValidationVisitor

	/**
	 * The rules this library ships, each reachable on its own.
	 *
	 * Every rule of [specified] also has a handle here, so a caller composes its own set by identity — the same way
	 * graphql-js exports each of its rules next to `specifiedRules`:
	 *
	 * ```
	 * document.validate(schema, GValidationRule.specified.filter { it != GValidationRule.maxIntrospectionDepth })
	 * ```
	 *
	 * Each handle is a single shared instance, so `==` and `!=` compare handles reliably. Which rule reports a given
	 * violation is not a stable contract: a later release may move a check between rules, split one rule in two or
	 * merge two into one. Dropping a rule therefore stops a *class* of errors being reported, not exactly one message.
	 */
	public companion object {

		// The five §5.8 variable rules — [allVariableUsesDefined], [allVariablesUsed],
		// [variableDefinitionNameExclusivity], [variableDefinitionTypeValidity] and [variablesInAllowedPosition] — are
		// what implement §5.8 Variables as a group; the section itself states no requirement beyond introducing them.
		// https://spec.graphql.org/draft/#sec-Validation.Variables
		/** Rejects a variable reference that the enclosing operation does not define. `#sec-All-Variable-Uses-Defined` */
		public val allVariableUsesDefined: GValidationRule = GValidationRule(::AllVariableUsesDefinedRule)

		/** Rejects a variable an operation defines but never references. `#sec-All-Variables-Used` */
		public val allVariablesUsed: GValidationRule = GValidationRule(::AllVariablesUsedRule)

		/** Rejects an anonymous operation in a document that holds more than one operation. `#sec-Lone-Anonymous-Operation` */
		public val anonymousOperationExclusivity: GValidationRule = GValidationRule(::AnonymousOperationExclusivityRule)

		/** Rejects an argument the field's or directive's definition does not declare. `#sec-Argument-Names` */
		public val argumentExistence: GValidationRule = GValidationRule(::ArgumentExistenceRule)

		/** Rejects a selection that omits an argument whose type is non-null and which has no default. `#sec-Required-Arguments` */
		public val argumentRequirement: GValidationRule = GValidationRule(::ArgumentRequirementRule)

		/** Rejects the same argument name given more than once at one location. `#sec-Argument-Uniqueness` */
		public val argumentUniqueness: GValidationRule = GValidationRule(::ArgumentUniquenessRule)

		// The three §5.7 directive rules — [directiveExclusivity], [directiveExistence] and
		// [directiveLocationValidity] — are what implement §5.7 Directives as a group; the section itself states no
		// requirement beyond introducing them.
		// https://spec.graphql.org/draft/#sec-Validation.Directives
		/** Rejects a non-repeatable directive used more than once at one location. `#sec-Directives-Are-Unique-per-Location` */
		public val directiveExclusivity: GValidationRule = GValidationRule(::DirectiveExclusivityRule)

		/** Rejects a directive the schema does not define. `#sec-Directives-Are-Defined` */
		public val directiveExistence: GValidationRule = GValidationRule(::DirectiveExistenceRule)

		/** Rejects a directive used at a location its definition does not allow. `#sec-Directives-Are-in-Valid-Locations` */
		public val directiveLocationValidity: GValidationRule = GValidationRule(::DirectiveLocationValidityRule)

		/** Rejects a document that contains anything but operations and fragment definitions. `#sec-Executable-Definitions` */
		public val documentExecutability: GValidationRule = GValidationRule(::DocumentExecutabilityRule)

		// The three §5.3 field rules — [fieldSelectionExistence], [selectionUnambiguity] and [scalarLeaves] — are what
		// implement §5.3 Fields as a group; the section itself states no requirement beyond introducing them.
		// https://spec.graphql.org/draft/#sec-Validation.Fields
		/** Rejects the selection of a field the selection's parent type does not define. `#sec-Field-Selections` */
		public val fieldSelectionExistence: GValidationRule = GValidationRule(::FieldSelectionExistenceRule)

		// The seven §5.5 fragment rules below are what implement §5.5 Fragments as a group; the section itself states
		// no requirement beyond introducing them.
		// https://spec.graphql.org/draft/#sec-Validation.Fragments
		//
		// The four of them that constrain a fragment *declaration* — [fragmentDefinitionNameExclusivity],
		// [fragmentTypeConditionExistence], [fragmentTypeConditionValidity] and [fragmentDefinitionUsage] — implement
		// §5.5.1 Fragment Declarations as a group, which likewise states no requirement of its own.
		// https://spec.graphql.org/draft/#sec-Fragment-Declarations
		//
		// The remaining three — [fragmentCycleDetection], [fragmentSelectionExistence] and
		// [fragmentSelectionPossibility] — implement §5.5.2 Fragment Spreads as a group; the spread-combining
		// semantics that section describes are executed by `DefaultSelectionSetExecutor` under §6.4.2 Field Collection.
		// https://spec.graphql.org/draft/#sec-Fragment-Spreads
		/** Rejects fragment spreads that form a cycle. `#sec-Fragment-Spreads-Must-Not-Form-Cycles` */
		public val fragmentCycleDetection: GValidationRule = GValidationRule(::FragmentCycleDetectionRule)

		/** Rejects two fragment definitions of the same name. `#sec-Fragment-Name-Uniqueness` */
		public val fragmentDefinitionNameExclusivity: GValidationRule = GValidationRule(::FragmentDefinitionNameExclusivityRule)

		/** Rejects a fragment definition no operation reaches. `#sec-Fragments-Must-Be-Used` */
		public val fragmentDefinitionUsage: GValidationRule = GValidationRule(::FragmentDefinitionUsageRule)

		/** Rejects a fragment spread naming a fragment the document does not define. `#sec-Fragment-Spread-Target-Defined` */
		public val fragmentSelectionExistence: GValidationRule = GValidationRule(::FragmentSelectionExistenceRule)

		/** Rejects a fragment spread whose type condition can never overlap the parent type. `#sec-Fragment-Spread-Is-Possible` */
		public val fragmentSelectionPossibility: GValidationRule = GValidationRule(::FragmentSelectionPossibilityRule)

		/** Rejects a type condition naming a type the schema does not define. `#sec-Fragment-Spread-Type-Existence` */
		public val fragmentTypeConditionExistence: GValidationRule = GValidationRule(::FragmentTypeConditionExistenceRule)

		/** Rejects a type condition on a type that is not composite. `#sec-Fragments-on-Object-Interface-or-Union-Types` */
		public val fragmentTypeConditionValidity: GValidationRule = GValidationRule(::FragmentTypeConditionValidityRule)

		/**
		 * Rejects a document that nests the list-valued `__Type` fields three or more levels deep.
		 *
		 * The only member of [specified] the specification does not demand — it is there because it is in graphql-js'
		 * `specifiedRules` too, since `fields`, `interfaces`, `possibleTypes` and `inputFields` each lead back to
		 * `__Type` and let a short document ask a small schema for a combinatorially large response. Drop it only where
		 * introspection response size is bounded some other way.
		 */
		public val maxIntrospectionDepth: GValidationRule = GValidationRule(::MaxIntrospectionDepthRule)

		/** Rejects an input object field the input object type does not declare. `#sec-Input-Object-Field-Names` */
		public val objectFieldExistence: GValidationRule = GValidationRule(::ObjectFieldExistenceRule)

		/** Rejects the same input object field name given more than once in one value. `#sec-Input-Object-Field-Uniqueness` */
		public val objectFieldNameExclusivity: GValidationRule = GValidationRule(::ObjectFieldNameExclusivityRule)

		/** Rejects two operations of the same name. `#sec-Operation-Name-Uniqueness` */
		public val operationDefinitionNameExclusivity: GValidationRule = GValidationRule(::OperationDefinitionNameExclusivityRule)

		/** Rejects an operation whose kind the schema declares no root type for. `#sec-Operation-Type-Existence` */
		public val operationTypeExistence: GValidationRule = GValidationRule(::OperationTypeExistenceRule)

		/** Rejects a leaf field with a sub-selection, and a composite field without one. `#sec-Leaf-Field-Selections` */
		public val scalarLeaves: GValidationRule = GValidationRule(::ScalarLeavesRule)

		/** Rejects selections that share a response name but cannot be merged into one. `#sec-Field-Selection-Merging` */
		public val selectionUnambiguity: GValidationRule = GValidationRule(::SelectionUnambiguityRule)

		/** Rejects a subscription operation whose root selection is not exactly one non-introspection field. `#sec-Single-Root-Field` */
		public val subscriptionRootFieldExclusivity: GValidationRule = GValidationRule(::SubscriptionRootFieldExclusivityRule)

		// The three §5.6 value rules — [valueValidity], [objectFieldExistence] and [objectFieldNameExclusivity] — are
		// what implement §5.6 Values as a group; the section itself states no requirement beyond introducing them.
		// §5.6.4 Input Object Required Fields has no handle of its own because it has no rule of its own: both of its
		// clauses are checked by [valueValidity], exactly as graphql-js keeps both in `ValuesOfCorrectTypeRule`.
		// https://spec.graphql.org/draft/#sec-Values
		// https://spec.graphql.org/draft/#sec-Input-Object-Required-Fields
		/** Rejects a literal that the type it is used at cannot represent, and an input object value that omits a required field. `#sec-Values-of-Correct-Type` `#sec-Input-Object-Required-Fields` */
		public val valueValidity: GValidationRule = GValidationRule(::ValueValidityRule)

		/** Rejects two variable definitions of the same name in one operation. `#sec-Variable-Uniqueness` */
		public val variableDefinitionNameExclusivity: GValidationRule = GValidationRule(::VariableDefinitionNameExclusivityRule)

		/** Rejects a variable declared with a type that is not an input type. `#sec-Variables-Are-Input-Types` */
		public val variableDefinitionTypeValidity: GValidationRule = GValidationRule(::VariableDefinitionTypeValidityRule)

		/** Rejects a variable used where its declared type cannot satisfy the expected one. `#sec-All-Variable-Usages-Are-Allowed` */
		public val variablesInAllowedPosition: GValidationRule = GValidationRule(::VariablesInAllowedPositionRule)

		/**
		 * Rejects any document that selects a field whose type is one of the eight introspection types, so that
		 * `{ __schema { types { name } } }` is refused while `__typename` still resolves.
		 *
		 * Not part of [specified], as graphql-js likewise keeps its `NoSchemaIntrospectionCustomRule` out of
		 * `specifiedRules`: whether a deployment answers introspection is policy, not something a document can be wrong
		 * about. Pass it explicitly to opt in:
		 *
		 * ```
		 * document.validate(schema, GValidationRule.specified + GValidationRule.noSchemaIntrospection)
		 * ```
		 *
		 * **This does not disable introspection.** It only makes *document validation* report it, and one error is
		 * reported per selected field rather than one per document. `GExecutor` validates with [specified] alone and
		 * `execute(document = …)` skips validation entirely, while the executor resolves `__schema` and `__type` by
		 * name in either case — so a caller who wants introspection actually blocked must run this rule itself and
		 * refuse the request before executing.
		 */
		public val noSchemaIntrospection: GValidationRule = GValidationRule(::NoSchemaIntrospectionCustomRule)

		/**
		 * The default set of rules a document is checked against, listed by name.
		 *
		 * These are every rule the GraphQL specification requires a document to satisfy, plus [maxIntrospectionDepth] —
		 * which the specification does not demand but which graphql-js likewise ships in its default set, because
		 * unbounded introspection nesting lets a small document ask for an enormous response.
		 *
		 * This is what `GDocument.validate(schema)` uses. Pass it to `GDocument.validate(schema, rules)` together with
		 * additional rules — such as [noSchemaIntrospection] — to check more than the specification demands, or filter
		 * it by handle identity to check less. Rules share one traversal, so errors come out in document order and the
		 * order of this list is not something to rely on.
		 *
		 * The list is read-only in the strict sense: it is not a `MutableList` in disguise, and every mutating
		 * `java.util.List` method fails. That matters because this exact instance is also the default validator's rule
		 * list, so an in-place write would change what every later `GDocument.validate(schema)` in the process checks.
		 */
		public val specified: List<GValidationRule> = ReadOnlyList(
			listOf(
				allVariableUsesDefined,
				allVariablesUsed,
				anonymousOperationExclusivity,
				argumentExistence,
				argumentRequirement,
				argumentUniqueness,
				directiveExclusivity,
				directiveExistence,
				directiveLocationValidity,
				documentExecutability,
				fieldSelectionExistence,
				fragmentCycleDetection,
				fragmentDefinitionNameExclusivity,
				fragmentDefinitionUsage,
				fragmentSelectionExistence,
				fragmentSelectionPossibility,
				fragmentTypeConditionExistence,
				fragmentTypeConditionValidity,
				maxIntrospectionDepth,
				objectFieldExistence,
				objectFieldNameExclusivity,
				operationDefinitionNameExclusivity,
				operationTypeExistence,
				scalarLeaves,
				selectionUnambiguity,
				subscriptionRootFieldExclusivity,
				valueValidity,
				variableDefinitionNameExclusivity,
				variableDefinitionTypeValidity,
				variablesInAllowedPosition,
			),
		)
	}
}

// `listOf(…)` is read-only only to Kotlin's type system: on the JVM it is a `java.util.Arrays$ArrayList`, whose
// `set`, `sort`, `replaceAll` and `ListIterator.set` all succeed. Deriving from `AbstractList` instead makes the
// instance genuinely not a `MutableList`, which is what `Object.freeze(specifiedRules)` buys graphql-js.
//
// `RandomAccess` is carried explicitly because `AbstractList` does not imply it, unlike the `Arrays$ArrayList` this
// replaced: without the marker a consumer's `Collections.binarySearch`, `reverse`, `shuffle` or `fill` silently picks
// the sequential-access algorithm. Indexed access here is a delegation to a list that has it.
private class ReadOnlyList<Element>(private val elements: List<Element>) :
	AbstractList<Element>(),
	RandomAccess {

	override val size: Int get() = elements.size

	override fun get(index: Int): Element = elements[index]
}
