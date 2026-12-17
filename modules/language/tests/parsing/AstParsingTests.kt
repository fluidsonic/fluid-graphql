package testing

import io.fluidsonic.graphql.GBooleanValue
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GDocumentSource
import io.fluidsonic.graphql.GFieldSelection
import io.fluidsonic.graphql.GFragmentSelection
import io.fluidsonic.graphql.GInlineFragmentSelection
import io.fluidsonic.graphql.GIntValue
import io.fluidsonic.graphql.GListTypeRef
import io.fluidsonic.graphql.GListValue
import io.fluidsonic.graphql.GNamedTypeRef
import io.fluidsonic.graphql.GNonNullTypeRef
import io.fluidsonic.graphql.GNullValue
import io.fluidsonic.graphql.GOperationDefinition
import io.fluidsonic.graphql.GOperationType
import io.fluidsonic.graphql.GScalarType
import io.fluidsonic.graphql.GStringValue
import io.fluidsonic.graphql.GTypeRef
import io.fluidsonic.graphql.GValue
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

// https://github.com/graphql/graphql-js/blob/master/src/language/__tests__/parser-test.ts
class AstParsingTests {

	@Test
	fun testAcceptsVariableInlineValues() {
		parseDocument("{ field(complex: { a: { b: [ \$var ] } }) }")
	}

	@Test
	fun testAcceptsVariableDefinitionDirectives() {
		parseDocument("query Foo(\$x: Boolean = false @bar) { field }")
	}

	@Test
	fun testAcceptsMultiByteCharacters() {
		val ast = parseDocument(
			"""
			|# This comment has a \u0A0A multi-byte character.
			|{ field(arg: "Has a \u0A0A multi-byte character.") }
		""",
		)
		assertEquals(
			expected = "Has a \u0A0A multi-byte character.",
			actual = ast.definitions.single().asOperation()
				.selectionSet.selections.single().asFieldSelection()
				.arguments.single()
				.value.asString()
				.value,
		)
	}

	@Test
	fun testAcceptsKitchenSink() {
		parseDocument(kitchenSinkQuery)
	}

	@Test
	fun testAcceptsNonKeywordsAnywhereANameIsAllowed() {
		val nonKeywords = listOf("false", "fragment", "mutation", "null", "on", "query", "subscription", "true")
		for (keyword in nonKeywords) {
			// You can't define or reference a fragment named `on`.
			val fragmentName = keyword.takeUnless { it == "on" } ?: "a"
			val document = """
				|query $keyword {
				|	... $fragmentName
				|	... on $keyword { field }
				|}
				|	fragment $fragmentName on Type {
				|	$keyword($keyword: $$keyword)
				|	@$keyword($keyword: $keyword)
				|}
			"""

			parseDocument(document, name = "keyword \"$keyword\"")
		}
	}

	@Test
	fun testParsesAnonymousMutationOperations() {
		parseDocument("mutation { mutationField }")
	}

	@Test
	fun testParsesAnonymousQueryOperations() {
		parseDocument("query { queryField }")
	}

	@Test
	fun parsesAnonymousSubscriptionOperations() {
		parseDocument("subscription { subscriptionField }")
	}

	@Test
	fun testParsesNamedMutationOperations() {
		parseDocument("mutation Foo { mutationField }")
	}

	@Test
	fun testParsesNamedQueryOperations() {
		parseDocument("query Foo { queryField }")
	}

	@Test
	fun testParsesNamedSubscriptionOperations() {
		parseDocument("subscription Foo { subscriptionField }")
	}

