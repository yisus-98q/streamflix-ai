import React, { useContext, useEffect, useState } from 'react'
import { Survey } from './Insights.jsx'
import { AppContext } from '../App.jsx'
import { api } from '../api.js'
import Grid from '../components/Grid.jsx'

const GENRES = ['Acción', 'Aventura', 'Suspenso', 'Terror', 'Ciencia ficción', 'Fantasía', 'Animación', 'Drama', 'Romance', 'Comedia', 'Documental', 'Crimen']
const MODELS = [['hybrid', 'Híbrido'], ['collaborative', 'Colaborativo'], ['content', 'Contenido'], ['tree', 'Árbol de decisión'], ['popularity', 'Popularidad (sistema anterior)']]

export default function Profile() {
  const { me, userId, version, refresh, notify } = useContext(AppContext)
  const [data, setData] = useState(null)
  const [prefs, setPrefs] = useState(null)
  const [cfg, setCfg] = useState(() => JSON.parse(localStorage.getItem('sf-rec') || 'null') || { model: 'hybrid', wc: 0.5, wb: 0.4, wp: 0.1 })
  const [recs, setRecs] = useState(null)

  useEffect(() => {
    api.user(userId).then((d) => { setData(d); setPrefs({ ...d.user }) })
  }, [userId, version])
  useEffect(() => {
    localStorage.setItem('sf-rec', JSON.stringify(cfg))
    const t = setTimeout(() => api.recommendations(userId, { k: 12, model: cfg.model, ...(cfg.model === 'hybrid' ? { wc: cfg.wc, wb: cfg.wb, wp: cfg.wp } : {}) }).then(setRecs), 200)
    return () => clearTimeout(t)
  }, [cfg, userId, version])

  if (!data || !prefs) return <div className="loader" />
  const u = data.user, a = data.analysis
  const toggleGenre = (g) => setPrefs({ ...prefs, favoriteGenres: prefs.favoriteGenres.includes(g) ? prefs.favoriteGenres.filter((x) => x !== g) : [...prefs.favoriteGenres, g].slice(0, 5) })
  const save = async () => {
    await api.preferences(userId, { favoriteGenres: prefs.favoriteGenres, prefersRecent: prefs.prefersRecent, preferredDuration: prefs.preferredDuration })
    notify('Preferencias guardadas: las recomendaciones se recalculan')
    refresh()
  }
  const sum = cfg.wc + cfg.wb + cfg.wp || 1

  return (
    <div className="profile">
      <h1 className="page-title">Perfil</h1>
      <div className="profile-grid">
        <section className="glass panel rise">
          <div className="profile-head">
            <span className="avatar big">{u.name[0]}</span>
            <div><h2>{u.name}</h2><p className="muted">Usuario de prueba #{u.id} · {u.age} años · datos ficticios</p></div>
          </div>
          <div className="kpis">
            <div><b>{a.titulosVistos}</b><span>títulos vistos</span></div>
            <div><b>{a.horasVistas}</b><span>horas</span></div>
            <div><b>{a.porcentajeMedioVisto} %</b><span>completado medio</span></div>
            <div><b>{a.abandonados}</b><span>abandonados</span></div>
          </div>
          <h3>Afinidad por género (según tu historial)</h3>
          {a.generos.slice(0, 7).map((g) => (
            <div key={g.genero} className="bar-line">
              <span>{g.genero} <small className="muted">{g.vistos} vistos</small></span>
              <div className="bar"><span style={{ width: g.afinidad * 100 + '%' }} /></div>
              <b>{Math.round(g.afinidad * 100)}</b>
            </div>
          ))}
          {a.rutaGeneroFavorito?.length > 0 && <p className="muted">Tu género favorito en el catálogo: {a.rutaGeneroFavorito.join(' › ')}</p>}
          <h3>Usuarios con gustos parecidos</h3>
          <ul className="neighbors">{a.usuariosAfines.map((n) => <li key={n.usuario}>{n.usuario} <small className="muted">similitud {n.similitud}</small></li>)}</ul>
        </section>

        <section className="glass panel rise" style={{ animationDelay: '90ms' }}>
          <h3>Preferencias</h3>
          <p className="muted">Géneros favoritos (máx. 5)</p>
          <div className="chips">
            {GENRES.map((g) => <button key={g} className={'chip-btn' + (prefs.favoriteGenres.includes(g) ? ' on' : '')} onClick={() => toggleGenre(g)} aria-pressed={prefs.favoriteGenres.includes(g)}>{g}</button>)}
          </div>
          <label className="switch"><input type="checkbox" checked={prefs.prefersRecent} onChange={(e) => setPrefs({ ...prefs, prefersRecent: e.target.checked })} /> Prefiero estrenos y títulos recientes</label>
          <label>Duración preferida
            <select value={prefs.preferredDuration} onChange={(e) => setPrefs({ ...prefs, preferredDuration: e.target.value })}>
              <option value="CORTA">Corta (menos de 100 min)</option><option value="MEDIA">Media</option><option value="LARGA">Larga (más de 130 min)</option>
            </select>
          </label>
          <button className="btn primary" onClick={save}>Guardar preferencias</button>

          <h3 style={{ marginTop: 28 }}>Configuración de recomendaciones</h3>
          <label>Modelo
            <select value={cfg.model} onChange={(e) => setCfg({ ...cfg, model: e.target.value })}>
              {MODELS.map(([k, l]) => <option key={k} value={k}>{l}</option>)}
            </select>
          </label>
          {cfg.model === 'hybrid' && (
            <div className="weights">
              {[['wc', 'Colaborativo'], ['wb', 'Contenido'], ['wp', 'Popularidad']].map(([k, l]) => (
                <label key={k}>{l}: <b>{Math.round((cfg[k] / sum) * 100)} %</b>
                  <input type="range" min="0" max="1" step="0.05" value={cfg[k]} onChange={(e) => setCfg({ ...cfg, [k]: Number(e.target.value) })} />
                </label>
              ))}
              <p className="muted">Los pesos se normalizan para que sumen 100 %.</p>
            </div>
          )}
        </section>
      </div>
      {me.role !== 'ADMIN' && <section className="glass panel"><h2>Encuesta de satisfacción</h2><Survey /></section>}
      <h2 className="section-title">Vista previa: {recs?.model} {recs && <small className="muted">· {recs.ms} ms</small>}</h2>
      <Grid items={recs?.items} />
    </div>
  )
}
