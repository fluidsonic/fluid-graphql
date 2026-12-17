package testing

// Expected errors for `Sec5_3_2_FieldSelectionMergingTests`, kept apart because the message-plus-location blocks are
// fixture data rather than test logic. Each message line is hand-written from the upstream (graphql-js) catalogue;
// only the `<document>:line:column` blocks are taken from the test harness.
// https://spec.graphql.org/draft/#sec-Field-Selection-Merging

internal val sameResponseShapeBelowExclusiveParentsErrors = listOf(
	"""
	Fields "fr" conflict because subfields "v" conflict because they return conflicting types "String" and "Int". Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:34
	1 | fragment f on Pet { ... on Dog { fr: friend { v: name } } ... on Cat { fr: friend { v: meowVolume } } }
	  |                                  ^

	<document>:1:47
	1 | fragment f on Pet { ... on Dog { fr: friend { v: name } } ... on Cat { fr: friend { v: meowVolume } } }
	  |                                               ^

	<document>:1:72
	1 | fragment f on Pet { ... on Dog { fr: friend { v: name } } ... on Cat { fr: friend { v: meowVolume } } }
	  |                                                                        ^

	<document>:1:85
	1 | fragment f on Pet { ... on Dog { fr: friend { v: name } } ... on Cat { fr: friend { v: meowVolume } } }
	  |                                                                                     ^
""",
)

internal val differentFieldNamesAcrossInterfaceAndObjectErrors = listOf(
	"""
	Fields "v" conflict because "name" and "nickname" are different fields. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:21
	1 | fragment f on Pet { v: name ... on Dog { v: nickname } }
	  |                     ^

	<document>:1:42
	1 | fragment f on Pet { v: name ... on Dog { v: nickname } }
	  |                                          ^
""",
)

internal val omittedArgumentWithDefaultErrors = listOf(
	"""
	Fields "foo" conflict because they have differing arguments. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { foo(a: 1, b: 1) foo(a: 1) }
	  |   ^

	<document>:1:19
	1 | { foo(a: 1, b: 1) foo(a: 1) }
	  |                   ^
""",
)

internal val skipAndIncludeIgnoredErrors = listOf(
	"""
	Fields "x" conflict because "a" and "b" are different fields. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { x: a @skip(if: true) x: b @include(if: true) }
	  |   ^

	<document>:1:24
	1 | { x: a @skip(if: true) x: b @include(if: true) }
	  |                        ^
""",
)

internal val differentReturnTypeSameAliasErrors = listOf(
	"""
	Fields "id" conflict because "id" and "foo" are different fields. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { id id: foo }
	  |   ^

	<document>:1:6
	1 | { id id: foo }
	  |      ^
""",
)

internal val conflictingArgsSameAliasErrors = listOf(
	"""
	Fields "x" conflict because they have differing arguments. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { x: foo(a: 1) x: foo(a: 2) }
	  |   ^

	<document>:1:16
	1 | { x: foo(a: 1) x: foo(a: 2) }
	  |                ^
""",
)

internal val twoConflictingSelectionsErrors = listOf(
	"""
	Fields "foo" conflict because they have differing arguments. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { foo(bar: 1) foo(bar: 2) }
	  |   ^

	<document>:1:15
	1 | { foo(bar: 1) foo(bar: 2) }
	  |               ^
""",
)

internal val threeConflictingSelectionsErrors = listOf(
	"""
	Fields "foo" conflict because they have differing arguments. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) }
	  |   ^

	<document>:1:15
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) }
	  |               ^
""",
	"""
	Fields "foo" conflict because they have differing arguments. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) }
	  |   ^

	<document>:1:27
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) }
	  |                           ^
""",
	"""
	Fields "foo" conflict because they have differing arguments. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:15
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) }
	  |               ^

	<document>:1:27
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) }
	  |                           ^
""",
)

internal val fourConflictingSelectionsErrors = listOf(
	"""
	Fields "foo" conflict because they have differing arguments. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) foo(bar: 4) }
	  |   ^

	<document>:1:15
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) foo(bar: 4) }
	  |               ^
""",
	"""
	Fields "foo" conflict because they have differing arguments. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) foo(bar: 4) }
	  |   ^

	<document>:1:27
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) foo(bar: 4) }
	  |                           ^
""",
	"""
	Fields "foo" conflict because they have differing arguments. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) foo(bar: 4) }
	  |   ^

	<document>:1:39
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) foo(bar: 4) }
	  |                                       ^
""",
	"""
	Fields "foo" conflict because they have differing arguments. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:15
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) foo(bar: 4) }
	  |               ^

	<document>:1:27
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) foo(bar: 4) }
	  |                           ^
""",
	"""
	Fields "foo" conflict because they have differing arguments. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:15
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) foo(bar: 4) }
	  |               ^

	<document>:1:39
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) foo(bar: 4) }
	  |                                       ^
""",
	"""
	Fields "foo" conflict because they have differing arguments. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:27
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) foo(bar: 4) }
	  |                           ^

	<document>:1:39
	1 | { foo(bar: 1) foo(bar: 2) foo(bar: 3) foo(bar: 4) }
	  |                                       ^
""",
)

internal val nestedConflictUnderSingleFieldErrors = listOf(
	"""
	Fields "k" conflict because "a" and "b" are different fields. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:7
	1 | { o { k: a k: b } }
	  |       ^

	<document>:1:12
	1 | { o { k: a k: b } }
	  |            ^
""",
)