	@Test
	fun testCreatesAst() {
		val document = parseDocument(
			"""
			|{
			|  node(id: 4) {
			|    id,
			|    name
			|  }
			|}
			|
		""",
		)

		document.assert {
			assertAt(0..41)

			definitions.assertOneOf<GOperationDefinition> {
				assertAt(0..40)
				assertEquals(expected = GOperationType.query, actual = type)
				assertNull(name)
				assertEquals(expected = emptyList(), actual = variableDefinitions)
				assertEquals(expected = emptyList(), actual = directives)

				selectionSet.assert {
					assertAt(0..40)

					selections.assertOneOf<GFieldSelection> {
						assertAt(4..38)
						assertNull(aliasNode)
						assertEquals(expected = emptyList(), actual = directives)

						nameNode.assert {
							assertAt(4..8)
							assertEquals(expected = "node", actual = value)
						}

						arguments.assertOne {
							assertAt(9..14)
							assertEquals(expected = emptyList(), actual = directives)

							nameNode.assert {
								assertAt(9..11)
								assertEquals(expected = "id", actual = value)
							}
						}

						selectionSet.assert {
							assertAt(16..38)

							selections.assertMany(2) {
								get(0).assertOf<GFieldSelection> {
									assertAt(22..24)
									assertNull(aliasNode)
									assertEquals(expected = emptyList(), actual = arguments)
									assertEquals(expected = emptyList(), actual = directives)
									assertNull(selectionSet)

									nameNode.assert {
										assertAt(22..24)
										assertEquals(expected = "id", actual = value)
									}
								}

								get(1).assertOf<GFieldSelection> {
									assertAt(30..34)
									assertNull(aliasNode)
									assertEquals(expected = emptyList(), actual = arguments)
									assertEquals(expected = emptyList(), actual = directives)
									assertNull(selectionSet)

									nameNode.assert {
										assertAt(30..34)
										assertEquals(expected = "name", actual = value)
									}
								}
							}
						}
					}
				}
			}
		}
	}

	@Test
	fun testCreatesAstFromNamelessQueryWithoutVariables() {
		val document = parseDocument(
			"""
			|query {
			|  node {
			|    id
			|  }
			|}
			|
		""",
		)

		document.assert {
			assertAt(0..30)

			definitions.assertOneOf<GOperationDefinition> {
				assertAt(0..29)
				assertEquals(expected = GOperationType.query, actual = type)
				assertNull(name)
				assertEquals(expected = emptyList(), actual = variableDefinitions)
				assertEquals(expected = emptyList(), actual = directives)

				selectionSet.assert {
					assertAt(6..29)

					selections.assertOneOf<GFieldSelection> {
						assertAt(10..27)
						assertNull(aliasNode)
						assertEquals(expected = emptyList(), actual = arguments)
						assertEquals(expected = emptyList(), actual = directives)

						nameNode.assert {
							assertAt(10..14)
							assertEquals(expected = "node", actual = value)
						}

						selectionSet.assert {
							assertAt(15..27)

							selections.assertOneOf<GFieldSelection> {
								assertAt(21..23)
								assertNull(aliasNode)
								assertEquals(expected = emptyList(), actual = arguments)
								assertEquals(expected = emptyList(), actual = directives)
								assertNull(selectionSet)

								nameNode.assert {
									assertAt(21..23)
									assertEquals(expected = "id", actual = value)
								}
							}
						}
					}
				}
			}
		}
	}

	// FIXME experimental
// 	@Test
// 	fun testAcceptsFragmentDefinedVariables() {
// 		parseDocument("fragment a(\$v: Boolean = false) on t { f(v: \$v) }")
// 	}

	@Test
	fun testContainsReferencesToSource() {
		val source = object : GDocumentSource.Parsable {
			override val content = "{ id }"
			override val name = "custom"
		}
		val document = GDocument.parse(source).valueWithoutErrorsOrThrow()
		assertSame(expected = source, actual = document.origin?.source)
	}

	@Test
	fun testParsesNullValue() {
		parseValue("null").assertOf<GNullValue> {
			assertAt(0..4)
		}
	}

