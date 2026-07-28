package io.fluidsonic.graphql

/**
 * Returns the elements of [options] close enough to [input] to be worth suggesting, closest first.
 *
 * "Close enough" is a Damerau-Levenshtein distance of at most `floor(input.length * 0.4) + 1`, measured
 * case-insensitively — a difference in case alone counts as a single edit however far it extends. The threshold is
 * read from [input] only, so the relation is not symmetric: `abcd` suggests `ab` while `ab` does not suggest
 * `abcd`.
 *
 * Ties are broken with [naturalCompare], so a run of digits sorts by its numeric value and `Foo9` precedes
 * `Foo10`. The result is *not* capped; [didYouMean] caps what a message names.
 *
 * A port of graphql-js's `suggestionList`, whose behaviour was measured by executing it rather than read from its
 * source. Distances are measured over UTF-16 code units where upstream uses code points, which cannot differ for a
 * GraphQL name — the grammar admits only `_`, ASCII letters and ASCII digits.
 */
internal fun suggestionList(input: String, options: Iterable<String>): List<String> {
	val threshold = input.length * 2 / suggestionThresholdDivisor + 1
	val inputLowercase = input.lowercase()

	// Insertion-ordered so that a repeated option collapses onto its first occurrence, as upstream's keyed object
	// does, and so that the sort below has a deterministic starting point.
	val distanceByOption = linkedMapOf<String, Int>()

	for (option in options) {
		val distance = lexicalDistance(input = input, inputLowercase = inputLowercase, option = option, threshold = threshold)

		if (distance !== null) {
			distanceByOption[option] = distance
		}
	}

	return distanceByOption.keys.sortedWith { first, second ->
		when (val byDistance = distanceByOption.getValue(first).compareTo(distanceByOption.getValue(second))) {
			0 -> naturalCompare(first, second)
			else -> byDistance
		}
	}
}

/**
 * Returns the ` Did you mean …?` clause naming [suggestions], or an empty string if there are none.
 *
 * The clause carries its own leading space so that it can be appended to a finished sentence, and names at most
 * five suggestions however many are given. Two are joined with `or`; three or more take a serial comma before it.
 *
 * A port of graphql-js's `didYouMean`, whose formatting was measured by executing it. The sibling `joinToAndList`
 * in `SchemaValidation.kt` is upstream's `andList` — the same shape with the other conjunction.
 */
internal fun didYouMean(suggestions: List<String>): String {
	if (suggestions.isEmpty()) {
		return ""
	}

	val quoted = suggestions.take(maximumSuggestionCount).map { "\"$it\"" }
	val list = when (quoted.size) {
		1 -> quoted[0]
		2 -> "${quoted[0]} or ${quoted[1]}"
		else -> quoted.dropLast(1).joinToString(", ") + ", or " + quoted.last()
	}

	return " Did you mean $list?"
}

/** How many suggestions [didYouMean] names at most, matching upstream's `MAX_SUGGESTIONS`. */
private const val maximumSuggestionCount = 5

/** The divisor of upstream's `Math.floor(input.length * 0.4) + 1`, expressed as `length * 2 / 5 + 1`. */
private const val suggestionThresholdDivisor = 5

private const val decimalRadix = 10.0

/** How many rows of the distance table are kept at once: the current one and the two the cell above may read. */
private const val rollingRowCount = 3

/**
 * Returns how many edits separate [input] from [option], or `null` if that is more than [threshold].
 *
 * @param inputLowercase [input] lowercased, hoisted out because one input is measured against many options.
 */
private fun lexicalDistance(input: String, inputLowercase: String, option: String, threshold: Int): Int? = when {
	input == option -> 0
	else -> {
		val optionLowercase = option.lowercase()

		when (inputLowercase) {
			optionLowercase -> 1
			else -> boundedDamerauLevenshteinDistance(first = inputLowercase, second = optionLowercase, threshold = threshold)
		}
	}
}

/**
 * Returns the Damerau-Levenshtein distance between [first] and [second], or `null` if it exceeds [threshold].
 *
 * Upstream also aborts as soon as a row's smallest cell passes [threshold]. That is speed, not semantics — a row's
 * smallest cell never exceeds the final distance — so it is left out and the bound is applied once at the end, which
 * the measured expectations cover either way. The length-difference bail below is kept, because without it a pair of
 * very long names would allocate a row per character for nothing.
 */