// The nested reason appears twice — once for the (a, b) pair and once for (b, a) — and the first error's last two
// locations are in comparison order, not document order.
internal val enclosingAndSubfieldConflictErrors = listOf(
	"""
	Fields "o" conflict because subfields "k" conflict because "a" and "b" are different fields and subfields "k" conflict because "b" and "a" are different fields. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { o { k: a k: b } o { k: a k: b } }
	  |   ^

	<document>:1:7
	1 | { o { k: a k: b } o { k: a k: b } }
	  |       ^

	<document>:1:12
	1 | { o { k: a k: b } o { k: a k: b } }
	  |            ^

	<document>:1:19
	1 | { o { k: a k: b } o { k: a k: b } }
	  |                   ^

	<document>:1:28
	1 | { o { k: a k: b } o { k: a k: b } }
	  |                            ^

	<document>:1:23
	1 | { o { k: a k: b } o { k: a k: b } }
	  |                       ^
""",
	"""
	Fields "k" conflict because "a" and "b" are different fields. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:7
	1 | { o { k: a k: b } o { k: a k: b } }
	  |       ^

	<document>:1:12
	1 | { o { k: a k: b } o { k: a k: b } }
	  |            ^
""",
	"""
	Fields "k" conflict because "a" and "b" are different fields. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:23
	1 | { o { k: a k: b } o { k: a k: b } }
	  |                       ^

	<document>:1:28
	1 | { o { k: a k: b } o { k: a k: b } }
	  |                            ^
""",
)

internal val oneSubSelectionConflictErrors = listOf(
	"""
	Fields "o" conflict because subfields "k" conflict because "a" and "b" are different fields. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { o { k: a k: b } o { k: b } }
	  |   ^

	<document>:1:7
	1 | { o { k: a k: b } o { k: b } }
	  |       ^

	<document>:1:19
	1 | { o { k: a k: b } o { k: b } }
	  |                   ^

	<document>:1:23
	1 | { o { k: a k: b } o { k: b } }
	  |                       ^
""",
	"""
	Fields "k" conflict because "a" and "b" are different fields. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:7
	1 | { o { k: a k: b } o { k: b } }
	  |       ^

	<document>:1:12
	1 | { o { k: a k: b } o { k: b } }
	  |            ^
""",
)

internal val differentFieldNamesReasonErrors = listOf(
	"""
	Fields "x" conflict because "foo" and "bar" are different fields. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { x: foo x: bar }
	  |   ^

	<document>:1:10
	1 | { x: foo x: bar }
	  |          ^
""",
)

internal val differingArgumentsReasonErrors = listOf(
	"""
	Fields "foo" conflict because they have differing arguments. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { foo(a: 1) foo(a: 2) }
	  |   ^

	<document>:1:13
	1 | { foo(a: 1) foo(a: 2) }
	  |             ^
""",
)

internal val conflictingTypesReasonErrors = listOf(
	"""
	Fields "name" conflict because they return conflicting types "String" and "String!". Use different aliases on the fields to fetch both if this was intentional.

	<document>:2:17
	1 | fragment f on Pet {
	2 |    ... on Dog { name }
	  |                 ^
	3 |    ... on Cat { name }

	<document>:3:17
	2 |    ... on Dog { name }
	3 |    ... on Cat { name }
	  |                 ^
	4 | }
""",
)

internal val conflictingListTypesReasonErrors = listOf(
	"""
	Fields "tags" conflict because they return conflicting types "[String]" and "[[String]]". Use different aliases on the fields to fetch both if this was intentional.

	<document>:2:17
	1 | fragment f on Pet {
	2 |    ... on Dog { tags }
	  |                 ^
	3 |    ... on Cat { tags }

	<document>:3:17
	2 |    ... on Dog { tags }
	3 |    ... on Cat { tags }
	  |                 ^
	4 | }
""",
)

internal val nestedSubfieldReasonErrors = listOf(
	"""
	Fields "o" conflict because subfields "o" conflict because subfields "k" conflict because "a" and "b" are different fields. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { o { o { k: a } } o { o { k: b } } }
	  |   ^

	<document>:1:7
	1 | { o { o { k: a } } o { o { k: b } } }
	  |       ^

	<document>:1:11
	1 | { o { o { k: a } } o { o { k: b } } }
	  |           ^

	<document>:1:20
	1 | { o { o { k: a } } o { o { k: b } } }
	  |                    ^

	<document>:1:24
	1 | { o { o { k: a } } o { o { k: b } } }
	  |                        ^

	<document>:1:28
	1 | { o { o { k: a } } o { o { k: b } } }
	  |                            ^
""",
)

internal val severalNestedSubfieldReasonsErrors = listOf(
	"""
	Fields "o" conflict because subfields "p" conflict because subfields "k" conflict because "m" and "n" are different fields and subfields "j" conflict because "m" and "n" are different fields. Use different aliases on the fields to fetch both if this was intentional.

	<document>:1:3
	1 | { o { p { k: m j: m } } o { p { k: n j: n } } }
	  |   ^

	<document>:1:7
	1 | { o { p { k: m j: m } } o { p { k: n j: n } } }
	  |       ^

	<document>:1:11
	1 | { o { p { k: m j: m } } o { p { k: n j: n } } }
	  |           ^

	<document>:1:16
	1 | { o { p { k: m j: m } } o { p { k: n j: n } } }
	  |                ^

	<document>:1:25
	1 | { o { p { k: m j: m } } o { p { k: n j: n } } }
	  |                         ^

	<document>:1:29
	1 | { o { p { k: m j: m } } o { p { k: n j: n } } }
	  |                             ^

	<document>:1:33
	1 | { o { p { k: m j: m } } o { p { k: n j: n } } }
	  |                                 ^

	<document>:1:38
	1 | { o { p { k: m j: m } } o { p { k: n j: n } } }
	  |                                      ^
""",
)
