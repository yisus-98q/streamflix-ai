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
  useEffect(() => { api.showcase().then(setTitles).catch(() => {}) }, [])
  const rows = [0, 1, 2, 3].map((i) => titles.filter((_, j) => j % 4 === i))

  const submit = async (e) => {
    e.preventDefault()
    setBusy(true)
    setError(null)
    try {
      const r = await api.login(username, password)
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
        <p className="muted">Inicia sesión para ver tus recomendaciones</p>
        <label>Usuario
          <input value={username} onChange={(e) => setUsername(e.target.value)} autoComplete="username" required autoFocus />
        </label>
        <label>Contraseña
          <input type="password" value={password} onChange={(e) => setPassword(e.target.value)} autoComplete="current-password" required />
        </label>
        {error && <p className="login-error" role="alert">{error}</p>}
        <button className="btn primary" disabled={busy}>{busy ? 'Entrando…' : 'Entrar'}</button>
        <p className="tiny muted">Cuentas de demostración: <code>usuario1</code> … <code>usuario200</code> y <code>admin</code>. Las contraseñas están en el README.</p>
      </form>
    </main>
  )
}