	// `EnumValue : Name but not true or false or null` excludes the three reserved names from *enum values* only.
	// In the value position they keep their own productions, so an argument value of `true` stays a Boolean literal
	// rather than becoming an enum value or a syntax error.
	// https://spec.graphql.org/draft/#EnumValue
	@Test
	fun testParsesReservedNamesInValuePositionAsLiterals() {
		parseValue("true").assertOf<GBooleanValue> {
			assertTrue(value)
		}

		parseValue("false").assertOf<GBooleanValue> {
			assertFalse(value)
		}

		parseValue("null").assertOf<GNullValue> { }

		val document = parseDocument("{ field(argument: true) }")
		val operation = document.definitions.single() as GOperationDefinition
		val field = operation.selectionSet.selections.single() as GFieldSelection

		field.arguments.single().value.assertOf<GBooleanValue> {
			assertTrue(value)
		}
	}

	@Test
	fun testParsesListValues() {
		parseValue("""[123 "abc"]""").assertOf<GListValue> {
			assertAt(0..11)

			elements.assertMany(2) {
				get(0).assertOf<GIntValue> {
					assertAt(1..4)
					assertEquals(expected = "123", actual = value)
				}

				get(1).assertOf<GStringValue> {
					assertAt(5..10)
					assertEquals(expected = "abc", actual = value)
					assertFalse(isBlock)
				}
			}
		}
	}

	@Test
	fun testParsesBlockString() {
		parseValue("[\"\"\"long\"\"\" \"short\"]").assertOf<GListValue> {
			assertAt(0..20)

			elements.assertMany(2) {
				get(0).assertOf<GStringValue> {
					assertAt(1..11)
					assertEquals(expected = "long", actual = value)
					assertTrue(isBlock)
				}

				get(1).assertOf<GStringValue> {
					assertAt(12..19)
					assertEquals(expected = "short", actual = value)
					assertFalse(isBlock)
				}
			}
		}
	}

	@Test
	fun testParsesWellKnownTypes() {
		parseTypeReference("String").assertOf<GNamedTypeRef> {
			assertAt(0..6)

			nameNode.assert {
				assertAt(0..6)
				assertEquals(expected = "String", actual = value)
			}
		}
	}

	@Test
	fun testParsesCustomTypes() {
		parseTypeReference("MyType").assertOf<GNamedTypeRef> {
			assertAt(0..6)

			nameNode.assert {
				assertAt(0..6)
				assertEquals(expected = "MyType", actual = value)
			}
		}
	}

	@Test
	fun testParsesListTypes() {
		parseTypeReference("[MyType]").assertOf<GListTypeRef> {
			assertAt(0..8)

			elementType.assertOf<GNamedTypeRef> {
				assertAt(1..7)

				nameNode.assert {
					assertAt(1..7)
					assertEquals(expected = "MyType", actual = value)
				}
			}
		}
	}

	@Test
	fun testParsesNonNullTypes() {
		parseTypeReference("MyType!").assertOf<GNonNullTypeRef> {
			assertAt(0..7)

			nullableRef.assertOf<GNamedTypeRef> {
				assertAt(0..6)

				nameNode.assert {
					assertAt(0..6)
					assertEquals(expected = "MyType", actual = value)
				}
			}
		}
	}

	// The production consumes at most one `!`, never a second: `MyType!!` is a syntax error rather than a doubly
	// wrapped reference the model would otherwise have to reject.
	// https://spec.graphql.org/draft/#NonNullType
	@Test
	fun testDoubleBangIsASyntaxError() {
		assertTrue(GTypeRef.parse("MyType!!", name = "<test>").errors.isNotEmpty())
	}

	@Test
	fun testParsesNestedTypes() {
		parseTypeReference("[MyType!]").assertOf<GListTypeRef> {
			assertAt(0..9)

			elementType.assertOf<GNonNullTypeRef> {
				assertAt(1..8)

				nullableRef.assertOf<GNamedTypeRef> {
					assertAt(1..7)

					nameNode.assert {
						assertAt(1..7)
						assertEquals(expected = "MyType", actual = value)
					}
				}
			}
		}
	}

