// E2E contra el backend en marcha (Node 20+, sin dependencias):
//   node tests/e2e/e2e.mjs http://localhost:8080 <contraseña admin> <ruta a un .mp4> <carpeta STREAMFLIX>
import { readFileSync, readdirSync } from 'node:fs'
import { join } from 'node:path'
const [base, adminPw, videoPath, mediaDir] = process.argv.slice(2)
const out = []
const check = (name, ok, detail = '') => { out.push(`${ok ? 'OK  ' : 'FAIL'} ${name}${detail ? ' — ' + detail : ''}`); if (!ok) process.exitCode = 1 }
const call = async (path, { method = 'GET', token, body, form, headers = {} } = {}) => {
  const h = { ...headers, ...(token ? { Authorization: 'Bearer ' + token } : {}), ...(body ? { 'Content-Type': 'application/json' } : {}) }
  const r = await fetch(base + path, { method, headers: h, body: form ?? (body ? JSON.stringify(body) : undefined) })
  const buf = Buffer.from(await r.arrayBuffer())
  let json = null; try { json = JSON.parse(buf.toString('utf8')) } catch {}
  return { status: r.status, json, size: buf.length, type: r.headers.get('content-type') }
}

const user = 'maria_' + Date.now().toString(36)
let r = await call('/api/auth/register', { method: 'POST', body: { username: user, password: 'claveSegura1', name: 'María Demo', age: 28, favoriteGenres: ['Ciencia ficción', 'Drama'] } })
check('registro de cliente', r.status === 200 && r.json.role === 'USUARIO', `${r.status} rol=${r.json?.role} userId=${r.json?.userId}`)
const ut = r.json.token, uid = r.json.userId
r = await call(`/api/users/${uid}/home`, { token: ut })
check('inicio personalizado del cliente nuevo', r.status === 200 && r.json.rows[0].items.length > 0, `${r.json?.rows?.[0]?.items?.length} recomendaciones`)
check('cliente bloqueado en /api/admin', (await call('/api/admin/accounts', { token: ut })).status === 403)
check('cliente bloqueado con ruta trucada', (await call('/api/users;x', { token: ut })).status === 403)

const at = (await call('/api/auth/login', { method: 'POST', body: { username: 'admin', password: adminPw } })).json.token
r = await call('/api/admin/titles', { method: 'POST', token: at, body: { title: 'Prueba Real E2E', type: 'SERIE', genres: ['Ciencia ficción'], subgenre: 'Espacial', year: 2026, durationMin: 45, episodes: 3, director: 'Equipo StreamFlix', actors: ['Reparto Demo'], description: 'Título creado en la verificación de extremo a extremo.', keywords: ['prueba'] } })
check('admin crea título', r.status === 200, `id=${r.json?.id}`)
const tid = r.json.id
r = await call(`/api/admin/titles/${tid}/episodes`, { method: 'POST', token: at, body: { name: 'Piloto' } })
check('admin crea capítulo', r.status === 200 && r.json.number === 1)

const form = new FormData()
form.append('kind', 'VIDEO')
form.append('file', new Blob([readFileSync(videoPath)], { type: 'video/mp4' }), 'trailer-original.mp4')
r = await call(`/api/admin/titles/${tid}/media`, { method: 'POST', token: at, form })
check('subida de mp4 real', r.status === 200 && r.json.kind === 'VIDEO', `${r.json?.path} ${r.json?.sizeBytes} bytes`)

r = await call(`/api/titles/${tid}?userId=${uid}`, { token: ut })
const url = r.json.media[0].url
check('el cliente ve el título con su vídeo', r.status === 200 && r.json.media.length === 1)
r = await call(url)
check('streaming con URL firmada (sin cabecera de sesión)', r.status === 200 && r.type === 'video/mp4', `${r.size} bytes`)
r = await call(url, { headers: { Range: 'bytes=1000-1999' } })
check('petición Range para avanzar en el vídeo', r.status === 206 && r.size === 1000, `${r.status} ${r.size} bytes`)
check('firma manipulada rechazada', (await call(url.replace(/sig=[^&]+/, 'sig=x'))).status === 403)

r = await call(`/api/titles?q=prueba%20real`, { token: ut })
check('el título nuevo aparece en la búsqueda', r.json.some((c) => c.title.id === tid))
r = await call(`/api/users/${uid}/watch/${tid}`, { method: 'POST', token: ut, body: { percent: 50, rating: 5 } })
check('progreso y calificación guardados', r.status === 200 && r.json.percentCompleted === 50 && r.json.rating === 5)

const dir = join(mediaDir, 'PELICULAS', 'PELICULA_' + String(tid).padStart(3, '0'))
const info = JSON.parse(readFileSync(join(dir, 'informacion.json'), 'utf8'))
check('carpeta e informacion.json', info.nombre === 'Prueba Real E2E' && info.capitulos.length === 1,
  `${readdirSync(dir).join(', ')} · capitulos/${readdirSync(join(dir, 'capitulos')).join(', ')}`)
console.log(out.join('\n'))
