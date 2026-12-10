// Cliente de la API REST del backend (ver backend/.../*Controller.java)
export const session = {
  token: () => localStorage.getItem('sf-token'),
  set: (t) => (t ? localStorage.setItem('sf-token', t) : localStorage.removeItem('sf-token')),
}

async function req(path, opts = {}) {
  const token = session.token()
  const res = await fetch('/api' + path, {
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: 'Bearer ' + token } : {}) },
    ...opts,
    body: opts.body ? JSON.stringify(opts.body) : undefined,
  })
  const data = await res.json().catch(() => ({}))
  if (res.status === 401 && path !== '/auth/login') { session.set(null); window.dispatchEvent(new Event('sf-logout')) }
  if (!res.ok && res.status !== 202) throw new Error(data.error || `Error ${res.status}`)
  return data
}

// Subida multipart: el navegador pone el Content-Type con su boundary, por eso no pasa por req()
async function upload(path, form) {
  const token = session.token()
  const res = await fetch('/api' + path, { method: 'POST', headers: token ? { Authorization: 'Bearer ' + token } : {}, body: form })
  const data = await res.json().catch(() => ({}))
  if (!res.ok) throw new Error(data.error || `Error ${res.status}`)
  return data
}

const qs = (o) => {
  const p = Object.entries(o).filter(([, v]) => v !== undefined && v !== null && v !== '')
  return p.length ? '?' + new URLSearchParams(p).toString() : ''
}

export const api = {
  login: (username, password) => req('/auth/login', { method: 'POST', body: { username, password } }),
  me: () => req('/auth/me'),
  showcase: () => req('/auth/showcase'),
  logout: () => req('/auth/logout', { method: 'POST' }),
  users: () => req('/users'),
  user: (id) => req(`/users/${id}`),
  home: (id) => req(`/users/${id}/home`),
  library: (id) => req(`/users/${id}/library`),
  titles: (params) => req('/titles' + qs(params)),
  title: (id, userId) => req(`/titles/${id}` + qs({ userId })),
  genres: () => req('/genres'),
  recommendations: (id, params) => req(`/users/${id}/recommendations` + qs(params)),
  explain: (id, titleId) => req(`/users/${id}/explain/${titleId}`),
  toggleList: (id, titleId) => req(`/users/${id}/my-list/${titleId}`, { method: 'POST' }),
  toggleFavorite: (id, titleId) => req(`/users/${id}/favorite/${titleId}`, { method: 'POST' }),
  watch: (id, titleId, percent, rating) => req(`/users/${id}/watch/${titleId}`, { method: 'POST', body: { percent, rating } }),
  preferences: (id, body) => req(`/users/${id}/preferences`, { method: 'PUT', body }),
  chat: (userId, message) => req('/assistant', { method: 'POST', body: { userId, message } }),
  // audio grabado (Blob webm/ogg): el navegador pone su Content-Type
  transcribe: (blob) => upload('/voice/transcribe', blob),
  voiceStatus: () => req('/voice/status'),
  evaluation: () => req('/evaluation'),
  runEvaluation: () => req('/evaluation/run', { method: 'POST' }),
  tree: () => req('/decision-tree'),
  stats: () => req('/stats'),
  survey: () => req('/survey'),
  sendSurvey: (body) => req('/survey', { method: 'POST', body }),
  register: (body) => req('/auth/register', { method: 'POST', body }),
  // administracion (el backend exige rol ADMIN en todo /api/admin)
  createTitle: (body) => req('/admin/titles', { method: 'POST', body }),
  updateTitle: (id, body) => req(`/admin/titles/${id}`, { method: 'PUT', body }),
  addEpisode: (id, name) => req(`/admin/titles/${id}/episodes`, { method: 'POST', body: { name } }),
  uploadMedia: (id, kind, file, episodeId) => {
    const f = new FormData()
    f.append('kind', kind)
    if (episodeId) f.append('episodeId', episodeId)
    f.append('file', file)
    return upload(`/admin/titles/${id}/media`, f)
  },
  scanMedia: (id) => req(`/admin/titles/${id}/scan`, { method: 'POST' }),
  retireMedia: (id, assetId) => req(`/admin/titles/${id}/media/${assetId}`, { method: 'DELETE' }),
  production: (id) => req(`/admin/titles/${id}/production`),
  saveProduction: (id, body) => req(`/admin/titles/${id}/production`, { method: 'PUT', body }),
  accounts: () => req('/admin/accounts'),
  setRole: (username, role) => req(`/admin/accounts/${encodeURIComponent(username)}/role`, { method: 'PUT', body: { role } }),
}

export const fmt = {
  dur: (t) => (t.type === 'SERIE' ? `${t.episodes} episodios · ${t.durationMin} min` : `${Math.floor(t.durationMin / 60)} h ${t.durationMin % 60} min`),
  pct: (x, d = 1) => `${(x * 100).toFixed(d)} %`,
  n: (x, d = 3) => (x == null ? '—' : Number(x).toFixed(d)),
}
