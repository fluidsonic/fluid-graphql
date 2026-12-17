package testing

import io.fluidsonic.graphql.GCustomScalarType
import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GIntValue
import io.fluidsonic.graphql.GNode
import io.fluidsonic.graphql.GObjectType
import io.fluidsonic.graphql.GSchemaDefinition
import io.fluidsonic.graphql.GUnionType
import kotlin.test.Test
import kotlin.test.assertEquals

// https://github.com/graphql/graphql-js/blob/master/src/language/__tests__/schema-parser-test.ts
class AstSchemaParsingTests {

	@Test
	fun testAcceptsInterface() {
		assertAst(
			"""
			|interface Hello {
			|  world: String
			|}
		""",
		) {
			document(0..35) {
				interfaceTypeDefinition(0..35) {
					name(10..15) { "Hello" }
					field(20..33) {
						name(20..25) { "world" }
						type {
							name(27..33) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsObject() {
		assertAst(
			"""
			|type Hello {
			|  world: String
			|}
		""",
		) {
			document(0..30) {
				objectTypeDefinition(0..30) {
					name(5..10) { "Hello" }
					field(15..28) {
						name(15..20) { "world" }
						type {
							name(22..28) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsInputObject() {
		assertAst(
			"""
			|input Hello {
			|  world: String
			|}
		""",
		) {
			document(0..31) {
				inputObjectTypeDefinition(0..31) {
					name(6..11) { "Hello" }
					argument(16..29) {
						name(16..21) { "world" }
						type {
							name(23..29) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsFieldWithArgument() {
		assertAst(
			"""
			|type Hello {
			|  world(flag: Boolean): String
			|}
		""",
		) {
			document(0..45) {
				objectTypeDefinition(0..45) {
					name(5..10) { "Hello" }
					field(15..43) {
						name(15..20) { "world" }
						argument(21..34) {
							name(21..25) { "flag" }
							type {
								name(27..34) { "Boolean" }
							}
						}
						type {
							name(37..43) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsFieldWithArgumentAndDefaultValue() {
		assertAst(
			"""
			|type Hello {
			|  world(flag: Boolean = true): String
			|}
		""",
		) {
			document(0..52) {
				objectTypeDefinition(0..52) {
					name(5..10) { "Hello" }
					field(15..50) {
						name(15..20) { "world" }
						argument(21..41) {
							name(21..25) { "flag" }
							type {
								name(27..34) { "Boolean" }
							}
							defaultValue {
								boolean(37..41) { true }
							}
						}
						type {
							name(44..50) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsFieldWithListArgument() {
		assertAst(
			"""
			|type Hello {
			|  world(things: [String]): String
			|}
		""",
		) {
			document(0..48) {
				objectTypeDefinition(0..48) {
					name(5..10) { "Hello" }
					field(15..46) {
						name(15..20) { "world" }
						argument(21..37) {
							name(21..27) { "things" }
							type {
								list(29..37) {
									name(30..36) { "String" }
								}
							}
						}
						type {
							name(40..46) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsFieldWithTwoArguments() {
		assertAst(
			"""
			|type Hello {
			|  world(argOne: Boolean, argTwo: Int): String
			|}
		""",
		) {
			document(0..60) {
				objectTypeDefinition(0..60) {
					name(5..10) { "Hello" }
					field(15..58) {
						name(15..20) { "world" }
						argument(21..36) {
							name(21..27) { "argOne" }
							type {
								name(29..36) { "Boolean" }
							}
						}
						argument(38..49) {
							name(38..44) { "argTwo" }
							type {
								name(46..49) { "Int" }
							}
						}
						type {
							name(52..58) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsTypeWithDescription() {
		assertAst(
			"""
			|"Description"
			|type Hello {
			|  world: String
			|}
		""",
		) {
			document(0..44) {
				objectTypeDefinition(0..44) {
					description(0..13) { "Description" }
					name(19..24) { "Hello" }
					field(29..42) {
						name(29..34) { "world" }
						type {
							name(36..42) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsTypeWithMultiLineDescriptionAndCommentInBetween() {
		assertAst(
			"""
			|""${'"'}
			|Description
			|""${'"'}
			|# Even with comments between them
			|type Hello {
			|  world: String
			|}
		""",
		) {
			document(0..84) {
				objectTypeDefinition(0..84) {
					description(0..19, isBlock = true) { "Description" }
					name(59..64) { "Hello" }
					field(69..82) {
						name(69..74) { "world" }
						type {
							name(76..82) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsSchemaWithDescription() {
		assertAst(
			"""
			|"Description"
            |schema {
            |  query: Foo
            |}
		""",
		) {
			document(0..37) {
				schemaDefinition(0..37) {
					description(0..13) { "Description" }
					query(25..35) {
						typeRef(32..35) { "Foo" }
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsNonNullTypeReference() {
		assertAst(
			"""
			|type Hello {
			|  world: String!
			|}
		""",
		) {
			document(0..31) {
				objectTypeDefinition(0..31) {
					name(5..10) { "Hello" }
					field(15..29) {
						name(15..20) { "world" }
						type {
							nonNull(22..29) {
								name(22..28) { "String" }
							}
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsInterfaceInheritingInterface() {
		assertAst("interface Hello implements World { field: String }") {
			document(0..50) {
				interfaceTypeDefinition(0..50) {
					name(10..15) { "Hello" }
					inherits(27..32) { "World" }
					field(35..48) {
						name(35..40) { "field" }
						type {
							name(42..48) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsObjectImplementingInterface() {
		assertAst("type Hello implements World { field: String }") {
			document(0..45) {
				objectTypeDefinition(0..45) {
					name(5..10) { "Hello" }
					implements(22..27) { "World" }
					field(30..43) {
						name(30..35) { "field" }
						type {
							name(37..43) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsInterfaceImplementingMultipleInterfaces() {
		assertAst("interface Hello implements Wo & rld { field: String }") {
			document(0..53) {
				interfaceTypeDefinition(0..53) {
					name(10..15) { "Hello" }
					inherits(27..29) { "Wo" }
					inherits(32..35) { "rld" }
					field(38..51) {
						name(38..43) { "field" }
						type {
							name(45..51) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsObjectImplementingMultipleInterfaces() {
		assertAst("type Hello implements Wo & rld { field: String }") {
			document(0..48) {
				objectTypeDefinition(0..48) {
					name(5..10) { "Hello" }
					implements(22..24) { "Wo" }
					implements(27..30) { "rld" }
					field(33..46) {
						name(33..38) { "field" }
						type {
							name(40..46) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsInterfaceImplementingMultipleInterfacesWithLeadingAmpersand() {
		assertAst("interface Hello implements & Wo & rld { field: String }") {
			document(0..55) {
				interfaceTypeDefinition(0..55) {
					name(10..15) { "Hello" }
					inherits(29..31) { "Wo" }
					inherits(34..37) { "rld" }
					field(40..53) {
						name(40..45) { "field" }
						type {
							name(47..53) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsObjectImplementingMultipleInterfacesWithLeadingAmpersand() {
		assertAst("type Hello implements & Wo & rld { field: String }") {
			document(0..50) {
				objectTypeDefinition(0..50) {
					name(5..10) { "Hello" }
					implements(24..26) { "Wo" }
					implements(29..32) { "rld" }
					field(35..48) {
						name(35..40) { "field" }
						type {
							name(42..48) { "String" }
						}
					}
				}
			}
		}
	}

	@Test
	fun testAcceptsEnum() {
		assertAst("enum Hello { WORLD }") {
			document(0..20) {
				enumTypeDefinition(0..20) {
					name(5..10) { "Hello" }
					value(13..18) { "WORLD" }
				}
			}
		}
	}

	@Test
	fun testAcceptsEnumWithTwoValue() {
		assertAst("enum Hello { WO, RLD }") {
			document(0..22) {
				enumTypeDefinition(0..22) {
					name(5..10) { "Hello" }
					value(13..15) { "WO" }
					value(17..20) { "RLD" }
				}
			}
		}
	}

	@Test
	fun testAcceptsUnion() {
		assertAst("union Hello = World") {
			document(0..19) {
				unionTypeDefinition(0..19) {
					name(6..11) { "Hello" }
					possibleType(14..19) { "World" }
				}
			}
		}
	}

	@Test
	fun testAcceptsUnionWithTwoTypes() {
		assertAst("union Hello = Wo | Rld") {
			document(0..22) {
				unionTypeDefinition(0..22) {
					name(6..11) { "Hello" }
					possibleType(14..16) { "Wo" }
					possibleType(19..22) { "Rld" }
				}
			}
		}
	}

	@Test
	fun testAcceptsUnionWithTwoTypesAndLeadingPipe() {
		assertAst("union Hello = | Wo | Rld") {
			document(0..24) {
				unionTypeDefinition(0..24) {
					name(6..11) { "Hello" }
					possibleType(16..18) { "Wo" }
					possibleType(21..24) { "Rld" }
				}
			}
		}
	}

	@Test
	fun testAcceptsScalar() {
		assertAst("scalar Hello") {
			document(0..12) {
				scalarTypeDefinition(0..12) {
					name(7..12) { "Hello" }
				}
			}
		}
	}

	@Test
	fun testAcceptsDirective() {
		assertAst("directive @foo on OBJECT | INTERFACE") {
			document(0..36) {
				directiveDefinition(0..36) {
					name(11..14) { "foo" }
					location(18..24) { "OBJECT" }
					location(27..36) { "INTERFACE" }
				}
			}
		}
	}

	@Test
	fun testAcceptsRepeatableDirective() {
		assertAst("directive @foo repeatable on OBJECT | INTERFACE") {
			document(0..47) {
				directiveDefinition(0..47) {
					name(11..14) { "foo" }
					repeatable()
					location(29..35) { "OBJECT" }
					location(38..47) { "INTERFACE" }
				}
			}
		}
	}

	// Alternative 2 of `ObjectTypeDefinition` — `Description? type Name ImplementsInterfaces? DirectivesConst?` with no
	// `FieldsDefinition` — parses, and is refused later by §3.6.1 rather than by the grammar. graphql@17.0.2 accepts the
	// same input.
	// https://spec.graphql.org/draft/#ObjectTypeDefinition
	@Test
	fun testAcceptsObjectTypeWithoutFieldsDefinition() {
		assertAst("type Hello") {
			document(0..10) {
				objectTypeDefinition(0..10) {
					name(5..10) { "Hello" }
				}
			}
		}
	}

	// `UnionMemberTypes` is optional and its absence is legal: `union Hello` parses with no members, and the empty case
	// is caught by §3.8.1 instead. graphql@17.0.2 accepts the same input.
	// https://spec.graphql.org/draft/#UnionTypeDefinition
	// https://spec.graphql.org/draft/#UnionMemberTypes
	@Test
	fun testAcceptsUnionWithoutMemberTypes() {
		assertAst("union Hello") {
			document(0..11) {
				unionTypeDefinition(0..11) {
					name(6..11) { "Hello" }
				}
			}
		}
	}

	// A member-less union must not swallow a following brace — there is no `{` anywhere in `UnionTypeDefinition`, so the
	// brace can only open the next definition. graphql@17.0.2 prints the same two-definition result. Mirrors
	// `testDirectivesOnlySchemaExtensionDoesNotConsumeAFollowingBrace`.
	// https://spec.graphql.org/draft/#UnionTypeDefinition
	@Test
	fun testUnionTypeDefinitionDoesNotConsumeAFollowingBrace() {
		val document = GDocument.parse("union U\n{ x }").valueWithoutErrorsOrThrow()

		assertEquals(
			actual = document.definitions.map { it::class.simpleName },
			expected = listOf("GUnionType", "GOperationDefinition"),
			message = "A member-less union definition must not consume a following brace block.",
		)

		val union = document.definitions.first() as GUnionType
		assertEquals(actual = union.name, expected = "U")
		assertEquals(actual = union.possibleTypes.map { it.name }, expected = emptyList())
	}

	// The `Description?` slot of `ScalarTypeDefinition` together with its trailing `DirectivesConst?`. Asserted on
	// properties rather than through the AST builder, which cannot express directives.
	// https://spec.graphql.org/draft/#ScalarTypeDefinition
	@Test
	fun testAcceptsScalarWithDescriptionAndDirective() {
		val document = GDocument.parse("\"Description\" scalar Hello @onScalar").valueWithoutErrorsOrThrow()
		val scalar = document.definitions.single() as GCustomScalarType

		assertEquals(actual = scalar.name, expected = "Hello")
		assertEquals(actual = scalar.description, expected = "Description")
		assertEquals(actual = scalar.descriptionNode?.isBlock, expected = false)
		assertEquals(actual = scalar.directives.map { it.name }, expected = listOf("onScalar"))
	}

	// Every slot of `FieldDefinition : Description? Name ArgumentsDefinition? : Type DirectivesConst?` in one input,
	// including an argument that itself carries a `DefaultValue` and a `DirectivesConst`. Asserted on properties rather
	// than through the AST builder, which can express neither directives nor an integer default value.
	// https://spec.graphql.org/draft/#FieldDefinition
	// https://spec.graphql.org/draft/#InputValueDefinition
	@Test
	fun testAcceptsFieldDefinitionWithDescriptionAndDirective() {
		val document = GDocument.parse("type Foo { \"d\" f(a: Int = 1 @x): [Int!]! @y }").valueWithoutErrorsOrThrow()
		val field = (document.definitions.single() as GObjectType).fieldDefinitions.single()

		assertEquals(actual = field.name, expected = "f")
		assertEquals(actual = field.description, expected = "d")
		assertEquals(actual = field.directives.map { it.name }, expected = listOf("y"))
		assertEquals(actual = GNode.print(field.type), expected = "[Int!]!")

		val argument = field.argumentDefinitions.single()
		assertEquals(actual = argument.name, expected = "a")
		assertEquals(actual = (argument.defaultValue as GIntValue).value, expected = "1")
		assertEquals(actual = argument.directives.map { it.name }, expected = listOf("x"))
	}

	// The `DirectivesConst?` slot of `SchemaDefinition`, pinned at parse level rather than only through validation.
	// https://spec.graphql.org/draft/#SchemaDefinition
	@Test
	fun testAcceptsSchemaDefinitionWithDirectives() {
		val document = GDocument.parse("schema @foo { query: Q }").valueWithoutErrorsOrThrow()
		val schema = document.definitions.single() as GSchemaDefinition

		assertEquals(actual = schema.directives.map { it.name }, expected = listOf("foo"))
		assertEquals(
			actual = schema.operationTypeDefinitions.map { it.operationType.name to it.type.name },
			expected = listOf("query" to "Q"),
		)
	}

	@Test
	fun testAcceptsKitchenSinkSchema() {
		assertAst(kitchenSinkSchema)
	}
}
