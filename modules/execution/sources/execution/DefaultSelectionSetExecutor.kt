package io.fluidsonic.graphql

import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope

// Collect the selection set's fields, then execute the collected field map — the two halves of every
// selection set's execution, at the root and at every nested composite position alike.
// https://spec.graphql.org/draft/#sec-Executing-Selection-Sets
internal object DefaultSelectionSetExecutor {

	// https://spec.graphql.org/draft/#sec-Field-Collection
	// https://spec.graphql.org/draft/#CollectFields()
	private fun collectFieldSelections(
		selectionSet: GSelectionSet,
		parentType: GObjectType,
		context: DefaultExecutorContext,
		path: GPath,
		fieldSelectionsByResponseKey: MutableMap<String, MutableList<GFieldSelection>>,
		visitedFragments: MutableSet<String>,
	): GResult<Map<String, List<GFieldSelection>>> {
		selectionSet.selections
			.filter { selection ->
				selection.isIncluded(fieldSelectionPath = path, context = context)
					.ifErrors { return GResult.failure(it) }
			}
			.forEach { selection ->
				collectFieldSelections(
					selection = selection,
					path = path,
					fieldSelectionsByResponseKey = fieldSelectionsByResponseKey,
					visitedFragmentNames = visitedFragments,
					parentType = parentType,
					context = context,
				).ifErrors { return GResult.failure(it) }
			}

		return GResult.success(fieldSelectionsByResponseKey)
	}

	// https://spec.graphql.org/draft/#CollectFields()
	private fun collectFieldSelections(
		selection: GSelection,
		parentType: GObjectType,
		context: DefaultExecutorContext,
		path: GPath,
		fieldSelectionsByResponseKey: MutableMap<String, MutableList<GFieldSelection>>,
		visitedFragmentNames: MutableSet<String>,
	): GResult<Nothing?> {
		when (selection) {
			is GFieldSelection -> {
				fieldSelectionsByResponseKey.getOrPut(selection.alias ?: selection.name, ::mutableListOf)
					.add(selection)

				return GResult.success()
			}

			is GFragmentSelection -> {
				val fragmentName = selection.name
				if (!visitedFragmentNames.add(fragmentName)) {
					return GResult.success()
				}

				// A spread of an undefined fragment is skipped, mirroring graphql-js `collectFields`,
				// which continues when `exeContext.fragments[fragName]` is absent.
				val fragment = context.document.fragment(fragmentName)
					?: return GResult.success()

				// An unresolvable type condition never applies, so the fragment is skipped — exactly as for an
				// inline fragment below. graphql-js routes both through `doesFragmentConditionMatch`, which
				// returns false when `typeFromAST` yields no type, and draws no distinction between the two.
				val fragmentType = context.schema.resolveType(fragment.typeCondition)
					?: return GResult.success()

				if (!doesFragmentTypeApply(fragmentType, to = parentType)) {
					return GResult.success()
				}

				return collectFieldSelections(
					selectionSet = fragment.selectionSet,
					path = path,
					fieldSelectionsByResponseKey = fieldSelectionsByResponseKey,
					visitedFragments = visitedFragmentNames,
					parentType = parentType,
					context = context,
				).mapValue { null }
			}

			is GInlineFragmentSelection -> {
				val fragmentTypeCondition = selection.typeCondition
				if (fragmentTypeCondition !== null) {
					// An unresolvable type condition never applies, so the fragment is skipped. graphql-js
					// `doesFragmentConditionMatch` returns false when `typeFromAST` yields no type.
					val fragmentType = context.schema.resolveType(fragmentTypeCondition)
						?: return GResult.success()

					if (!doesFragmentTypeApply(fragmentType, to = parentType)) {
						return GResult.success()
					}
				}

				return collectFieldSelections(
					selectionSet = selection.selectionSet,
					path = path,
					fieldSelectionsByResponseKey = fieldSelectionsByResponseKey,
					visitedFragments = visitedFragmentNames,
					parentType = parentType,
					context = context,
				).mapValue { null }
			}
		}
	}

	// https://spec.graphql.org/draft/#DoesFragmentTypeApply()
	private fun doesFragmentTypeApply(fragmentType: GType, to: GObjectType) = to.isSubtypeOf(fragmentType)

	// Composes https://spec.graphql.org/draft/#CollectFields() with
	// https://spec.graphql.org/draft/#ExecuteCollectedFields(). The draft's `ExecuteCollectedFields` receives an
	// already-collected field map; this takes the enclosing selection set and collects it first.
	// https://spec.graphql.org/draft/#sec-Executing-Collected-Fields
	//
	// The collected field map is insertion-ordered and keyed by response key in collection order, and every
	// downstream stage — `toMap`, `mapValues`, `filterValues`, `GResult.flatten` — preserves that order, so
	// response entries appear in the order they were requested. A response key that is collected twice keeps the
	// position of its first occurrence, because `getOrPut` above appends to the entry that is already there.
	// https://spec.graphql.org/draft/#sec-Serialized-Map-Ordering
	// https://spec.graphql.org/draft/#sec-Objects.Field-Ordering
	suspend fun execute(
		selectionSet: GSelectionSet,
		parent: Any,
		parentType: GObjectType,
		path: GPath,
		context: DefaultExecutorContext,
	): GResult<Map<String, Any?>> = try {
		executeInParallel(selectionSet = selectionSet, parent = parent, parentType = parentType, path = path, context = context)
	} catch (exception: GErrorException) {
		GResult.failure(exception.errors)
	}

