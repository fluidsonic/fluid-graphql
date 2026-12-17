package testing

import io.fluidsonic.graphql.FragmentSelectionPossibilityRule
import kotlin.test.Test

// GraphQL Spec — Fragment Spread Is Possible
// https://spec.graphql.org/draft/#sec-Fragment-Spread-Is-Possible
// https://spec.graphql.org/draft/#sec-Fragment-Spread-Is-Possible.Formal-Specification
// https://spec.graphql.org/draft/#sec-Fragment-Spread-Is-Possible.Explanatory-Text
class Sec5_5_7_FragmentSpreadIsPossibleTests {

	@Test
	fun testAcceptsSpreadOnSameObject() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = emptyList(),
			document = """
				|{ dog { ...dogFrag } }
				|fragment dogFrag on Dog { name }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	// Example № 160's shape: an *abstract* fragment type spread where the parent type is an *object* that implements it.
	// The parent must be `Dog` rather than `Pet` — spreading `Pet` into a `Pet` scope is the abstract-in-abstract case
	// with identical types, which the rule can accept without ever consulting the object's interface list.
	// https://spec.graphql.org/draft/#sec-Abstract-Spreads-in-Object-Scope
	@Test
	fun testAcceptsSpreadOnImplementedInterface() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = emptyList(),
			document = """
				|{ dog { ...petFrag } }
				|fragment petFrag on Pet { name }
			""",
			schema = """
				|type Query { dog: Dog }
				|interface Pet { name: String }
				|type Dog implements Pet { name: String }
			""",
		)
	}

	@Test
	fun testAcceptsObjectSpreadOnUnion() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = emptyList(),
			document = """
				|{ catOrDog { ...dogFrag } }
				|fragment dogFrag on Dog { name }
			""",
			schema = """
				|type Query { catOrDog: CatOrDog }
				|type Cat { name: String }
				|type Dog { name: String }
				|union CatOrDog = Cat | Dog
			""",
		)
	}

	@Test
	fun testRejectsSpreadOnDifferentObject() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = listOf(
				"""
				Fragment 'catFrag' on 'Cat' will never match the unrelated type 'Dog'.

				<document>:1:12
				1 | { dog { ...catFrag } }
				  |            ^
				2 | fragment catFrag on Cat { name }

				<document>:2:21
				1 | { dog { ...catFrag } }
				2 | fragment catFrag on Cat { name }
				  |                     ^

				<document>:3:6
				2 | interface Pet { name: String }
				3 | type Cat { name: String }
				  |      ^
				4 | type Dog { name: String }

