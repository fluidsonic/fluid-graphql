package io.fluidsonic.graphql

/**
 * Reports a non-repeatable directive that [directives] applies more than once.
 *
 * Always given the directive list of a *merged* node, which is what makes this the extension rule as well as the
 * definition's own: `directive @a @m on FIELD` plus `extend directive @a @m` merges to a definition carrying `@m`
 * twice, and `type Foo @m` plus `extend type Foo @m` to a type carrying it twice — so "any non-repeatable directives
 * provided must not already apply to the previous …" needs no separate check for either. It equally covers the
 * definition-only repeat and the two-extensions case, because merging simply concatenates the lists.
 *
 * A directive of unknown name is skipped rather than reported here — that is a directive-existence question, and
 * reporting it twice would be worse than leaving it to the pipeline that owns it.
 *
 * @param directives The subject's merged directive list.
 * Called for every subject a directive can apply to that the type system declares: the schema definition, each
 * merged type, each directive definition, and each *member* — a field definition, an argument definition, an input
 * field definition and an enum value. The members were the last to be covered; before that a schema could apply a
 * non-repeatable directive twice to any of them and `GSchema.validate()` reported nothing, where graphql@17.0.2
 * rejects all four.
 *
 * @param subjectLabel How the message names the subject: `"the schema"`, `"type Foo"`, `"directive @a"`,
 *   `"field Foo.bar"`, `"argument Foo.bar(a:)"`, `"input field In.a"`, `"enum value E.A"`.
 * @param subjectNode The node the error points at alongside the offending directive's name.
 */
// The message names the subject, where graphql-js emits one location-agnostic
// `The directive "@m" can only be used once at this location.` for every location. fluid's wording is the more
// specific one and is the precedent already set for a directive definition; the divergence is deliberate.
// https://spec.graphql.org/draft/#sec-Directive-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Schema-Extension.Schema-Validation
// https://spec.graphql.org/draft/#sec-Scalar-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Object-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Interface-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Union-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Enum-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Input-Object-Extensions.Type-Validation
// https://spec.graphql.org/draft/#sec-Directives-Are-Unique-per-Location
internal fun validateDirectiveApplicationUniqueness(
	schema: GSchema,
	directives: List<GDirective>,
	subjectLabel: String,
	subjectNode: GNode,
	errors: MutableList<GError>,
) {
	if (directives.size < 2) {
		return
	}

	val seenNames = hashSetOf<String>()

	for (directive in directives) {
		if (schema.directiveDefinition(directive.name)?.isRepeatable != false) {
			continue // Unknown or legitimately repeatable.
		}

		if (!seenNames.add(directive.name)) {
			errors += GError(
				message = "Directive @${directive.name} must not be applied more than once to $subjectLabel.",
				nodes = listOf(directive.nameNode, subjectNode),
			)
		}
	}
}

/**
 * Reports [directiveDefinition] if the directives applied to it reach the definition itself.
 *
 * Covers both cycle rules at once, because both are the same reachability question asked from the same place: a
 * directive definition must not apply a directive which references it "directly", nor one which references it
 * "indirectly by referencing a Type or Directive which transitively includes a reference" to it. Reading the merged
 * definition makes it the directive-*extension* rule too — the extension's directives are among the ones walked.
 *
 * Reachability follows every applied directive to its own definition and every type reference to its definition,
 * then repeats over those nodes' subtrees. A name is expanded once, so a schema whose directives reference each
 * other in a loop terminates rather than recursing forever.
 *
 * The starting set is every directive *applied* anywhere within the definition — its own and each of its
 * arguments' — which is what covers Counter Example № 95, where the self-reference sits on an argument.
 *
 * A type the definition merely *references* is not a starting point: the rule forbids the definition to "contain
 * the use of a Directive" which reaches back, so `directive @d(a: Foo) on FIELD` with `input Foo { x: String @d }`
 * is legal — @d applies no directive at all. A referenced type is followed only once the walk has arrived at some
 * applied directive's definition, which is what makes the "by referencing a Type" half work.
 *
 * graphql@17.0.2 implements neither rule — it builds `directive @a @a on DIRECTIVE_DEFINITION` without complaint,
 * and reports nothing for Counter Example № 95 either — so the specification text governs here and the message is
 * fluid's own.
 */
// https://spec.graphql.org/draft/#sec-Type-System.Directives.Type-Validation
// https://spec.graphql.org/draft/#sec-Type-System.Directives.Custom-Directives
// https://spec.graphql.org/draft/#sec-Directive-Extensions.Type-Validation
internal fun validateDirectiveSelfReference(schema: GSchema, directiveDefinition: GDirectiveDefinition, errors: MutableList<GError>) {
	if (!schema.directivesApplyingReach(directiveDefinition)) {
		return
	}

	errors += GError(
		message = "Directive @${directiveDefinition.name} must not reference itself through the directives applied to it.",
		nodes = listOf(directiveDefinition.nameNode),
	)
}

/**
 * Whether the definition subtree of [directiveDefinition] reaches [directiveDefinition] itself.
 *
 * Walks the subtree of each node it expands, treating a [GDirective] as an edge to that directive's definition and
 * a [GTypeRef] as an edge to that type's definition. Iterative rather than recursive, because the subtrees are
 * whole definitions and a schema may nest arbitrarily deeply. Each name is expanded at most once, which is what
 * makes a schema whose directives reference each other in a loop terminate.
 *
 * Seeded with every directive the definition applies, on itself or on any of its arguments — the complete set of
 * directive uses a `DirectiveDefinition` can contain, since a directive's own arguments carry no directives.
 */
private fun GSchema.directivesApplyingReach(directiveDefinition: GDirectiveDefinition): Boolean {
	// No fast path for an empty set is needed: the walk below terminates immediately on an empty deque.
	val appliedDirectives = directiveDefinition.directives +
		directiveDefinition.argumentDefinitions.flatMap { it.directives }

	val expandedDirectiveNames = hashSetOf<String>()
	val expandedTypeNames = hashSetOf<String>()
	val pendingRoots = ArrayDeque<GNode>(appliedDirectives)
	val pendingChildren = ArrayDeque<GNode>()

	while (pendingRoots.isNotEmpty()) {
		pendingChildren += pendingRoots.removeFirst()

		while (pendingChildren.isNotEmpty()) {
			val node = pendingChildren.removeLast()
			pendingChildren += node.children()

			val directiveName = (node as? GDirective)?.name?.takeIf { expandedDirectiveNames.add(it) }
			if (directiveName == directiveDefinition.name) {
				return true
			}

			directiveName?.let { directiveDefinition(it) }?.let(pendingRoots::addLast)

			(node as? GTypeRef)?.underlyingName?.takeIf { expandedTypeNames.add(it) }
				?.let { resolveType(it) }
				?.let(pendingRoots::addLast)
		}
	}

	return false
}
