package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GValidationRule
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals

// `ValidatorNestingDepthTest` covers *selection-set* nesting, which the parser bounds. A chain of fragments is the
// other axis and the parser does not bound it at all: N fragments spreading one another have a parse nesting of 1, so
// every rule that follows a spread by recursing was limited by the stack rather than by what the parser will accept.
// Seven such functions used to overflow — and a `StackOverflowError` is an `Error`, so it escaped `GDocument.validate`
// past the error collector and past any `catch (e: Exception)` a server wrapped the call in.
//
// Each test isolates the rule whose function is under test, so it fails for that one function rather than for whichever
// of the seven happens to give out first, and builds its own document so that only one long chain is ever live — the
// test JVM gets Gradle's default 512 MiB heap.
class ValidatorFragmentChainDepthTest {

	@Test
	fun testAllVariableUsesDefinedFollowsALongFragmentChain() {
		assertEquals(
			actual = queryChainWithVariable(chainLength).validate(schema, rules = listOf(GValidationRule.allVariableUsesDefined)),
			expected = emptyList(),
		)
	}

	@Test
	fun testAllVariablesUsedFollowsALongFragmentChain() {
		assertEquals(
			actual = queryChainWithVariable(chainLength).validate(schema, rules = listOf(GValidationRule.allVariablesUsed)),
			expected = emptyList(),
		)
	}

	@Test
	fun testFragmentCycleDetectionFollowsALongFragmentChain() {
		assertEquals(
			actual = queryChain(chainLength).validate(schema, rules = listOf(GValidationRule.fragmentCycleDetection)),
			expected = emptyList(),
		)
	}

	@Test
	fun testFragmentDefinitionUsageFollowsALongFragmentChain() {
		assertEquals(
			actual = queryChain(chainLength).validate(schema, rules = listOf(GValidationRule.fragmentDefinitionUsage)),
			expected = emptyList(),
		)
	}

	@Test
	fun testMaxIntrospectionDepthFollowsALongFragmentChain() {
		assertEquals(
			actual = introspectionChain(chainLength).validate(schema, rules = listOf(GValidationRule.maxIntrospectionDepth)),
			expected = emptyList(),
		)
	}

	@Test
	fun testSubscriptionRootFieldExclusivityFollowsALongFragmentChain() {
		assertEquals(
			actual = subscriptionChain(chainLength).validate(schema, rules = listOf(GValidationRule.subscriptionRootFieldExclusivity)),
			expected = emptyList(),
		)
	}

	@Test
	fun testSelectionUnambiguityFollowsALongFragmentChain() {
		assertEquals(
			actual = queryChain(unambiguityChainLength).validate(schema, rules = listOf(GValidationRule.selectionUnambiguity)),
			expected = emptyList(),
		)
	}

	// Two spreads per selection set is the shape that reaches `collectConflictsBetweenFragments`, which the
	// single-spread chain above never enters.
	@Test
	fun testSelectionUnambiguityComparesTwoFragmentChainsAgainstEachOther() {
		assertEquals(
			actual = pairedChain(pairedChainLength).validate(schema, rules = listOf(GValidationRule.selectionUnambiguity)),
			expected = emptyList(),
		)
	}

	// All seven functions over one document, which is the shape a server actually sees. `selectionUnambiguity` is part
	// of the default set, so this uses the shorter lengths; the isolated tests above cover the other six at full length.
	@Test
	fun testTheDefaultRuleSetFollowsAFragmentChain() {
		assertEquals(actual = queryChain(unambiguityChainLength).validate(schema), expected = emptyList())
		assertEquals(actual = pairedChain(pairedChainLength).validate(schema), expected = emptyList())
	}

	private companion object {

		// Well past what any thread stack survived before: on a 512 KiB stack — an ordinary size for a server's worker
		// thread — the shortest chain that overflowed was 2000 long.
		const val chainLength = 20_000

		// `SelectionUnambiguityRule` compares each selection set against every fragment reachable from it and records
		// every pair, so its time and its memory are both quadratic in the chain length — upstream's algorithm, not
		// something the work lists changed. That leaves no length that is *both* deep enough to have overflowed on this
		// JVM's stack and cheap enough to run: 3000 still finished recursively (in 1m49s) while 20 000 exhausts the
		// 512 MiB heap. So these two are worth-the-time smoke tests that the work lists produce the same empty result at
		// a depth well past the parser's nesting limit; the stack-safety proof for these two functions is the standalone
		// probe, which drives them on a 512 KiB and a 1 MiB thread stack.
		const val unambiguityChainLength = 1_000
		const val pairedChainLength = 300

		val schema = GSchema.parse(
			"""
				type Query { name: String }
				type Subscription { event: String }
			""".trimIndent(),
		).valueOrThrow()

		// Chain of `length` fragments, each spreading the next and the last one selecting `leaf`. Parse nesting is 1
		// whatever `length` is — which is the whole point.
		fun chain(typeCondition: String, leaf: String, length: Int): String = (0 until length).joinToString(separator = "\n") { index ->
			"fragment fragment$index on $typeCondition { ${if (index == length - 1) leaf else "...fragment${index + 1}"} }"
		}

		fun queryChain(length: Int): GDocument = GDocument.parse("query Chained { ...fragment0 }\n" + chain("Query", "name", length)).valueOrThrow()

		fun queryChainWithVariable(length: Int): GDocument = GDocument
			.parse("query Chained(\$flag: Boolean!) { ...fragment0 }\n" + chain("Query", "name @skip(if: \$flag)", length))
			.valueOrThrow()

		fun introspectionChain(length: Int): GDocument = GDocument
			.parse("query Chained { __schema { types { ...fragment0 } } }\n" + chain("__Type", "name", length))
			.valueOrThrow()

		fun subscriptionChain(length: Int): GDocument = GDocument
			.parse("subscription Chained { ...fragment0 }\n" + chain("Subscription", "event", length))
			.valueOrThrow()

		// Two parallel chains, spread side by side at every level so that every selection set holds two spreads.
		fun pairedChain(length: Int): GDocument = GDocument.parse(
			buildString {
				append("query Chained { ...left0 ...right0 }\n")
				for (index in 0 until length) {
					val body = if (index == length - 1) "name" else "...left${index + 1} ...right${index + 1}"
					append("fragment left$index on Query { $body }\n")
					append("fragment right$index on Query { $body }\n")
				}
			},
		).valueOrThrow()
	}
}