				<document>:4:6
				3 | type Cat { name: String }
				4 | type Dog { name: String }
				  |      ^
				5 | union CatOrDog = Cat | Dog
			""",
			),
			document = """
				|{ dog { ...catFrag } }
				|fragment catFrag on Cat { name }
			""",
			schema = """
				|type Query { dog: Dog }
				|interface Pet { name: String }
				|type Cat { name: String }
				|type Dog { name: String }
				|union CatOrDog = Cat | Dog
			""",
		)
	}

	@Test
	fun testAcceptsInlineFragmentOnSameObject() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = emptyList(),
			document = """
				|{ dog { ... on Dog { name } } }
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	// Example № 158 — an inline object spread whose parent scope is a *fragment definition's* type condition rather
	// than a field's type. `testAcceptsInlineFragmentOnSameObject` above only covers the field-parent case.
	// https://spec.graphql.org/draft/#sec-Object-Spreads-in-Object-Scope
	@Test
	fun testAcceptsInlineObjectSpreadOnSameObjectInFragmentScope() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = emptyList(),
			document = """
				|{ dog { ...dogFragment } }
				|fragment dogFragment on Dog { ... on Dog { barkVolume } }
			""",
			schema = CAT_OR_DOG_SCHEMA,
		)
	}

	// Counter Example № 159.
	// https://spec.graphql.org/draft/#sec-Object-Spreads-in-Object-Scope
	@Test
	fun testRejectsInlineObjectSpreadOnDifferentObject() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = listOf(
				"""
					Inline fragment on 'Cat' will never match the unrelated type 'Dog'.

					<document>:2:50
					1 | { dog { ...catInDogFragmentInvalid } }
					2 | fragment catInDogFragmentInvalid on Dog { ... on Cat { meowVolume } }
					  |                                                  ^

					<document>:4:6
					3 | type Cat { name: String, meowVolume: Int }
					4 | type Dog { name: String, barkVolume: Int }
					  |      ^
					5 | type Human { name: String }

					<document>:3:6
					2 | interface Pet { name: String }
					3 | type Cat { name: String, meowVolume: Int }
					  |      ^
					4 | type Dog { name: String, barkVolume: Int }
				""",
			),
			document = """
				|{ dog { ...catInDogFragmentInvalid } }
				|fragment catInDogFragmentInvalid on Dog { ... on Cat { meowVolume } }
			""",
			schema = CAT_OR_DOG_SCHEMA,
		)
	}

	// Example № 161 — the accept is required even though `catOrDogNameFragment`'s body can never match a `Dog`: only
	// the *declaration* is considered, and `CatOrDog` does include `Dog`.
	// https://spec.graphql.org/draft/#sec-Abstract-Spreads-in-Object-Scope
	@Test
	fun testAcceptsUnionSpreadOnMemberObject() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = emptyList(),
			document = """
				|{ dog { ...unionWithObjectFragment } }
				|fragment catOrDogNameFragment on CatOrDog { ... on Cat { meowVolume } }
				|fragment unionWithObjectFragment on Dog { ...catOrDogNameFragment }
			""",
			schema = CAT_OR_DOG_SCHEMA,
		)
	}

	// https://spec.graphql.org/draft/#sec-Abstract-Spreads-in-Object-Scope
	@Test
	fun testRejectsUnionSpreadOnNonMemberObject() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = listOf(
				"""
					Fragment 'catOrDogFrag' on 'CatOrDog' will never match the unrelated type 'Human'.

					<document>:1:14
					1 | { human { ...catOrDogFrag } }
					  |              ^
					2 | fragment catOrDogFrag on CatOrDog { __typename }

					<document>:2:26
					1 | { human { ...catOrDogFrag } }
					2 | fragment catOrDogFrag on CatOrDog { __typename }
					  |                          ^

					<document>:6:7
					5 | type Human { name: String }
					6 | union CatOrDog = Cat | Dog
					  |       ^

					<document>:5:6
					4 | type Dog { name: String, barkVolume: Int }
					5 | type Human { name: String }
					  |      ^
					6 | union CatOrDog = Cat | Dog
				""",
			),
			document = """
				|{ human { ...catOrDogFrag } }
				|fragment catOrDogFrag on CatOrDog { __typename }
			""",
			schema = CAT_OR_DOG_SCHEMA,
		)
	}

	// https://spec.graphql.org/draft/#sec-Abstract-Spreads-in-Object-Scope
	@Test
	fun testRejectsInterfaceSpreadOnNonImplementingObject() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = listOf(
				"""
					Fragment 'petFrag' on 'Pet' will never match the unrelated type 'Human'.

					<document>:1:14
					1 | { human { ...petFrag } }
					  |              ^
					2 | fragment petFrag on Pet { name }

					<document>:2:21
					1 | { human { ...petFrag } }
					2 | fragment petFrag on Pet { name }
					  |                     ^

					<document>:2:11
					1 | type Query { dog: Dog human: Human }
					2 | interface Pet { name: String }
					  |           ^
					3 | type Cat { name: String, meowVolume: Int }

					<document>:5:6
					4 | type Dog { name: String, barkVolume: Int }
					5 | type Human { name: String }
					  |      ^
					6 | union CatOrDog = Cat | Dog
				""",
			),
			document = """
				|{ human { ...petFrag } }
				|fragment petFrag on Pet { name }
			""",
			schema = CAT_OR_DOG_SCHEMA,
		)
	}

	// https://spec.graphql.org/draft/#sec-Object-Spreads-in-Abstract-Scope
	@Test
	fun testAcceptsObjectInlineSpreadInInterfaceScope() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = emptyList(),
			document = """
				|{ pet { ...petFragment } }
				|fragment petFragment on Pet { name ... on Dog { barkVolume } }
			""",
			schema = PET_SENTIENT_SCHEMA,
		)
	}

	// https://spec.graphql.org/draft/#sec-Object-Spreads-in-Abstract-Scope
	@Test
	fun testRejectsObjectInlineSpreadInNonImplementedInterfaceScope() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = listOf(
				"""
					Inline fragment on 'Dog' will never match the unrelated type 'Sentient'.

					<document>:2:48
					1 | { sentient { ...sentientFragment } }
					2 | fragment sentientFragment on Sentient { ... on Dog { barkVolume } }
					  |                                                ^

					<document>:3:11
					2 | interface Pet { name: String }
					3 | interface Sentient { name: String }
					  |           ^
					4 | type Dog implements Pet { name: String, barkVolume: Int }

					<document>:4:6
					3 | interface Sentient { name: String }
					4 | type Dog implements Pet { name: String, barkVolume: Int }
					  |      ^
					5 | type Cat implements Pet { name: String, meowVolume: Int }
				""",
			),
			document = """
				|{ sentient { ...sentientFragment } }
				|fragment sentientFragment on Sentient { ... on Dog { barkVolume } }
			""",
			schema = PET_SENTIENT_SCHEMA,
		)
	}

	// https://spec.graphql.org/draft/#sec-Object-Spreads-in-Abstract-Scope
	@Test
	fun testRejectsObjectInlineSpreadInNonMemberUnionScope() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = listOf(
				"""
					Inline fragment on 'Cat' will never match the unrelated type 'HumanOrAlien'.

					<document>:2:56
					1 | { humanOrAlien { ...humanOrAlienFragment } }
					2 | fragment humanOrAlienFragment on HumanOrAlien { ... on Cat { meowVolume } }
					  |                                                        ^

					<document>:8:7
					7 | type Alien implements Sentient { name: String }
					8 | union HumanOrAlien = Human | Alien
					  |       ^

					<document>:5:6
					4 | type Dog implements Pet { name: String, barkVolume: Int }
					5 | type Cat implements Pet { name: String, meowVolume: Int }
					  |      ^
					6 | type Human implements Sentient { name: String }
				""",
			),
			document = """
				|{ humanOrAlien { ...humanOrAlienFragment } }
				|fragment humanOrAlienFragment on HumanOrAlien { ... on Cat { meowVolume } }
			""",
			schema = PET_SENTIENT_SCHEMA,
		)
	}

	// Example № 164 — `Pet` and `DogOrHuman` share the possible type `Dog`.
	// https://spec.graphql.org/draft/#sec-Abstract-Spreads-in-Abstract-Scope
	@Test
	fun testAcceptsAbstractSpreadWithIntersectingPossibleTypes() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = emptyList(),
			document = """
				|{ pet { ...unionWithInterface } }
				|fragment unionWithInterface on Pet { ...dogOrHumanFragment }
				|fragment dogOrHumanFragment on DogOrHuman { ... on Dog { barkVolume } }
			""",
			schema = """
				|type Query { pet: Pet }
				|interface Pet { name: String }
				|type Dog implements Pet { name: String, barkVolume: Int }
				|type Human { name: String }
				|union DogOrHuman = Dog | Human
			""",
		)
	}

	// Counter Example № 165 — `Pet` and `Sentient` have no possible type in common.
	// https://spec.graphql.org/draft/#sec-Abstract-Spreads-in-Abstract-Scope
	@Test
	fun testRejectsAbstractSpreadWithNoIntersectingPossibleTypes() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = listOf(
				"""
					Fragment 'sentientFragment' on 'Sentient' will never match the unrelated type 'Pet'.

					<document>:2:48
					1 | { pet { ...nonIntersectingInterfaces } }
					2 | fragment nonIntersectingInterfaces on Pet { ...sentientFragment }
					  |                                                ^
					3 | fragment sentientFragment on Sentient { name }

					<document>:3:30
					2 | fragment nonIntersectingInterfaces on Pet { ...sentientFragment }
					3 | fragment sentientFragment on Sentient { name }
					  |                              ^

					<document>:3:11
					2 | interface Pet { name: String }
					3 | interface Sentient { name: String }
					  |           ^
					4 | type Dog implements Pet { name: String }

					<document>:2:11
					1 | type Query { pet: Pet }
					2 | interface Pet { name: String }
					  |           ^
					3 | interface Sentient { name: String }
				""",
			),
			document = """
				|{ pet { ...nonIntersectingInterfaces } }
				|fragment nonIntersectingInterfaces on Pet { ...sentientFragment }
				|fragment sentientFragment on Sentient { name }
			""",
			schema = """
				|type Query { pet: Pet }
				|interface Pet { name: String }
				|interface Sentient { name: String }
				|type Dog implements Pet { name: String }
				|type Human implements Sentient { name: String }
			""",
		)
	}

	// An abstract type always overlaps itself, even where the schema declares no object type implementing it and the
	// possible-type intersection is therefore empty. graphql-js short-circuits on identical types before intersecting
	// (`doTypesOverlap`: `if (typeA === typeB) return true`), and this pins the same.
	// https://spec.graphql.org/draft/#sec-Abstract-Spreads-in-Abstract-Scope
	@Test
	fun testAcceptsSpreadOfInterfaceIntoItsOwnScopeWithoutImplementors() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = emptyList(),
			document = """
				|{ pet { ...petFrag } }
				|fragment petFrag on Pet { name }
			""",
			schema = """
				|type Query { pet: Pet }
				|interface Pet { name: String }
			""",
		)
	}

	// https://spec.graphql.org/draft/#sec-Abstract-Spreads-in-Abstract-Scope
	@Test
	fun testAcceptsInlineFragmentOnItsOwnInterfaceWithoutImplementors() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = emptyList(),
			document = """
				|{ pet { ... on Pet { name } } }
			""",
			schema = """
				|type Query { pet: Pet }
				|interface Pet { name: String }
			""",
		)
	}

	// Example № 166's intent: `Resource` implements `Node`, and `Page` gives the pair a shared possible type.
	// https://spec.graphql.org/draft/#sec-Abstract-Spreads-in-Abstract-Scope.Interface-Spreads-in-Implemented-Interface-Scope
	@Test
	fun testAcceptsInterfaceSpreadIntoImplementedInterfaceScope() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = emptyList(),
			document = """
				|{ node { ...interfaceWithInterface } }
				|fragment interfaceWithInterface on Node { ...resourceFragment }
				|fragment resourceFragment on Resource { url }
			""",
			schema = """
				|type Query { node: Node }
				|interface Node { id: ID! }
				|interface Resource implements Node { id: ID!, url: String }
				|type Page implements Resource & Node { id: ID!, url: String }
			""",
		)
	}

	// The pinned deviation from §5.5.2.3.4's "always": Example № 166 as printed declares no object type implementing
	// either interface, so `Resource` and `Node` share no possible type and the spread is refused even though
	// `Resource` implements `Node`. graphql@17.0.2 reports the same single error. The `Node`-into-`Node` spread stays
	// accepted, by the identical-type short-circuit.
	// https://spec.graphql.org/draft/#sec-Abstract-Spreads-in-Abstract-Scope.Interface-Spreads-in-Implemented-Interface-Scope
	@Test
	fun testRejectsInterfaceSpreadIntoImplementedInterfaceScopeWithoutImplementors() {
		assertValidationRule(
			rule = ::FragmentSelectionPossibilityRule,
			errors = listOf(
				"""
					Fragment 'resourceFragment' on 'Resource' will never match the unrelated type 'Node'.

					<document>:2:46
					1 | { node { ...interfaceWithInterface } }
					2 | fragment interfaceWithInterface on Node { ...resourceFragment }
					  |                                              ^
					3 | fragment resourceFragment on Resource { url }

					<document>:3:30
					2 | fragment interfaceWithInterface on Node { ...resourceFragment }
					3 | fragment resourceFragment on Resource { url }
					  |                              ^

					<document>:3:11
					2 | interface Node { id: ID! }
					3 | interface Resource implements Node { id: ID!, url: String }
					  |           ^

					<document>:2:11
					1 | type Query { node: Node }
					2 | interface Node { id: ID! }
					  |           ^
					3 | interface Resource implements Node { id: ID!, url: String }
				""",
			),
			document = """
				|{ node { ...interfaceWithInterface } }
				|fragment interfaceWithInterface on Node { ...resourceFragment }
				|fragment resourceFragment on Resource { url }
			""",
			schema = """
				|type Query { node: Node }
				|interface Node { id: ID! }
				|interface Resource implements Node { id: ID!, url: String }
			""",
		)
	}
}

/** §5.5.2.3's own object/union type system, as Examples № 158 to № 161 declare it. */
private const val CAT_OR_DOG_SCHEMA = """
	|type Query { dog: Dog human: Human }
	|interface Pet { name: String }
	|type Cat { name: String, meowVolume: Int }
	|type Dog { name: String, barkVolume: Int }
	|type Human { name: String }
	|union CatOrDog = Cat | Dog
"""

/** §5.5.2.3.3's own type system: two disjoint interfaces, a union, and the object types behind them. */
private const val PET_SENTIENT_SCHEMA = """
	|type Query { pet: Pet, sentient: Sentient, humanOrAlien: HumanOrAlien }
	|interface Pet { name: String }
	|interface Sentient { name: String }
	|type Dog implements Pet { name: String, barkVolume: Int }
	|type Cat implements Pet { name: String, meowVolume: Int }
	|type Human implements Sentient { name: String }
	|type Alien implements Sentient { name: String }
	|union HumanOrAlien = Human | Alien
"""
