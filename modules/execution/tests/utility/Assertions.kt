package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GError
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.GValidationRule
import io.fluidsonic.graphql.validate
import kotlin.test.assertEquals
import kotlin.test.asserter

// We print errors as Kotlin raw strings, so they can easily be copied to test code if needed.
@Suppress("NAME_SHADOWING")
fun assertError(expected: String, actual: GError, message: String? = null) {
	val expected = expected.trimIndent()
	val actual = actual.describe()

	if (actual != expected) {
		assertEquals(
			message = buildString {
				if (message !== null) {
					append(message)
					append(": ")
				}

				append("Error is different than expected.")
			},
			expected = expected, // .toKotlinRawString("\t\t\t\t"), // useful for copy&paste into test code
			actual = actual, // .toKotlinRawString("\t\t\t\t")
		)
	}
}

// We print errors as Kotlin raw strings, so they can easily be copied to test code if needed.
fun assertErrors(expected: List<String>, actual: List<GError>) {
	if (expected.size == actual.size) {
		expected.forEachIndexed { index, error ->
			assertError(expected = error, actual = actual[index], message = "#${index + 1}")
		}
	} else {
		asserter.fail(
			buildString {
				if (actual.isEmpty()) {
					append("Expected ${expected.size} error(s) but got none.")
				} else {
					if (expected.isNotEmpty()) {
						append("Expected ${expected.size} error(s) but got ${actual.size}.")
					} else {
						append("Expected success but got ${actual.size} errors.")
					}

					append("\n\n")

					actual.forEachIndexed { index, error ->
						if (index >= 1) {
							append(",\n")
						}

						append(error.describe().toKotlinRawString("\t\t\t\t"))
					}

					append("\n\n")
				}
			},
		)
	}
}

internal fun assertValidationRule(rule: GValidationRule, errors: List<String>, document: String, schema: String? = null) {
	if (schema !== null) {
		assertValidationRule(
			rule = rule,
			errors = errors,
			document = GDocument.parse(document.trimMargin()).valueOrThrow(),
			schema = GSchema.parse(schema.trimMargin()).valueOrThrow(),
		)
	} else {
		assertValidationRule(
			rule = rule,
			errors = errors,
			document = GDocument.parse(document.trimMargin()).valueOrThrow(),
		)
	}
}

// Runs the rule through the *public* validation entry point, so that a rule the shared traversal fails to dispatch
// to cannot pass its own tests. Only the rule under test runs, which is why the fixtures may — and deliberately do —
// violate other rules.
internal fun assertValidationRule(rule: GValidationRule, errors: List<String>, document: GDocument, schema: GSchema = GSchema(document)) {
	assertErrors(
		expected = errors,
		// A single rule's expectations are pinned in full, so they must never be capped.
		actual = document.validate(schema, rules = listOf(rule), maxErrors = Int.MAX_VALUE),
	)
}
