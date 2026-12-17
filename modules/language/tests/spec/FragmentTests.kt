package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GFragmentDefinition
import io.fluidsonic.graphql.GFragmentSelection
import io.fluidsonic.graphql.GInlineFragmentSelection
import io.fluidsonic.graphql.GNode
import io.fluidsonic.graphql.GOperationDefinition
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

// GraphQL Spec — Fragments
// https://spec.graphql.org/draft/#sec-Language.Fragments
class FragmentTests {

	@Test
	fun testNamedFragmentDefinition() {
		val doc = GDocument.parse("fragment F on Query { field }").valueWithoutErrorsOrThrow()
		assertEquals(1, doc.definitions.size)
		val frag = doc.definitions.single() as GFragmentDefinition
		assertEquals("F", frag.name)
	}

	@Test
	fun testFragmentSpread() {
		val doc = GDocument.parse("{ ...F } fragment F on Query { field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.first() as GOperationDefinition
		val spread = op.selectionSet.selections.single() as GFragmentSelection
		assertEquals("F", spread.name)
	}

	@Test
	fun testFragmentTypeCondition() {
		val doc = GDocument.parse("fragment F on Query { field }").valueWithoutErrorsOrThrow()
		val frag = doc.definitions.single() as GFragmentDefinition
		assertEquals("Query", frag.typeCondition.name)
	}

	@Test
	fun testInlineFragmentWithTypeCondition() {
		val doc = GDocument.parse("{ ... on Query { field } }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val inline = op.selectionSet.selections.single() as GInlineFragmentSelection
		assertNotNull(inline.typeCondition)
		assertEquals("Query", inline.typeCondition.name)
	}

	@Test
	fun testInlineFragmentWithoutTypeCondition() {
		val doc = GDocument.parse("{ ... { field } }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val inline = op.selectionSet.selections.single() as GInlineFragmentSelection
		assertNull(inline.typeCondition)
	}

	@Test
	fun testFragmentNotNamedOn() {
		val result = GDocument.parse("fragment on on on { on }")
		assertTrue(result.errors.isNotEmpty(), "Expected parse error: fragment cannot be named 'on'")
	}

	@Test
	fun testFragmentSpreadOfOn() {
		val result = GDocument.parse("{ ...on }")
		assertTrue(result.errors.isNotEmpty(), "Expected parse error for '{ ...on }'")
	}

	@Test
	fun testInlineFragmentWithDirective() {
		val doc = GDocument.parse("{ ... @skip(if: false) { field } }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.single() as GOperationDefinition
		val inline = op.selectionSet.selections.single() as GInlineFragmentSelection
		assertEquals(1, inline.directives.size)
		assertEquals("skip", inline.directives.single().name)
	}

	// https://spec.graphql.org/draft/#FragmentDefinition
	@Test
	fun testFragmentWithDescription() {
		val doc = GDocument.parse("\"the frag\" fragment F on T { field }").valueWithoutErrorsOrThrow()
		val fragment = doc.definitions.single() as GFragmentDefinition
		assertEquals(expected = "the frag", actual = fragment.description)
	}

	// https://spec.graphql.org/draft/#FragmentDefinition
	@Test
	fun testPrintsFragmentWithDescription() {
		val doc = GDocument.parse("\"the frag\" fragment F on T { field }").valueWithoutErrorsOrThrow()

		assertEquals(
			actual = GNode.print(doc),
			expected = "\"the frag\"\nfragment F on T {\n\tfield\n}",
		)
	}

	// `FragmentName : Name but not on` excludes the exact lowercase spelling `on` only — the exclusion is not
	// case-insensitive, so `On`, `ON`, etc. remain ordinary fragment names.
	// https://spec.graphql.org/draft/#FragmentName
	@Test
	fun testFragmentNameExclusionOfOnIsCaseSensitive() {
		val doc = GDocument.parse("fragment On on Query { field }").valueWithoutErrorsOrThrow()
		val frag = doc.definitions.single() as GFragmentDefinition
		assertEquals("On", frag.name)
	}

	// `FragmentSpread : ... FragmentName Directives?` — the `Directives?` slot attaches to the spread itself.
	// https://spec.graphql.org/draft/#FragmentSpread
	@Test
	fun testFragmentSpreadWithDirectives() {
		val doc = GDocument.parse("{ ...F @skip(if: true) } fragment F on Query { field }").valueWithoutErrorsOrThrow()
		val op = doc.definitions.first() as GOperationDefinition
		val spread = op.selectionSet.selections.single() as GFragmentSelection
		assertEquals("skip", spread.directives.single().name)
	}

	// `InlineFragment : ... TypeCondition? Directives? SelectionSet` — `SelectionSet` carries no `?`, so it is the one
	// non-optional element: a bare `...` and a `...` followed only by a `TypeCondition` must both fail to parse.
	// https://spec.graphql.org/draft/#InlineFragment
	@Test
	fun testInlineFragmentRequiresSelectionSet() {
		assertTrue(GDocument.parse("{ ... }").errors.isNotEmpty(), "An inline fragment with no SelectionSet must not parse.")
		assertTrue(GDocument.parse("{ ... on Query }").errors.isNotEmpty(), "A TypeCondition alone, with no SelectionSet, must not parse.")
	}

	// `TypeCondition : on NamedType` — the type after `on` is a bare `NamedType`, never a `ListType` or `NonNullType`,
	// for either fragment form.
	// https://spec.graphql.org/draft/#TypeCondition
	@Test
	fun testTypeConditionMustBeANamedType() {
		assertTrue(GDocument.parse("fragment F on [Int] { f }").errors.isNotEmpty(), "A fragment's TypeCondition must not accept a ListType.")
		assertTrue(GDocument.parse("fragment F on Int! { f }").errors.isNotEmpty(), "A fragment's TypeCondition must not accept a NonNullType.")
		assertTrue(GDocument.parse("{ ... on [Int] { f } }").errors.isNotEmpty(), "An inline fragment's TypeCondition must not accept a ListType.")
	}

	// Example № 23 and № 24 verbatim: two inline fragments with a TypeCondition each, and one with no TypeCondition
	// that instead carries a directive — the directive attaches to the inline fragment itself, not to its fields.
	// https://spec.graphql.org/draft/#sec-Inline-Fragments
	@Test
	fun testExample23AndExample24() {
		val withTypeConditions = GDocument.parse(
			"""
			query inlineFragmentTyping {
			  profiles(handles: ["zuck", "coca-cola"]) {
			    handle
			    ... on User {
			      friends {
			        count
			      }
			    }
			    ... on Page {
			      likers {
			        count
			      }
			    }
			  }
			}
			""".trimIndent(),
		).valueWithoutErrorsOrThrow()

		val profiles = (withTypeConditions.definitions.single() as GOperationDefinition)
			.selectionSet.selections.single() as GFieldSelection
		val inlineFragments = profiles.selectionSet!!.selections.drop(1)
		assertEquals(2, inlineFragments.size)

		val userFragment = inlineFragments[0] as GInlineFragmentSelection
		assertEquals("User", userFragment.typeCondition?.name)

		val pageFragment = inlineFragments[1] as GInlineFragmentSelection
		assertEquals("Page", pageFragment.typeCondition?.name)

		val noTypeCondition = GDocument.parse(
			"""
			query inlineFragmentNoType(${'$'}expandedInfo: Boolean) {
			  user(handle: "zuck") {
			    id
			    name
			    ... @include(if: ${'$'}expandedInfo) {
			      firstName
			      lastName
			      birthday
			    }
			  }
			}
			""".trimIndent(),
		).valueWithoutErrorsOrThrow()

		val user = (noTypeCondition.definitions.single() as GOperationDefinition)
			.selectionSet.selections.single() as GFieldSelection
		val inline = user.selectionSet!!.selections.drop(2).single() as GInlineFragmentSelection

		assertNull(inline.typeCondition)
		assertEquals("include", inline.directives.single().name)
	}
}
