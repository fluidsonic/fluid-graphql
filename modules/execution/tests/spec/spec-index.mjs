// Regenerates SpecIndex.tsv from a saved copy of the GraphQL specification's Working Draft.
// See SpecIndex.md for the refresh procedure. Requires Node 20+; run from this directory:
//
//   curl -sS -o draft.html https://spec.graphql.org/draft/
//   node spec-index.mjs draft.html > SpecIndex.tsv
//
// The build never fetches: SpecIndex.tsv is committed and SpecCoverageTest reads only that file.

import { readFileSync } from 'node:fs'

const html = readFileSync(process.argv[2], 'utf8')

// ---------------------------------------------------------------------------------------------------------------
// Extraction

/** Chapter of the element at `index`, taken from the nearest following `data-source="spec/<file>.md#…"`. */
function chapterAt(index) {
	const match = /data-source="spec\/([^"#]+)/.exec(html.slice(index, index + 4000))
	if (!match) return 'E' // Appendix E is the only chapter whose prose carries no data-source attribute.

	const file = decodeURIComponent(match[1]).replace(/\.md$/, '')
	if (file === 'GraphQL') return 'intro'

	return /^(?:Section|Appendix) (\S+) --/.exec(file)?.[1] ?? file
}

function textOf(fragment) {
	return fragment
		.replace(/<span class="spec-secid"[\s\S]*?<\/span>/g, '')
		.replace(/<[^>]+>/g, '')
		.replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>')
		.replace(/&quot;/g, '"').replace(/&#39;/g, "'").replace(/&nbsp;/g, ' ')
		.trim()
}

const rows = []

// Sections and subsections: <section id="sec-…" secid="7.1.6"><h3>…<title></h3>
for (const match of html.matchAll(/<section id="(sec-[^"]+)"([^>]*)>/g)) {
	const heading = /<h[1-6][^>]*>([\s\S]*?)<\/h[1-6]>/.exec(html.slice(match.index, match.index + 4000))?.[1] ?? ''
	rows.push({
		kind: 'section',
		anchor: match[1],
		secid: /secid="([^"]+)"/.exec(match[2])?.[1] ?? '',
		chapter: chapterAt(match.index),
		title: textOf(heading),
	})
}

// Algorithms: <div class="spec-algo" id="CoerceResult()" data-source="…">
for (const match of html.matchAll(/<div class="spec-algo"[^>]*id="([^"]+)"[^>]*>/g))
	rows.push({ kind: 'algorithm', anchor: match[1], secid: '', chapter: chapterAt(match.index), title: match[1] })

// Grammar productions: <div class="spec-production …" id="SourceCharacter" data-source="…">
for (const match of html.matchAll(/<div class="spec-production[^"]*"[^>]*id="([^"]+)"[^>]*>/g))
	rows.push({ kind: 'production', anchor: match[1], secid: '', chapter: chapterAt(match.index), title: match[1] })

// Appendix C restates every §2 and §3 production verbatim under the *same* `id`, so an anchor's first occurrence is
// its canonical one and the repeats collapse away. Appendix B's notation examples repeat within Appendix B likewise.
const seen = new Set()
const elements = rows.filter((row) => !seen.has(row.anchor) && seen.add(row.anchor))

// ---------------------------------------------------------------------------------------------------------------
// Scope

const NO_BEHAVIOUR = 'no-behaviour: prose with nothing for an implementation to do'

const SUBSCRIPTION_EXECUTION = new Set([
	'sec-Subscription', 'sec-Subscription.Event-Streams', 'sec-Subscription.Supporting-Subscriptions-at-Scale',
	'sec-Subscription.Delivery-Agnostic', 'sec-Source-Stream', 'sec-Subscription.Response-Stream', 'sec-Unsubscribe',
	'Subscribe()', 'Unsubscribe()', 'CreateSourceEventStream()', 'ResolveFieldEventStream()',
	'MapSourceToResponseEvent()', 'ExecuteSubscriptionEvent()', 'CollectSubscriptionFields()',
])

/** Empty when the element is in scope, otherwise the recorded reason it is not. */
function exclusionReason(element) {
	if (SUBSCRIPTION_EXECUTION.has(element.anchor))
		return 'subscriptions: execution of subscriptions is out of scope by decision (their *validation* is not)'
	if (element.chapter === 'intro') return `${NO_BEHAVIOUR} (specification preamble)`
	if (element.chapter === '1') return `${NO_BEHAVIOUR} (§1 Overview)`
	if (element.chapter === 'A') return `${NO_BEHAVIOUR} (Appendix A, conformance boilerplate)`
	if (element.chapter === 'B') return `${NO_BEHAVIOUR} (Appendix B, notation conventions)`
	if (element.chapter === 'E') return `${NO_BEHAVIOUR} (Appendix E, copyright and licensing)`
	if (element.chapter === 'C')
		return 'grammar-summary: Appendix C restates the §2 and §3 productions, which are covered directly'

	return ''
}

// ---------------------------------------------------------------------------------------------------------------
// Output

const inScope = elements.filter((element) => !exclusionReason(element))

console.log('# The element index of the GraphQL specification Working Draft. Generated — see SpecIndex.md.')
console.log('#')
console.log('# source        https://spec.graphql.org/draft/')
console.log('# revision      graphql/graphql-spec@bf95fc4e578966fad74ef0909445e12bcd806b06 (2026-06-04)')
console.log('# fetched       2026-08-02')
console.log(`# elements      ${elements.length} total, ${inScope.length} in scope, ${elements.length - inScope.length} excluded`)
console.log('#')
console.log('# kind\tanchor\tchapter\tsecid\ttitle\texclusion-reason')
for (const element of elements)
	console.log([element.kind, element.anchor, element.chapter, element.secid, element.title, exclusionReason(element)].join('\t'))