private fun boundedDamerauLevenshteinDistance(first: String, second: String, threshold: Int): Int? {
	val longer = if (first.length >= second.length) first else second
	val shorter = if (first.length >= second.length) second else first

	if (longer.length - shorter.length > threshold) {
		return null
	}

	// Three rolling rows, as upstream keeps: the one being filled, the one above it, and the one above that, which is
	// the only other row the transposition term reads.
	val rows = Array(rollingRowCount) { row -> IntArray(shorter.length + 1) { column -> if (row == 0) column else 0 } }

	for (row in 1..longer.length) {
		val currentRow = rows[row % rollingRowCount]
		currentRow[0] = row

		for (column in 1..shorter.length) {
			currentRow[column] = distanceCell(rows = rows, longer = longer, shorter = shorter, row = row, column = column)
		}
	}

	return rows[longer.length % rollingRowCount][shorter.length].takeIf { it <= threshold }
}

/**
 * Returns the edit distance between the first [row] characters of `longer` and the first [column] characters of
 * `shorter`, given that [rows] already holds the two rows above [row].
 */
private fun distanceCell(rows: Array<IntArray>, longer: String, shorter: String, row: Int, column: Int): Int {
	val previousRow = rows[(row - 1) % rollingRowCount]
	val currentRow = rows[row % rollingRowCount]
	val substitutionCost = if (longer[row - 1] == shorter[column - 1]) 0 else 1
	val cell = minOf(previousRow[column] + 1, currentRow[column - 1] + 1, previousRow[column - 1] + substitutionCost)

	if (row < 2 || column < 2) {
		return cell
	}

	// Swapping two adjacent characters costs one edit rather than two, which is what makes this
	// Damerau-Levenshtein rather than plain Levenshtein: `ab` is one edit from `ba`, not two.
	val isTransposition = longer[row - 1] == shorter[column - 2] && longer[row - 2] == shorter[column - 1]

	return when {
		isTransposition -> minOf(cell, rows[(row - 2) % rollingRowCount][column - 2] + 1)
		else -> cell
	}
}

/**
 * Compares [first] and [second] the way graphql-js's `naturalCompare` does: character by character, except that a
 * run of digits in both is compared by its numeric value, so `Foo9` precedes `Foo10`.
 *
 * Characters are compared by code unit, which is why every upper-case letter precedes every lower-case one.
 */
private fun naturalCompare(first: String, second: String): Int {
	var firstIndex = 0
	var secondIndex = 0
	var comparison = 0

	while (comparison == 0 && firstIndex < first.length && secondIndex < second.length) {
		val firstCharacter = first[firstIndex]
		val secondCharacter = second[secondIndex]

		if (firstCharacter.isAsciiDigit() && secondCharacter.isAsciiDigit()) {
			val firstRun = readNumberRun(text = first, startIndex = firstIndex)
			val secondRun = readNumberRun(text = second, startIndex = secondIndex)

			firstIndex = firstRun.endIndex
			secondIndex = secondRun.endIndex
			comparison = firstRun.value.compareTo(secondRun.value)
		} else {
			comparison = firstCharacter.compareTo(secondCharacter)
			firstIndex += 1
			secondIndex += 1
		}
	}

	return when (comparison) {
		0 -> first.length - second.length
		else -> comparison
	}
}

/**
 * Reads the run of digits of [text] beginning at [startIndex], which must be a digit.
 *
 * A run beginning with `0` ends after that digit, because upstream's accumulating loop reads another digit only
 * while the value has grown past zero — which is exactly why `a01` sorts before `a1`. The value accumulates in a
 * [Double] as upstream's does, so two runs of more than about twenty digits compare equal there and here alike.
 */
private fun readNumberRun(text: String, startIndex: Int): NumberRun {
	var index = startIndex
	var value = 0.0

	do {
		value = value * decimalRadix + (text[index] - '0')
		index += 1
	} while (index < text.length && text[index].isAsciiDigit() && value > 0)

	return NumberRun(endIndex = index, value = value)
}

/** One run of digits read by [readNumberRun]: its numeric value, and where in the text it ended. */
private class NumberRun(val endIndex: Int, val value: Double)

/** Whether this is one of the ten ASCII digits, which is what upstream's code-unit range test admits. */
private fun Char.isAsciiDigit(): Boolean = this in '0'..'9'
