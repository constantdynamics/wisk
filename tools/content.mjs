// Wisk's facts: checking them and turning them into the one file the apps read. No dependencies.
//
//   node tools/content.mjs                     checks everything and writes the file the engine ships
//   node tools/content.mjs check [file|ids]    only the rules (structure, lengths, questions, links)
//   node tools/content.mjs bron [file|ids]     the rules, and looks every fact up at its source (--toon shows the words)
//   node tools/content.mjs lees en:Octopus "hearts|blood"   what a page says around some words
//   node tools/content.mjs zoek "octopus"      facts that are already there about something
//
// content/*.jsonl holds one fact per line:
//   id       "12" for a main fact, "12a", "12b", … for the facts that go deeper on it. Ids never change: progress hangs on them.
//   cat, topic, d (1-5: how hard), age (youngest age)
//   text (the fact, readable on its own), why (one or two sentences more)
//   src      a page of Wikipedia ("en:Octopus", "nl:Hunebed") or "Naam=https://…"
//   ev       regular expressions that must be found on that page ("en:Page=regex" looks on another page)
//   checked  the day somebody last held the fact against its source
//   broader  main facts only: [["57","waarom dit erbij hoort"], …]
//   q        questions: ["mc", vraag, goed, fout, fout, fout], ["tf", bewering, true|false],
//            ["est", vraag, antwoord, min, max, eenheid]. A last extra string is the explanation; without it the fact is.
import { existsSync, mkdirSync, readFileSync, readdirSync, rmdirSync, statSync, writeFileSync } from 'node:fs'
import { basename, dirname, join } from 'node:path'
import { fileURLToPath } from 'node:url'

const ROOT = join(dirname(fileURLToPath(import.meta.url)), '..')
const DIR = join(ROOT, 'content')
const OUT = join(ROOT, 'kern/src/main/resources/wisk/feitjes.json')

export const CATEGORIES = JSON.parse(readFileSync(join(DIR, 'categorieen.json'), 'utf8'))
const LIMITS = { text: 150, why: 260, via: 60, q: 130, a: 60 }

// ---- reading ---------------------------------------------------------------------------------------

export function read(files) {
  const all = files ?? readdirSync(DIR).filter((f) => f.endsWith('.jsonl')).sort().map((f) => join(DIR, f))
  return all.flatMap((file) => readFileSync(file, 'utf8').split('\n').flatMap((l, i) => {
    if (!l.trim()) return []
    try { return [{ ...JSON.parse(l), file: basename(file) }] } catch (e) { throw new Error(`${basename(file)} regel ${i + 1}: ${e.message}`) }
  }))
}

