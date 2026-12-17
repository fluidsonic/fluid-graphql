/*
 * The four Type Validation rules a directive extension can break, split across fluid's two pipelines the way the
 * sibling extension kinds already are.
 *
 * "The previous directive must already be defined" is structural — there is no definition for the extension's
 * directives to join — so the `GSchema` factory throws, exactly as it does for `extend type Nope`. The other three
 * are spec-rule violations of the *merged* directive definition and are reported by `GSchema.validate()`.
 *
 * None of these messages come from graphql@17.0.2: as of that release upstream implements no Type Validation rule
 * for directive extensions at all — it accepts and silently discards an extension of an undefined directive, and
 * builds `directive @a @a on DIRECTIVE_DEFINITION` without complaint. The specification text governs here, so the
 * wording below is fluid's own, modelled on its neighbouring rules.
 */
package testing

import io.fluidsonic.graphql.GDocument
import io.fluidsonic.graphql.GErrorException
import io.fluidsonic.graphql.GSchema
import io.fluidsonic.graphql.validate
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

private fun factoryErrors(sdl: String): List<String> {
	val document = GDocument.parse(sdl).valueOrThrow()
	val exception = assertFailsWith<GErrorException> { GSchema(document) }

	return exception.errors.map { it.message }
}

private fun validationErrors(sdl: String): List<String> = GSchema.parse(sdl).valueWithoutErrorsOrThrow().validate().map { it.message }

// https://spec.graphql.org/draft/#sec-Directive-Extensions.Type-Validation
class SchemaValidationDirectiveExtensionTests {

	@Test
	fun extendingUndefinedDirective_throwsFromFactory() {
		assertEquals(
			actual = factoryErrors("type Query { a: String } extend directive @nope @deprecated"),
			expected = listOf("Cannot extend directive \"@nope\" because it is not defined."),
		)
	}

	// A specified directive is added by the factory rather than written by the document, so there is nothing to
	// extend — the same reason a built-in scalar counts as undefined for a type extension.
	@Test
	fun extendingSpecifiedDirective_throwsFromFactory() {
		assertEquals(
			actual = factoryErrors("type Query { a: String } extend directive @deprecated @deprecated"),
			expected = listOf("Cannot extend directive \"@deprecated\" because it is not defined."),
		)
	}

	@Test
	fun extendingMisspelledDirective_suggestsTheDefinedOne() {
		assertEquals(
			actual = factoryErrors("type Query { a: String } directive @subject on FIELD extend directive @subjekt @deprecated"),
			expected = listOf("Cannot extend directive \"@subjekt\" because it is not defined. Did you mean \"subject\"?"),
		)
	}

	// "Any non-repeatable directives provided must not already apply to the previous directive."
	@Test
	fun extensionRepeatingANonRepeatableDirective_failsValidation() {
		assertEquals(
			actual = validationErrors(
				"""
				type Query { a: String }
				directive @marker on DIRECTIVE_DEFINITION
				directive @subject @marker on FIELD
				extend directive @subject @marker
				""",
			),
			expected = listOf("Directive @marker must not be applied more than once to directive @subject."),
		)
	}

	// The two-extensions shape of the same rule, which the merged-view reading the file header claims makes free but
	// which no test exercised: only the definition-plus-one-extension case was covered.
	// graphql@17.0.2 reports this situation as `The directive "@marker" can only be used once at this location.`
	@Test
	fun twoExtensionsRepeatingANonRepeatableDirective_failsValidation() {
		assertEquals(
			actual = validationErrors(
				"""
				type Query { a: String }
				directive @marker on DIRECTIVE_DEFINITION
				directive @subject on FIELD
				extend directive @subject @marker
				extend directive @subject @marker
				""",
			),
			expected = listOf("Directive @marker must not be applied more than once to directive @subject."),
		)
	}

	@Test
	fun extensionRepeatingARepeatableDirective_passesValidation() {
		assertEquals(
			actual = validationErrors(
				"""
				type Query { a: String }
				directive @marker repeatable on DIRECTIVE_DEFINITION
				directive @subject @marker on FIELD
				extend directive @subject @marker
				""",
			),
			expected = emptyList(),
		)
	}

	// "Any directives provided must not contain the use of a Directive which references the previous directive
	// directly."
	@Test
	fun extensionApplyingTheExtendedDirectiveToItself_failsValidation() {
		assertEquals(
			actual = validationErrors(
				"""
				type Query { a: String }
				directive @subject on DIRECTIVE_DEFINITION
				extend directive @subject @subject
				""",
			),
			expected = listOf("Directive @subject must not reference itself through the directives applied to it."),
		)
	}

	// "… or indirectly by referencing a Type or Directive which transitively includes a reference to the previous
	// Directive."
	//
	// Two directives referencing each other put *both* on the cycle, and the rule is stated per directive
	// definition, so both are reported — the same way two interfaces implementing each other each report.
	@Test
	fun extensionApplyingADirectiveThatReferencesTheExtendedOne_failsValidation() {
		assertEquals(
			actual = validationErrors(
				"""
				type Query { a: String }
				directive @subject on DIRECTIVE_DEFINITION
				directive @middle @subject on DIRECTIVE_DEFINITION
				extend directive @subject @middle
				""",
			),
			expected = listOf(
				"Directive @subject must not reference itself through the directives applied to it.",
				"Directive @middle must not reference itself through the directives applied to it.",
			),
		)
	}

	// The indirection runs through a *type* rather than through another directive: `@middle`'s argument is typed
	// with an input object that carries `@subject`.
	@Test
	fun extensionApplyingADirectiveWhoseArgumentTypeReferencesTheExtendedOne_failsValidation() {
		assertEquals(
			actual = validationErrors(
				"""
				type Query { a: String }
				directive @subject on INPUT_OBJECT
				directive @middle(input: Marked) on DIRECTIVE_DEFINITION
				input Marked @subject { a: String }
				extend directive @subject @middle
				""",
			),
			expected = listOf("Directive @subject must not reference itself through the directives applied to it."),
		)
	}

	@Test
	fun extensionApplyingAnUnrelatedDirective_passesValidation() {
		assertEquals(
			actual = validationErrors(
				"""
				type Query { a: String }
				directive @marker on DIRECTIVE_DEFINITION
				directive @subject on FIELD
				extend directive @subject @marker
				""",
			),
			expected = emptyList(),
		)
	}
}
