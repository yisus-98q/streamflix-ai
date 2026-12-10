import React, { useEffect, useState } from 'react'
import { api, session } from '../api.js'
import Sphere from '../components/Sphere.jsx'
import Poster from '../components/Poster.jsx'

export default function Login({ onLogin }) {
  const [username, setUsername] = useState('')
  const [password, setPassword] = useState('')
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  const [leaving, setLeaving] = useState(false)
  const [titles, setTitles] = useState([])
  const [mode, setMode] = useState('login') // login | registro
  const [reg, setReg] = useState({ name: '', age: '', favoriteGenres: [] })
  const [genres, setGenres] = useState([])
  useEffect(() => { api.showcase().then(setTitles).catch(() => {}) }, [])
  useEffect(() => {
    if (mode !== 'registro' || genres.length) return
    const names = (n) => (n.level === 'GENERO' ? [n.name] : (n.children || []).flatMap(names))
    api.genres().then((root) => setGenres(names(root))).catch(() => {})
  }, [mode, genres.length])
  const toggleGenre = (g) => setReg((r) => ({
    ...r, favoriteGenres: r.favoriteGenres.includes(g) ? r.favoriteGenres.filter((x) => x !== g) : [...r.favoriteGenres, g].slice(0, 5),
  }))
  const rows = [0, 1, 2, 3].map((i) => titles.filter((_, j) => j % 4 === i))

  const submit = async (e) => {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      const r = mode === 'registro'
        ? await api.register({ username, password, name: reg.name, age: Number(reg.age), favoriteGenres: reg.favoriteGenres })
        : await api.login(username, password)
      session.set(r.token)
      setLeaving(true) // sale hacia la izquierda y entra la plataforma
      setTimeout(() => onLogin(r), 550)
    } catch (x) {
      setError(x.message)
    } finally {
      setBusy(false)
    }
  }

  return (
    <main className={'login' + (leaving ? ' login-leave' : '')}>
      <div className="login-wall" aria-hidden="true">
        {rows.map((row, i) => row.length > 0 && (
          <div key={i} className="wall-row" style={{ animationDuration: `${80 + i * 18}s` }}>
            {[...row, ...row].map((t, k) => <div key={k} className="wall-poster"><Poster title={t} /></div>)}
          </div>
        ))}
      </div>
      <div className="login-veil" />
      <form className="login-card glass" onSubmit={submit}>
        <div className="login-sphere"><Sphere size={150} state={busy ? 'thinking' : username || password ? 'listening' : 'idle'} /></div>
        <h1 className="brand login-brand"><span className="brand-mark" />Stream<b>Flix</b><em>AI</em></h1>
        <p className="muted">{mode === 'registro' ? 'Crea tu cuenta de cliente' : 'Inicia sesión para ver tus recomendaciones'}</p>
        <label>Usuario
          <input value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="username" required autoFocus />
        </label>
        <label>Contraseña
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} required
            autoComplete={mode === 'registro' ? 'new-password' : 'current-password'} minLength={mode === 'registro' ? 8 : undefined} />
        </label>
        {mode === 'registro' && (
          <>
            <label>Nombre
              <input value={reg.name} onChange={(e) => setReg({ ...reg, name: e.target.value })} autoComplete="name" maxLength={120} required />
            </label>
            <label>Edad
              <input type="number" min="13" max="110" value={reg.age} onChange={(e) => setReg({ ...reg, age: e.target.value })} required />
            </label>
            <fieldset className="reg-genres">
              <legend>Géneros favoritos (1 a 5)</legend>
              <div className="chips">
                {genres.map((g) => (
                  <button type="button" key={g} className={'chip-btn' + (reg.favoriteGenres.includes(g) ? ' on' : '')}
                    aria-pressed={reg.favoriteGenres.includes(g)} onClick={() => toggleGenre(g)}>{g}</button>
                ))}
              </div>
            </fieldset>
          </>
        )}
        {error && <p className="login-error" role="alert">{error}</p>}
        <button className="btn primary" disabled={busy || (mode === 'registro' && reg.favoriteGenres.length === 0)}>
          {busy ? 'Un momento…' : mode === 'registro' ? 'Crear cuenta' : 'Entrar'}
        </button>
        <button type="button" className="btn ghost" onClick={() => { setMode(mode === 'registro' ? 'login' : 'registro'); setError(null) }}>
          {mode === 'registro' ? '¿Ya tienes cuenta? Inicia sesión' : '¿Eres nuevo? Crea tu cuenta'}
        </button>
        <p className="tiny muted">Cuentas de demostración: <code>usuario1</code> … <code>usuario200</code> y <code>admin</code>. Las contraseñas están en el README.</p>
      </form>
    </main>
  )
}