const parent = (id) => id.replace(/[a-z]+$/, '')
const isMain = (id) => /^\d+$/.test(id)
export const key = (t) => t.normalize('NFD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim()

/** "en:Sea otter" → its name and address; "Naam=https://…" as it says. */
export function source(s) {
  const own = s.match(/^(.+?)=(https:\/\/\S+)$/)
  if (own) return { name: own[1].trim(), url: own[2] }
  const wiki = s.match(/^(en|nl):(.+)$/)
  if (!wiki) throw new Error(`onbekende bron "${s}"`)
  const page = wiki[2].trim()
  const path = encodeURIComponent(page.replace(/ /g, '_')).replace(/%2F/g, '/').replace(/%3A/g, ':').replace(/%2C/g, ',')
  return { name: `Wikipedia, ${page}`, url: `https://${wiki[1]}.wikipedia.org/wiki/${path}`, wiki: wiki[1], page }
}

// ---- the rules -------------------------------------------------------------------------------------

function questionErrors(q) {
  const e = []
  const [type, ask, ...rest] = q
  if (typeof ask !== 'string' || !ask) return ['vraag zonder tekst']
  if (ask.length > LIMITS.q) e.push(`vraag is ${ask.length} tekens (hooguit ${LIMITS.q}): ${ask}`)
  if (/[—–¦]/.test(JSON.stringify(q))) e.push(`geen gedachtestrepen: ${ask}`)
  if (type === 'mc') {
    const o = rest.slice(0, 4)
    if (o.length !== 4 || o.some((x) => typeof x !== 'string' || !x)) e.push(`meerkeuze heeft een goed antwoord en precies drie foute: ${ask}`)
    else {
      if (new Set(o.map(key)).size !== 4) e.push(`twee keer hetzelfde antwoord: ${ask}`)
      if (o.some((x) => x.length > LIMITS.a)) e.push(`antwoord langer dan ${LIMITS.a} tekens: ${ask}`)
      const others = Math.max(...o.slice(1).map((x) => x.length))
      if (o[0].length > 14 && o[0].length > others * 1.5) e.push(`het goede antwoord valt op doordat het veel langer is: ${ask}`)
    }
    if (!/\?$/.test(ask)) e.push(`een vraag eindigt op een vraagteken: ${ask}`)
    if (rest.length > 5) e.push(`te veel velden: ${ask}`)
  } else if (type === 'tf') {
    if (typeof rest[0] !== 'boolean') e.push(`waar of niet waar ontbreekt: ${ask}`)
    if (!/\.$/.test(ask)) e.push(`een bewering eindigt op een punt: ${ask}`)
    if (rest.length > 2) e.push(`te veel velden: ${ask}`)
  } else if (type === 'est') {
    const [a, min, max, unit] = rest
    if (![a, min, max].every((x) => typeof x === 'number')) e.push(`schatvraag: antwoord, min en max zijn getallen: ${ask}`)
    else if (!(min < a && a < max)) e.push(`schatvraag: het antwoord ligt tussen min en max: ${ask}`)
    else if (Math.abs((a - min) / (max - min) - 0.5) < 0.06) e.push(`schatvraag: het antwoord ligt precies in het midden: ${ask}`)
    if (typeof unit !== 'string') e.push(`schatvraag zonder eenheid ("" mag): ${ask}`)
    // The slider starts in the middle: that must not be right already.
    if (Math.abs((min + max) / 2 - a) <= (max - min) * 0.1) e.push(`het midden van de schuif is al bijna goed: ${ask}`)
    if (!/\?$/.test(ask)) e.push(`een vraag eindigt op een vraagteken: ${ask}`)
    if (rest.length > 5) e.push(`te veel velden: ${ask}`)
  } else e.push(`onbekend soort vraag "${type}"`)
  return e
}

/** What is wrong with [facts]; [all] are the facts links may point to. */
export function validate(facts, all = facts) {
  const errors = []
  const ids = new Set()
  const texts = new Map()
  const known = new Map(all.map((f) => [f.id, f]))
  const cats = new Map(CATEGORIES.map((c) => [c.id, c]))
  for (const f of facts) {
    const say = (m) => errors.push(`${f.id}: ${m}`)
    if (!/^\d+[a-z]?$/.test(f.id ?? '')) say('id is een getal, met een letter voor dieper')
    if (ids.has(f.id)) say('deze id is er al')
    ids.add(f.id)
    if (!cats.has(f.cat)) say(`onbekende categorie "${f.cat}"`)
    else if (!cats.get(f.cat).topics.includes(f.topic)) say(`onderwerp "${f.topic}" hoort niet bij ${f.cat} (${cats.get(f.cat).topics.join(', ')})`)
    if (![1, 2, 3, 4, 5].includes(f.d)) say('d (moeilijkheid) is 1 tot 5')
    if (!Number.isInteger(f.age) || f.age < 6 || f.age > 16) say('age is 6 tot 16')
    if (!f.text || f.text.length > LIMITS.text) say(`feit is ${f.text?.length} tekens (hooguit ${LIMITS.text})`)
    if (!f.why || f.why.length > LIMITS.why) say(`uitleg is ${f.why?.length} tekens (hooguit ${LIMITS.why})`)
    if (!/[.?!]$/.test(f.text ?? '') || !/[.?!]$/.test(f.why ?? '')) say('feit en uitleg eindigen op een punt')
    if (/[—–¦]/.test(f.text + f.why)) say('geen gedachtestrepen')
    if (texts.has(key(f.text ?? ''))) say(`hetzelfde als ${texts.get(key(f.text))}`)
    texts.set(key(f.text ?? ''), f.id)
    try { source(f.src ?? '') } catch (e) { say(e.message) }
    if (!/^\d{4}-\d{2}-\d{2}$/.test(f.checked ?? '')) say('checked is de dag van controle')
    if (!Array.isArray(f.ev) || !f.ev.length) say('geen bewijs opgegeven')
    else for (const r of f.ev) try { new RegExp(r.replace(/^(en|nl):[^=]+=/, '')) } catch { say(`geen geldige expressie: ${r}`) }
    if (!Array.isArray(f.q) || f.q.length < 2) say('minstens twee vragen')
    else {
      f.q.flatMap(questionErrors).forEach(say)
      if (!f.q.some((q) => q[0] === 'mc')) say('minstens één meerkeuzevraag')
      if (new Set(f.q.map((q) => key(q[1]))).size !== f.q.length) say('twee keer dezelfde vraag')
    }
    if (isMain(f.id)) {
      if (!Array.isArray(f.broader) || f.broader.length < 2 || f.broader.length > 3) say('2 of 3 keer breder')
      else {
        for (const [to, via] of f.broader) {
          if (!known.has(to)) say(`breder ${to} bestaat niet`)
          if (to === f.id || parent(to) === f.id) say('breder is iets anders dan dieper')
          if (!via || via.length > LIMITS.via) say(`het verband bij ${to} is ${via?.length} tekens (1 tot ${LIMITS.via})`)
        }
        if (new Set(f.broader.map((b) => b[0])).size !== f.broader.length) say('twee keer hetzelfde breder')
      }
      const deeper = facts.filter((x) => x.id !== f.id && parent(x.id) === f.id).length
      if (deeper < 2 || deeper > 3) say(`2 of 3 keer dieper, niet ${deeper}`)
    } else {
      if (f.broader) say('alleen hoofdfeitjes hebben breder')
      if (!known.has(parent(f.id))) say(`hoofdfeitje ${parent(f.id)} bestaat niet`)
    }
  }
  return errors
}

/** Facts whose words are nearly the same as those of another: for a person to look at, not an error. */
export function lookalikes(facts, all = facts) {
  const small = new Set('een de het van in is en op dat die er zijn was met voor aan te niet ook door om als maar naar uit bij wel nog zo je dan of'.split(' '))
  const words = new Map(all.map((f) => [f.id, new Set(key(f.text).split(' ').filter((w) => w.length > 2 && !small.has(w)))]))
  const out = []
  for (const a of facts) for (const b of all) {
    if (a.id === b.id || (facts.includes(b) && a.id > b.id)) continue
    const [x, y] = [words.get(a.id), words.get(b.id)]
    const both = [...x].filter((w) => y.has(w)).length
    if (both >= 3 && both / Math.min(x.size, y.size) > 0.6) out.push(`${a.id} en ${b.id} lijken op elkaar:\n    ${a.text}\n    ${b.text}`)
  }
  return out
}

// ---- looking the facts up --------------------------------------------------------------------------

const pages = new Map()
const CACHE = process.env.CONTENT_CACHE
const cached = (k) => CACHE && join(CACHE, encodeURIComponent(k).slice(-150))
const sleep = (s) => new Promise((r) => setTimeout(r, s * 1000))
const place = (s) => (s.wiki ? `${s.wiki}:${s.page}` : s.url)

/** One request at a time, also between runs that share a cache, and when a site asks to slow down, as long as it asks. */
async function get(url) {
  const lock = CACHE && join(CACHE, '.lock')
  for (let i = 0; ; i++) {
    let wait = 1
    if (lock) for (;;) {
      try { mkdirSync(CACHE, { recursive: true }); mkdirSync(lock); break } catch {
        try { if (Date.now() - statSync(lock).mtimeMs > 90_000) rmdirSync(lock) } catch { /* somebody else did */ }
        await sleep(0.3)
      }
    }
    try {
      const res = await fetch(url, { headers: { 'User-Agent': 'fact-check-script/1.0' } })
      if (res.ok) { const text = await res.text(); await sleep(0.4); return text }
      if ((res.status !== 429 && res.status !== 503) || i >= 12) throw new Error(`${res.status} op ${url}`)
      wait = Math.min(60, Number(res.headers.get('retry-after')) || 5) + i
      await sleep(Math.min(wait, 5))
    } finally { if (lock) try { rmdirSync(lock) } catch { /* gone already */ } }
    await sleep(wait)
  }
}

export async function load(sources) {
  for (const s of sources) {
    const k = place(s)
    if (pages.has(k)) continue
    const file = cached(k)
    if (file && existsSync(file)) { pages.set(k, readFileSync(file, 'utf8')); continue }
    try {
      const text = plain(article(await get(s.url)))
      pages.set(k, text)
      if (file) writeFileSync(file, text)
    } catch (e) { pages.set(k, /^404/.test(e.message) ? new Error('deze pagina bestaat niet') : e) }
  }
}

/** Of a page of Wikipedia only the article: no menus, no references, no lists of links at the end. */
const article = (html) => {
  const from = html.indexOf('mw-parser-output')
  if (from < 0) return html
  const to = html.indexOf('class="printfooter"', from)
  return '<div class="' + html.slice(from, to < 0 ? undefined : to)
    .replace(/<ol class="references[\s\S]*?<\/ol>/g, ' ').replace(/<div[^>]*class="navbox[\s\S]*$/, ' ')
}

const plain = (html) => html
  .replace(/<(script|style)[\s\S]*?<\/\1>/g, ' ').replace(/<sup[^>]*class="[^"]*reference[\s\S]*?<\/sup>/g, '')
  .replace(/<sup[^>]*>([\s\S]*?)<\/sup>/g, '$1').replace(/<\/?(a|b|i|em|strong|span|abbr|sub)\b[^>]*>/g, '')
  .replace(/<[^>]+>/g, ' ').replace(/&#(\d+);/g, (_, n) => String.fromCodePoint(+n)).replace(/&#x([0-9a-f]+);/gi, (_, n) => String.fromCodePoint(parseInt(n, 16)))
  .replace(/&nbsp;/g, ' ').replace(/&amp;/g, '&').replace(/&lt;/g, '<').replace(/&gt;/g, '>').replace(/&quot;/g, '"').replace(/&ndash;/g, '-')
  .replace(/[\u00a0\u2009\u202f\u200a]/g, ' ').replace(/[\u2013\u2212]/g, '-').replace(/\s+/g, ' ').replace(/ ([.,;:)])/g, '$1')

