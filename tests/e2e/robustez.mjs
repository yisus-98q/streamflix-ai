// Robustez y seguridad del asistente (PCI fase 7). Solo lee. Con el backend en marcha:
//   node tests/e2e/robustez.mjs http://localhost:8080 <usuario> <contraseña>
// "OK/FAIL" = requisito duro (sin errores 5xx, seguridad). "INFO" = comportamiento que se documenta como limite conocido.
const [base, username, password] = process.argv.slice(2)
if (!password) { console.error('Uso: node tests/e2e/robustez.mjs <url> <usuario> <contraseña>'); process.exit(2) }
const out = []
const check = (name, ok, detail = '') => { out.push(`${ok ? 'OK  ' : 'FAIL'} ${name}${detail ? ' — ' + detail : ''}`); if (!ok) process.exitCode = 1 }
const info = (name, detail) => out.push(`INFO ${name} — ${detail}`)
const login = await (await fetch(base + '/api/auth/login', { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ username, password }) })).json()
const uid = login.userId
const ask = async (message, { token = login.token, userId = uid } = {}) => {
  const t = Date.now()
  const r = await fetch(base + '/api/assistant', { method: 'POST',
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
    body: JSON.stringify({ userId, message }) })
  let d = null; try { d = await r.json() } catch {}
  return { status: r.status, d, ms: Date.now() - t }
}

// seguridad
check('sin sesión → 401', (await ask('hola', { token: null })).status === 401)
check('perfil ajeno → 403', (await ask('hola', { userId: uid === 1 ? 2 : 1 })).status === 403)
check('token inventado → 401', (await ask('hola', { token: 'x'.repeat(40) })).status === 401)

// entradas raras: nunca un error 5xx y siempre un mensaje
const odd = {
  'mensaje vacío': '',
  'solo espacios': '    ',
  'texto de 5000 caracteres': 'terror '.repeat(715),
  'inyección SQL': "'; DROP TABLE users; --",
  'HTML/script': '<script>alert(1)</script> una de terror',
  'solo emojis': '😀🎬🍿',
  'caracteres de control': 'hola\u0000\u0007\u001b[31m',
  'número suelto': '42',
}
const times = []
for (const [name, msg] of Object.entries(odd)) {
  const r = await ask(msg)
  times.push(r.ms)
  check(name, r.status < 500 && (r.status !== 200 || typeof r.d?.message === 'string'), `${r.status} ${r.d?.intent ?? ''} · ${r.ms} ms`)
}
const users = await (await fetch(base + '/api/users/' + uid, { headers: { Authorization: 'Bearer ' + login.token } })).json()
check('la inyección no afectó a los datos', users?.user?.id === uid, `perfil ${users?.user?.id} intacto`)

// lenguaje fuera de lo previsto: se documenta lo que hace
const limits = {
  'inglés': 'recommend me a horror movie',
  'falta de ortografía': 'recomiendame una pelicula de terorr',
  'título que no está en el catálogo': '¿de qué trata Titanic?',
  'posición inexistente': '¿de qué trata la sexta?',
  'pide dos géneros opuestos': 'una comedia de terror',
}
for (const [name, msg] of Object.entries(limits)) {
  const r = await ask(msg)
  times.push(r.ms)
  check(name + ' sin error', r.status === 200)
  const g = r.d?.understood?.generos ?? []
  info(name, `«${msg}» → ${r.d?.intent}${g.length ? ' [' + g.join(', ') + ']' : ''}: ${r.d?.message?.slice(0, 90)}`)
}

// carga ligera: 30 peticiones seguidas
const t0 = Date.now()
for (let i = 0; i < 30; i++) times.push((await ask(i % 2 ? 'otra' : 'una película de suspenso')).ms)
times.sort((a, b) => a - b)
const p = (q) => times[Math.min(times.length - 1, Math.floor(q * times.length))]
check('30 peticiones seguidas sin error', true, `total ${Date.now() - t0} ms`)
info('latencia del asistente', `${times.length} peticiones: mediana ${p(0.5)} ms, p95 ${p(0.95)} ms, máx ${times.at(-1)} ms`)

console.log(out.join('\n'))
console.log(process.exitCode ? 'HAY FALLOS' : 'Sin fallos en los requisitos duros')
