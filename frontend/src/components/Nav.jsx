import React, { useContext, useEffect, useRef, useState } from 'react'
import { AppContext } from '../App.jsx'
import Sphere from './Sphere.jsx'

const LINKS = [['inicio', 'Inicio'], ['explorar', 'Explorar'], ['mi-contenido', 'Mi contenido'], ['perfil', 'Perfil'], ['ai', 'StreamFlix AI'], ['admin', 'Administración']]
const ADMIN_ONLY = ['admin'] // Evidencias se abre desde Administración

export default function Nav({ page }) {
  const { me, logout, users, userId, setUserId, go, theme, toggleTheme } = useContext(AppContext)
  const admin = me.role === 'ADMIN'
  const [open, setOpen] = useState(false)
  const ref = useRef(null)
  // publica el alto real de la barra en --nav-h para que las paginas a pantalla completa no desborden
  useEffect(() => {
    const ro = new ResizeObserver(([e]) => document.documentElement.style.setProperty('--nav-h', Math.ceil(e.target.getBoundingClientRect().bottom) + 'px'))
    ro.observe(ref.current)
    return () => ro.disconnect()
  }, [])
  return (
    <header className="nav glass" ref={ref}>
      <a className="brand" href="#/inicio" aria-label="StreamFlix AI, inicio">
        <span className="brand-mark" />Stream<b>Flix</b><em>AI</em>
      </a>
      <button className="icon-btn nav-burger" onClick={() => setOpen(!open)} aria-label="Menú" aria-expanded={open}>☰</button>
      <nav className={open ? 'open' : ''} onClick={() => setOpen(false)}>
        {LINKS.filter(([k]) => admin || !ADMIN_ONLY.includes(k)).map(([k, label]) => (
          <a key={k} href={`#/${k}`} className={page === k ? 'active' : ''} aria-current={page === k ? 'page' : undefined}>
            {k === 'ai' && <span className="dot" />}{label}
          </a>
        ))}
      </nav>
      <div className="nav-right">
        <button className="icon-btn" onClick={toggleTheme} aria-label={theme === 'dark' ? 'Cambiar a tema blanco' : 'Cambiar a tema oscuro'} title={theme === 'dark' ? 'Tema blanco' : 'Tema oscuro'}>{theme === 'dark' ? '☀' : '☾'}</button>
        <button className="mini-sphere" onClick={() => go('ai')} aria-label="Abrir StreamFlix AI DJ"><Sphere size={34} state="idle" mini /></button>
        {admin ? (
          <label className="user-select" title={`${me.name}: elige qué perfil ver en la plataforma`}>
            <span className="avatar" aria-hidden="true">{me.name[0]}</span>
            <select value={userId} onChange={(e) => setUserId(Number(e.target.value))} aria-label="Ver la plataforma como">
              {users.map((u) => <option key={u.id} value={u.id}>{u.name}</option>)}
            </select>
          </label>
        ) : (
          <span className="user-select"><span className="avatar">{me.name[0]}</span><span className="user-name">{me.name}</span></span>
        )}
        <button className="btn ghost logout" onClick={logout}>Salir</button>
      </div>
    </header>
  )
}
