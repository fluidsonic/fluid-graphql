package io.fluidsonic.graphql

/**
 * Returns the members of this list that survive a lookup by name: the last one carrying each name, positioned where
 * that name first appears.
 *
 * A declaration may name a member twice — `type Foo { a: String a: Int }` — and graphql-js resolves such a
 * declaration into a map keyed by name, so the later member replaces the earlier at the earlier one's position and
 * only the later is ever validated. Every rule that reads a member of a type therefore has to read this list rather
 * than the declarations as written, or it reports a problem upstream sees nothing of and misses one it does.
 *
 * That the name is declared twice at all is reported by [validateMemberNameUniqueness], which reads the
 * declarations as written for exactly that reason.
 */
internal fun <Member : GNode.WithName> List<Member>.lastOfEachName(): List<Member> {
	if (size < 2) {
		return this
	}

	// `put` on a name already present keeps that name's original position, which is the placement upstream's keyed
	// object gives the surviving member.
	val membersByName = LinkedHashMap<String, Member>(size)

	for (member in this) {
		membersByName[member.name] = member
	}

	return when (membersByName.size) {
		size -> this
		else -> membersByName.values.toList()
	}
}

/**
 * Returns the member of this list named [name] that a lookup by name resolves to — the last one so named — or `null`
 * if none is.
 *
 * The counterpart of [lastOfEachName] for resolving a single name, and the reason the public `fieldDefinition` and
 * `argumentDefinition` accessors are not used inside validation: those answer the *first* match, which is the member
 * a duplicate declaration shadows.
 */
internal fun <Member : GNode.WithName> List<Member>.lastNamed(name: String): Member? = lastOrNull { it.name == name }