	private suspend fun executeInParallel(
		selectionSet: GSelectionSet,
		parent: Any,
		parentType: GObjectType,
		path: GPath,
		context: DefaultExecutorContext,
	): GResult<Map<String, Any?>> = collectFieldSelections(
		selectionSet = selectionSet,
		parentType = parentType,
		context = context,
		path = path,
		fieldSelectionsByResponseKey = mutableMapOf(),
		visitedFragments = mutableSetOf(),
	).flatMapValue { fieldSelections ->
		coroutineScope {
			fieldSelections
				.map { (key, selections) ->
					key to async {
						context.fieldSelectionExecutor.execute(
							selections = selections,
							parent = parent,
							parentType = parentType,
							// The path segment is the *response key*, so an alias survives into the error path and the
							// path stays walkable into the response.
							// https://spec.graphql.org/draft/#sec-Response-Position
							// https://spec.graphql.org/draft/#sec-Errors.Execution-Errors
							path = path.addName(key),
							context = context,
						)
					}
				}
				.map { (key, deferred) -> key to deferred.await() }
				.toMap()
				.filterValues { result -> !result.isAbsent() }
				.flatten()
		}
	}

	// The serial counterpart of [execute], so it composes the same two algorithms — and preserves the collected
	// field map's order for the same reason.
	// https://spec.graphql.org/draft/#sec-Normal-and-Serial-Execution
	// https://spec.graphql.org/draft/#sec-Serialized-Map-Ordering
	// https://spec.graphql.org/draft/#sec-Objects.Field-Ordering
	suspend fun executeSerially(
		selectionSet: GSelectionSet,
		parent: Any,
		parentType: GObjectType,
		path: GPath,
		context: DefaultExecutorContext,
	): GResult<Map<String, Any?>> = try {
		executeInSeries(selectionSet = selectionSet, parent = parent, parentType = parentType, path = path, context = context)
	} catch (exception: GErrorException) {
		GResult.failure(exception.errors)
	}

	private suspend fun executeInSeries(
		selectionSet: GSelectionSet,
		parent: Any,
		parentType: GObjectType,
		path: GPath,
		context: DefaultExecutorContext,
	): GResult<Map<String, Any?>> = collectFieldSelections(
		selectionSet = selectionSet,
		parentType = parentType,
		context = context,
		path = path,
		fieldSelectionsByResponseKey = mutableMapOf(),
		visitedFragments = mutableSetOf(),
	).flatMapValue { fieldSelections ->
		fieldSelections
			.mapValues { (key, fieldSelections) ->
				context.fieldSelectionExecutor.execute(
					selections = fieldSelections,
					parent = parent,
					parentType = parentType,
					// The response key, for the same reason as on the parallel path above.
					// https://spec.graphql.org/draft/#sec-Response-Position
					// https://spec.graphql.org/draft/#sec-Errors.Execution-Errors
					path = path.addName(key),
					context = context,
				)
			}
			.filterValues { result -> !result.isAbsent() }
			.flatten()
	}

	/** Whether the field was skipped entirely and so must not appear in the response at all. */
	private fun GResult<Any?>.isAbsent() = valueOrNull() === NoValue

	private fun GNode.WithDirectives.getDirectiveValues(
		definition: GDirectiveDefinition,
		fieldSelectionPath: GPath,
		context: DefaultExecutorContext,
	): GResult<Map<String, Any?>?> = directive(definition.name)
		?.let { directive ->
			context.nodeInputConverter.convertArguments(
				node = directive,
				definitions = definition.argumentDefinitions,
				fieldSelectionPath = fieldSelectionPath,
				context = context,
			)
		}
		?: GResult.success()

	// FIXME improve type casting
	// "Allows for conditional exclusion during execution as described by the `if` argument" — for both directives at
	// once, and the conjunction §3.13.2's Note describes: a selection is queried only when the `@skip` condition is
	// false AND the `@include` condition is true.
	// https://spec.graphql.org/draft/#sec--skip
	// https://spec.graphql.org/draft/#sec--include
	private fun GSelection.isIncluded(fieldSelectionPath: GPath, context: DefaultExecutorContext): GResult<Boolean> {
		val skip = getDirectiveValues(GLanguage.defaultSkipDirective, fieldSelectionPath = fieldSelectionPath, context = context)
			.ifErrors { return GResult.failure(it) }
			.let { it?.get("if") as Boolean? ?: false }
		if (skip) {
			return GResult.success(false)
		}

		val include = getDirectiveValues(GLanguage.defaultIncludeDirective, fieldSelectionPath = fieldSelectionPath, context = context)
			.ifErrors { return GResult.failure(it) }
			.let { it?.get("if") as Boolean? ?: true }
		if (!include) {
			return GResult.success(false)
		}

		return GResult.success(true)
	}
}
