// E2E de la integracion PCI (fases 1-5) contra el backend y el servicio de voz en marcha (Node 20+, sin dependencias):
//   node tests/e2e/asistente-e2e.mjs http://localhost:8080 <usuario> <contraseña>
// Recorre: voz -> texto -> recomendacion, jerga peruana, continuacion sin repetir, ficha de "la primera",
// sin spoilers, genero aprendido por el modelo de Python y analisis de gustos. La frase de voz es una grabacion
// sintetica (TTS local) de "Recomiéndame una película de terror para esta noche".
import { readFileSync } from 'node:fs'

const [base, username, password] = process.argv.slice(2)
if (!password) { console.error('Uso: node tests/e2e/asistente-e2e.mjs <url> <usuario> <contraseña>'); process.exit(2) }
const out = []
const check = (name, ok, detail = '') => { out.push(`${ok ? 'OK  ' : 'FAIL'} ${name}${detail ? ' — ' + detail : ''}`); if (!ok) process.exitCode = 1 }
const login = await (await fetch(base + '/api/auth/login', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ username, password }) })).json()
const H = { Authorization: 'Bearer ' + login.token }
const uid = login.userId
let ms = 0
const ask = async (message) => {
  const t = Date.now()
  const d = await (await fetch(base + '/api/assistant', { method: 'POST', headers: { ...H, 'Content-Type': 'application/json' }, body: JSON.stringify({ userId: uid, message }) })).json()
  ms = Date.now() - t
  return d
}
const genres = (d) => d.items.map((c) => c.title.genres)

const status = await (await fetch(base + '/api/voice/status', { headers: H })).json()
check('servicio de voz activo', status.available === true)
if (status.available) {
  const t = Date.now()
  const r = await fetch(base + '/api/voice/transcribe', { method: 'POST', headers: { ...H, 'Content-Type': 'audio/wav' },
    body: readFileSync(new URL('./fixtures/frase-terror.wav', import.meta.url)) })
  const v = await r.json()
  check('voz a texto', r.status === 200 && /terror/i.test(v.text), `«${v.text}» en ${Date.now() - t} ms`)
  const d = await ask(v.text)
  check('la frase dictada da recomendaciones de terror', d.intent === 'recomendacion' && d.items.length > 0 && genres(d).every((g) => g.includes('Terror')), `${ms} ms`)
}

let d = await ask('pásame una peli pa chillar con mi jerma')
check('jerga peruana', d.intent === 'recomendacion' && d.understood.expresiones?.length >= 2 && d.items.every((c) => c.title.type === 'PELICULA'),
  `${d.understood.expresiones?.join(', ')} · ${ms} ms`)
const first = d.items[0].title
const shown = new Set(d.items.map((c) => c.title.id))
d = await ask('otra')
check('continuación sin repetir', d.understood.continuaConversacion === true && d.items.every((c) => !shown.has(c.title.id)), `${ms} ms`)
d = await ask('pásame una peli pa chillar con mi jerma')
const firstAgain = d.items[0].title
d = await ask('¿de qué trata la primera?')
check('ficha de «la primera»', d.intent === 'ficha' && d.items[0]?.title.id === firstAgain.id, `${firstAgain.title} · ${ms} ms`)
d = await ask('¿y quién la dirige?')
check('referencia «la dirige»', d.intent === 'ficha' && d.message.includes(firstAgain.director), d.message.slice(0, 70))
d = await ask('¿cómo termina?')
check('sin spoilers', d.intent === 'spoiler' && d.message.startsWith('Sin spoilers'))
d = await ask('algo con una casa embrujada')
check('género aprendido (modelo de Python)', d.understood.generoAprendido?.genero === 'Terror' && genres(d).every((g) => g.includes('Terror')),
  JSON.stringify(d.understood.generoAprendido))
d = await ask('analiza mis gustos')
check('análisis de gustos', d.intent === 'analisis' && d.analysis.generos.length > 0)
d = await ask('nos vidrios')
check('despedida en jerga', d.intent === 'despedida')

console.log(out.join('\n'))
console.log(process.exitCode ? 'HAY FALLOS' : `Todo correcto (${out.length} comprobaciones; ${first.title} fue la primera recomendación)`)