	@Test
	fun testProducesCorrectLineNumber() {
		val ast = assertAst(
			"""
		|
		|# foo
		|scalar Test
		""",
		)
		assertEquals(expected = 3, actual = (ast.definitions.first() as GScalarType).nameNode.origin?.line)
	}

	@Test
	fun testProducesCorrectLineNumberAfterBlockString() {
		val ast = assertAst(
			"""
		|
		|# foo
		|""${'"'}
		|description
		|line
		|line
		|""${'"'}
		|scalar Test
		""",
		)
		assertEquals(expected = 8, actual = (ast.definitions.first() as GScalarType).nameNode.origin?.line)
	}

	// A field's [GFieldSelection.alias] overrides its response key while [GFieldSelection.name] keeps naming the
	// underlying field; two sibling selections of the same field may carry independent aliases, and a field at the
	// top level of an operation may be aliased too, exactly like a nested one.
	// https://spec.graphql.org/draft/#sec-Field-Alias
	@Test
	fun testFieldAliasOverridesResponseKeyIndependentlyOfName() {
		val nested = parseDocument("{ user(id: 4) { smallPic: profilePic(size: 64) bigPic: profilePic(size: 1024) } }")
		val user = nested.definitions.single().asOperation().selectionSet.selections.single().asFieldSelection()
		val (small, big) = user.selectionSet!!.selections.map { it.asFieldSelection() }

		assertEquals(expected = "smallPic", actual = small.alias)
		assertEquals(expected = "profilePic", actual = small.name)
		assertEquals(expected = "bigPic", actual = big.alias)
		assertEquals(expected = "profilePic", actual = big.name)

		val topLevel = parseDocument("{ zuck: user(id: 4) { id } }")
		val zuck = topLevel.definitions.single().asOperation().selectionSet.selections.single().asFieldSelection()
		assertEquals(expected = "zuck", actual = zuck.alias)
		assertEquals(expected = "user", actual = zuck.name)
	}

	// "Directives may be provided in a specific syntactic order which may have semantic interpretation" — the parser
	// must therefore preserve source order verbatim rather than sorting or otherwise normalising it.
	// https://spec.graphql.org/draft/#sec-Language.Directives.Directive-Order-Is-Significant
	@Test
	fun testDirectiveOrderIsPreservedVerbatim() {
		val forward = parseDocument("{ f @b @a }").definitions.single().asOperation()
			.selectionSet.selections.single().asFieldSelection()
		assertEquals(expected = listOf("b", "a"), actual = forward.directives.map { it.name })

		val backward = parseDocument("{ f @a @b }").definitions.single().asOperation()
			.selectionSet.selections.single().asFieldSelection()
		assertEquals(expected = listOf("a", "b"), actual = backward.directives.map { it.name })
	}

	// `Selection : Field | FragmentSpread | InlineFragment` — a single SelectionSet may mix all three kinds and must
	// preserve their relative source order.
	// https://spec.graphql.org/draft/#Selection
	@Test
	fun testSelectionSetAllowsMixedFieldFragmentSpreadAndInlineFragment() {
		val document = parseDocument("{ f ...Frag ... on T { g } } fragment Frag on T { h }")
		val selections = document.definitions.first().asOperation().selectionSet.selections

		assertEquals(expected = 3, actual = selections.size)
		assertTrue(selections[0] is GFieldSelection, "First selection must be a field.")
		assertTrue(selections[1] is GFragmentSelection, "Second selection must be a fragment spread.")
		assertTrue(selections[2] is GInlineFragmentSelection, "Third selection must be an inline fragment.")
	}

	private fun parseDocument(content: String, name: String = "<test>"): GDocument = GDocument.parse(content.trimMargin(), name = name).valueWithoutErrorsOrThrow()

	private fun parseTypeReference(content: String, name: String = "<test>"): GTypeRef =
		GTypeRef.parse(content.trimMargin(), name = name).valueWithoutErrorsOrThrow()

	private fun parseValue(content: String, name: String = "<test>"): GValue = GValue.parse(content.trimMargin(), name = name).valueWithoutErrorsOrThrow()
}