const evidence = (f) => f.ev.map((b) => {
  const other = b.match(/^((?:en|nl):[^=]+)=(.+)$/)
  return other ? [source(other[1]), other[2]] : [source(f.src), b]
})

function lookUp(f, show) {
  const out = { missing: [], found: [] }
  for (const [where, re] of evidence(f)) {
    const text = pages.get(place(where))
    if (text instanceof Error) { out.missing.push(`${where.name}: ${text.message}`); continue }
    const m = new RegExp(re, 'i').exec(text)
    if (!m) out.missing.push(`${where.name}: /${re}/`)
    else if (show) out.found.push(`…${text.slice(Math.max(0, m.index - 130), m.index + m[0].length + 130)}…`)
  }
  return out
}

// ---- the file the apps read ------------------------------------------------------------------------

/** What ships: links written out both ways, and only what the apps show. */
export function build(facts) {
  const by = new Map(facts.map((f) => [f.id, f]))
  const deeper = (id) => facts.filter((x) => !isMain(x.id) && parent(x.id) === id).map((x) => x.id)
  const wire = facts.map((f) => {
    const s = source(f.src)
    const main = isMain(f.id) ? f : by.get(parent(f.id))
    // A deeper fact goes deeper into what is left of its subject, and broader the way its main fact does.
    const down = deeper(main.id).filter((id) => id !== f.id)
    return { id: f.id, c: f.cat, t: f.topic, d: f.d, a: f.age, x: f.text, w: f.why, s: s.name, u: s.url, k: f.checked, n: down, b: main.broader, q: f.q }
  })
  return `{"format":1,"categories":${JSON.stringify(CATEGORIES)},"facts":[\n${wire.map((f) => JSON.stringify(f)).join(',\n')}\n]}\n`
}

