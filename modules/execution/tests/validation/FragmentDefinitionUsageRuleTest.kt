package testing

import io.fluidsonic.graphql.FragmentDefinitionUsageRule
import kotlin.test.Test

class FragmentDefinitionUsageRuleTest {

	@Test
	fun testAcceptsFragmentsReferencedByAnOperation() {
		assertValidationRule(
			rule = ::FragmentDefinitionUsageRule,
			errors = emptyList(),
			document = """
				|{
				|  dog {
				|    ...nameFragment
				|  }
				|}
				|
				|fragment nameFragment on Dog {
				|  ...nameFragment2
				|}
				|
				|fragment nameFragment2 on Dog {
				|  name
				|}
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	@Test
	fun testIgnoresRecursiveReferences() {
		assertValidationRule(
			rule = ::FragmentDefinitionUsageRule,
			errors = emptyList(),
			document = """
				|{
				|  dog {
				|    ...nameFragment
				|  }
				|}
				|
				|fragment nameFragment on Dog {
				|  ...nameFragment
				|}
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}

	// A spread naming a fragment the document does not define says nothing about the spreads that follow it in the same
	// selection set. `FragmentSelectionExistenceRule` owns the "does not exist" error; this rule must stay silent, and
	// must still see `used`.
	@Test
	fun testKeepsScanningTheSelectionSetAfterADanglingSpread() {
		assertValidationRule(
			rule = ::FragmentDefinitionUsageRule,
			errors = emptyList(),
			document = """
				|{
				|  ...missing
				|  ...used
				|}
				|
				|fragment used on Query {
				|  name
				|}
			""",
			schema = """
				|type Query { name: String }
			""",
		)
	}

	// Same for a spread whose fragment was already recorded: the repeat is not a reason to stop.
	@Test
	fun testKeepsScanningTheSelectionSetAfterARepeatedSpread() {
		assertValidationRule(
			rule = ::FragmentDefinitionUsageRule,
			errors = emptyList(),
			document = """
				|{
				|  ...first
				|  ...first
				|  ...second
				|}
				|
				|fragment first on Query {
				|  name
				|}
				|
				|fragment second on Query {
				|  other
				|}
			""",
			schema = """
				|type Query { name: String, other: String }
			""",
		)
	}

	@Test
	fun testRejectsUnreferencedFragments() {
		assertValidationRule(
			rule = ::FragmentDefinitionUsageRule,
			errors = listOf(
				"""
					Fragment 'nameFragment' is not used by any operation.

					<document>:7:10
					6 | 
					7 | fragment nameFragment on Dog {
					  |          ^
					8 |   name
				""",
				"""
					Fragment 'nameFragment2' is not used by any operation.

					<document>:11:10
					10 | 
					11 | fragment nameFragment2 on Dog {
					   |          ^
					12 |   name
				""",
			),
			document = """
				|{
				|  dog {
				|    name
				|  }
				|}
				|
				|fragment nameFragment on Dog {
				|  name
				|}
				|
				|fragment nameFragment2 on Dog {
				|  name
				|}
			""",
			schema = """
				|type Query { dog: Dog }
				|type Dog { name: String }
			""",
		)
	}
}
