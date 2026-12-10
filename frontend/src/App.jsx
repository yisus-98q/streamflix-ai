import React, { useCallback, useEffect, useState } from 'react'
import { api, session } from './api.js'
import Nav from './components/Nav.jsx'
import TitleModal from './components/TitleModal.jsx'
import Player from './components/Player.jsx'
import Home from './pages/Home.jsx'
import Explore from './pages/Explore.jsx'
import Library from './pages/Library.jsx'
import Profile from './pages/Profile.jsx'
import Assistant from './pages/Assistant.jsx'
import Insights from './pages/Insights.jsx'
import Login from './pages/Login.jsx'
import Admin from './pages/Admin.jsx'

export const AppContext = React.createContext(null)

const PAGES = { inicio: Home, explorar: Explore, 'mi-contenido': Library, perfil: Profile, ai: Assistant, evidencias: Insights, admin: Admin }
const ADMIN_PAGES = ['evidencias', 'admin']
const pageFromHash = () => {
  const p = window.location.hash.replace('#/', '')
  return PAGES[p] ? p : 'inicio'
}

export default function App() {
  const [me, setMe] = useState(null)                       // cuenta con sesion: { role: ADMIN | USUARIO, userId, name }
  const [checking, setChecking] = useState(() => !!session.token())
  const [page, setPage] = useState(pageFromHash)
  const [userId, setUserId] = useState(() => Number(localStorage.getItem('sf-user')) || 1)
  const [users, setUsers] = useState([])
  const [modal, setModal] = useState(null)      // id del titulo abierto
  const [playing, setPlaying] = useState(null)  // titulo en reproduccion
  const [version, setVersion] = useState(0)     // sube cuando cambian datos del usuario
  const [toast, setToast] = useState(null)
  const [error, setError] = useState(null)
  // Tema: blanco por defecto; el oscuro queda disponible con el boton de la barra superior
  const [theme, setTheme] = useState(() => localStorage.getItem('sf-theme') || 'light')

  useEffect(() => {
    const on = () => setPage(pageFromHash())
    window.addEventListener('hashchange', on)
    return () => window.removeEventListener('hashchange', on)
  }, [])
  useEffect(() => {
    if (session.token()) api.me().then(setMe).catch(() => {}).finally(() => setChecking(false))
    const out = () => setMe(null)
    window.addEventListener('sf-logout', out)
    return () => window.removeEventListener('sf-logout', out)
  }, [])
  useEffect(() => {
    if (!me) return
    setError(null)
    if (me.role === 'ADMIN') api.users().then(setUsers).catch((e) => setError(e.message))
    else setUsers([{ id: me.userId, name: me.name }])
  }, [me])
  useEffect(() => { localStorage.setItem('sf-user', userId) }, [userId])
  useEffect(() => {
    document.documentElement.dataset.theme = theme
    document.querySelector('meta[name=theme-color]')?.setAttribute('content', theme === 'dark' ? '#070a14' : '#fbfaf7')
    localStorage.setItem('sf-theme', theme)
  }, [theme])
  useEffect(() => { setModal(null); window.scrollTo({ top: 0, behavior: 'smooth' }) }, [page])

  const go = (p) => { window.location.hash = '#/' + p }
  const refresh = useCallback(() => setVersion((v) => v + 1), [])
  const notify = useCallback((msg) => {
    setToast(msg)
    clearTimeout(window.__sfToast)
    window.__sfToast = setTimeout(() => setToast(null), 2600)
  }, [])

  const logout = () => { api.logout().catch(() => {}); session.set(null); setMe(null) }
  const activeUser = me && me.role !== 'ADMIN' ? me.userId : userId // un usuario solo ve su propio perfil
  const ctx = { me, logout, theme, toggleTheme: () => setTheme((t) => (t === 'dark' ? 'light' : 'dark')), userId: activeUser, setUserId, users, go, openTitle: setModal, play: setPlaying, version, refresh, notify }
  const Page = ADMIN_PAGES.includes(page) && me?.role !== 'ADMIN' ? Home : PAGES[page] // la proteccion real esta en el backend

  if (checking) return <div className="loader" />
  if (!me) return <Login onLogin={setMe} />

  return (
    <AppContext.Provider value={ctx}>
      <Nav page={page} />
      {error ? (
        <div className="offline glass">
          <h2>No se puede conectar con el backend</h2>
          <p>{error}</p>
          <p>Inicia el backend con <code>mvnw -pl backend spring-boot:run</code> y recarga la página.</p>
        </div>
      ) : (
        <main key={page + activeUser} className="page fade-in">
          <Page />
        </main>
      )}
      <footer className="footer">StreamFlix AI · Proyecto académico · Catálogo, usuarios y métricas con <b>datos ficticios</b></footer>
      {modal && <TitleModal id={modal} onClose={() => setModal(null)} />}
      {playing && <Player title={playing} onClose={() => { setPlaying(null); refresh() }} />}
      {toast && <div className="toast glass">{toast}</div>}
    </AppContext.Provider>
  )
}