async function main(args) {
  const [cmd, ...rest] = args
  const show = rest.includes('--toon')
  const only = rest.filter((a) => !a.startsWith('--'))
  if (cmd === 'lees') {
    const s = source(only[0])
    await load([s])
    const text = pages.get(place(s))
    if (text instanceof Error) return console.log(text.message)
    if (!only[1]) return console.log(text.slice(0, 4000))
    let n = 0, last = -1
    for (const m of text.matchAll(new RegExp(only[1], 'gi'))) {
      if (m.index < last) continue
      last = m.index + 250
      console.log(`…${text.slice(Math.max(0, m.index - 200), last)}…\n`)
      if (++n === 8) break
    }
    if (!n) console.log('niet gevonden')
    return
  }
  const files = only.filter((a) => a.endsWith('.jsonl'))
  const everything = read()
  if (cmd === 'zoek') return everything.filter((f) => new RegExp(only[0], 'i').test(f.text + ' ' + f.why)).forEach((f) => console.log(`${f.id} [${f.cat}] ${f.text}`))
  const facts = files.length ? read(files) : everything
  const errors = validate(facts, [...new Map([...everything, ...facts].map((f) => [f.id, f])).values()])
  const picked = only.filter((a) => !a.endsWith('.jsonl'))
  const mine = (id) => !picked.length || picked.includes(id) || picked.includes(parent(id))
  const say = errors.filter((e) => mine(e.split(':')[0]))
  if (say.length) console.log(say.join('\n'))
  console.log(`${facts.filter((f) => isMain(f.id)).length} hoofdfeitjes, ${facts.length} in totaal, ${facts.reduce((n, f) => n + (f.q?.length ?? 0), 0)} vragen, ${say.length} fouten`)
  if (cmd === 'check') { lookalikes(facts, everything).forEach((l) => console.log(l)); process.exitCode = say.length ? 1 : 0; return }
  if (cmd === 'bron') {
    const todo = facts.filter((f) => mine(f.id) && f.src && Array.isArray(f.ev))
    await load(todo.flatMap((f) => evidence(f).map(([where]) => where)))
    let bad = 0
    for (const f of todo) {
      const r = lookUp(f, show)
      if (r.missing.length) bad++
      if (r.missing.length || show) console.log(`\n${r.missing.length ? 'NIET GEVONDEN' : 'ok'} ${f.id}: ${f.text} | ${f.why}\n  ${[...r.missing.map((m) => 'mist ' + m), ...r.found].join('\n  ')}`)
    }
    console.log(`\n${todo.length - bad} van ${todo.length} teruggevonden in hun bron`)
    process.exitCode = bad || say.length ? 1 : 0
    return
  }
  if (say.length) { process.exitCode = 1; return }
  // An empty app is worse than an old one.
  if (facts.filter((f) => isMain(f.id)).length < 300) { console.log('minder dan 300 hoofdfeitjes: niet geschreven'); process.exitCode = 1; return }
  mkdirSync(dirname(OUT), { recursive: true })
  writeFileSync(OUT, build(facts))
  console.log(`geschreven: ${OUT.slice(ROOT.length + 1)}`)
}

if (process.argv[1] === fileURLToPath(import.meta.url)) await main(process.argv.slice(2))
