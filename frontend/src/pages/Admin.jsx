import React, { useContext, useEffect, useState } from 'react'
import { AppContext } from '../App.jsx'
import { api } from '../api.js'
import Insights from './Insights.jsx'

// Panel de administracion. La interfaz solo se muestra al ADMIN, pero la proteccion real esta en el backend (/api/admin).
const EMPTY = { title: '', type: 'PELICULA', genres: [], subgenre: '', year: new Date().getFullYear(), durationMin: 100, episodes: 1,
  director: '', actors: '', rating: '', description: '', keywords: '' }
const KIND_LABEL = { PORTADA: 'Portada', BANNER: 'Banner', PERSONAJE: 'Personaje', ESCENARIO: 'Escenario', IMAGEN: 'Imagen', VIDEO: 'Vídeo' }
const EPISODE_KINDS = ['IMAGEN', 'VIDEO'] // en un capitulo solo se guardan imagenes y videos
const PROMPT_LABEL = { portada: 'Portada', banner: 'Banner', personajes: 'Personajes', escenarios: 'Escenarios', fotogramas: 'Fotogramas', video: 'Vídeo' }
const mb = (b) => `${(b / 1048576).toFixed(1)} MB`

export default function Admin() {
  const [tab, setTab] = useState('catalogo')
  return (
    <section>
      <h1 className="page-title">Administración</h1>
      <div className="tabs" role="tablist">
        {[['catalogo', 'Catálogo y multimedia'], ['cuentas', 'Cuentas y permisos'], ['evidencias', 'Evidencias y estadísticas']].map(([k, l]) => (
          <button key={k} role="tab" aria-selected={tab === k} className={tab === k ? 'on' : ''} onClick={() => setTab(k)}>{l}</button>
        ))}
      </div>
      {tab === 'catalogo' ? <Catalog /> : tab === 'cuentas' ? <Accounts /> : <Insights embedded />}
    </section>
  )
}

function Catalog() {
  const { notify, refresh } = useContext(AppContext)
  const [q, setQ] = useState('')
  const [list, setList] = useState([])
  const [selected, setSelected] = useState(null) // null: nuevo · id: editar
  const [taxonomy, setTaxonomy] = useState([])  // [{ name, subs: [] }]
  const [reload, setReload] = useState(0)

  useEffect(() => {
    api.genres().then((root) => {
      const out = []
      const walk = (n) => (n.level === 'GENERO' ? out.push({ name: n.name, subs: n.children.map((c) => c.name) }) : (n.children || []).forEach(walk))
      walk(root)
      setTaxonomy(out)
    })
  }, [])
  useEffect(() => {
    const t = setTimeout(() => api.titles({ q, sort: q ? 'relevance' : 'title' }).then((r) => setList(r.slice(0, 60))), 250)
    return () => clearTimeout(t)
  }, [q, reload])

  const saved = (t) => { setSelected(t.id); setReload((r) => r + 1); refresh(); notify(`Guardado: ${t.title}`) }
  return (
    <div className="admin-grid">
      <aside className="glass admin-list">
        <button className="btn primary" onClick={() => setSelected(null)}>+ Nuevo título</button>
        <input className="admin-search" type="search" placeholder="Buscar en el catálogo…" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Buscar títulos" />
        <ul>
          {list.map(({ title: t }) => (
            <li key={t.id}><button className={selected === t.id ? 'on' : ''} onClick={() => setSelected(t.id)}>
              <b>{t.title}</b><span className="tiny muted">#{t.id} · {t.year} · {t.genres[0]}</span>
            </button></li>
          ))}
        </ul>
      </aside>
      <div className="admin-detail">
        <TitleForm key={selected ?? 'nuevo'} id={selected} taxonomy={taxonomy} onSaved={saved} />
        {selected && <MediaPanel key={'m' + selected} id={selected} />}
        {selected && <ProductionPanel key={'p' + selected} id={selected} />}
      </div>
    </div>
  )
}

function TitleForm({ id, taxonomy, onSaved }) {
  const [f, setF] = useState(EMPTY)
  const [error, setError] = useState(null)
  const [busy, setBusy] = useState(false)
  useEffect(() => {
    if (!id) return
    api.title(id).then((d) => {
      const t = d.card.title
      setF({ ...t, actors: t.actors.join(', '), keywords: t.keywords.join(', '), rating: t.rating || '' })
    })
  }, [id])
  const set = (k) => (e) => setF({ ...f, [k]: e.target.value })
  const primary = taxonomy.find((g) => g.name === f.genres[0])
  const toggleGenre = (g) => {
    const genres = f.genres.includes(g) ? f.genres.filter((x) => x !== g) : [...f.genres, g].slice(0, 3)
    setF({ ...f, genres, subgenre: genres[0] === f.genres[0] ? f.subgenre : '' })
  }
  const submit = async (e) => {
    e.preventDefault()
    setBusy(true); setError(null)
    const split = (s) => s.split(',').map((x) => x.trim()).filter(Boolean)
    const body = { ...f, year: Number(f.year), durationMin: Number(f.durationMin), episodes: Number(f.episodes),
      rating: f.rating === '' ? null : Number(f.rating), actors: split(f.actors), keywords: split(f.keywords) }
    try { onSaved(id ? await api.updateTitle(id, body) : await api.createTitle(body)) } catch (x) { setError(x.message) } finally { setBusy(false) }
  }
  return (
    <form className="glass admin-form" onSubmit={submit}>
      <h2>{id ? `Editar título #${id}` : 'Nuevo título'}</h2>
      <p className="tiny muted">Al guardar se crea o actualiza la carpeta <code>STREAMFLIX/PELICULAS/PELICULA_NNN</code> con su <code>informacion.json</code>.</p>
      <div className="form-grid">
        <label>Nombre<input value={f.title} onChange={set('title')} maxLength={200} required /></label>
        <label>Tipo<select value={f.type} onChange={set('type')}><option value="PELICULA">Película</option><option value="SERIE">Serie</option></select></label>
        <label>Año<input type="number" min="1888" max="2100" value={f.year} onChange={set('year')} required /></label>
        <label>{f.type === 'SERIE' ? 'Minutos por episodio' : 'Duración (min)'}<input type="number" min="1" max="600" value={f.durationMin} onChange={set('durationMin')} required /></label>
        {f.type === 'SERIE' && <label>Episodios<input type="number" min="1" max="500" value={f.episodes} onChange={set('episodes')} /></label>}
        <label>Valoración 1-10 <span className="tiny muted">(vacío si no se conoce)</span><input type="number" min="1" max="10" step="0.1" value={f.rating} onChange={set('rating')} /></label>
        <label>Director<input value={f.director} onChange={set('director')} maxLength={120} required /></label>
        <label className="wide">Reparto <span className="tiny muted">(separado por comas)</span><input value={f.actors} onChange={set('actors')} /></label>
        <label className="wide">Descripción<textarea rows="3" value={f.description} onChange={set('description')} maxLength={1000} required /></label>
        <label className="wide">Palabras clave <span className="tiny muted">(separadas por comas; mejoran la búsqueda y las recomendaciones)</span><input value={f.keywords} onChange={set('keywords')} /></label>
      </div>
      <fieldset>
        <legend>Géneros (1 a 3; el primero es el principal)</legend>
        <div className="chips">{taxonomy.map((g) => (
          <button type="button" key={g.name} className={'chip-btn' + (f.genres.includes(g.name) ? ' on' : '')} aria-pressed={f.genres.includes(g.name)} onClick={() => toggleGenre(g.name)}>
            {f.genres[0] === g.name && '★ '}{g.name}</button>
        ))}</div>
      </fieldset>
      {primary && (
        <label>Subgénero de {primary.name}
          <select value={f.subgenre} onChange={set('subgenre')} required>
            <option value="">Elige…</option>{primary.subs.map((s) => <option key={s}>{s}</option>)}
          </select>
        </label>
      )}
      {error && <p className="login-error" role="alert">{error}</p>}
      <button className="btn primary" disabled={busy || !f.genres.length}>{busy ? 'Guardando…' : id ? 'Guardar cambios' : 'Crear título'}</button>
    </form>
  )
}

function MediaPanel({ id }) {
  const { notify } = useContext(AppContext)
  const [d, setD] = useState(null)
  const [kind, setKind] = useState('VIDEO')
  const [episodeId, setEpisodeId] = useState('')
  const [file, setFile] = useState(null)
  const [epName, setEpName] = useState('')
  const [busy, setBusy] = useState(false)
  const [scan, setScan] = useState(null)
  const [error, setError] = useState(null)
  const load = () => api.title(id).then(setD)
  useEffect(() => { load() }, [id])

  const run = async (fn) => { setBusy(true); setError(null); try { await fn(); await load() } catch (x) { setError(x.message) } finally { setBusy(false) } }
  const doUpload = (e) => { e.preventDefault(); run(async () => {
    const r = await api.uploadMedia(id, kind, file, episodeId || undefined)
    notify(`${KIND_LABEL[r.kind]} registrada: ${r.path}`); setFile(null); e.target.reset()
  }) }
  const doEpisode = (e) => { e.preventDefault(); run(async () => { const r = await api.addEpisode(id, epName); notify(`Capítulo ${r.number} creado`); setEpName('') }) }
  const doScan = () => run(async () => setScan(await api.scanMedia(id)))
  const [confirmId, setConfirmId] = useState(null) // retirar en dos pasos, sin dialogos del navegador
  const doRetire = (m) => {
    if (confirmId !== m.id) return setConfirmId(m.id)
    setConfirmId(null)
    run(async () => { const r = await api.retireMedia(id, m.id); notify(`Recurso retirado a ${r.trash}`) })
  }

  if (!d) return <div className="loader" />
  const folder = `STREAMFLIX/PELICULAS/PELICULA_${String(id).padStart(3, '0')}`
  return (
    <div className="glass admin-form">
      <h2>Capítulos y multimedia</h2>
      <form className="inline-form" onSubmit={doEpisode}>
        <input placeholder="Nombre del nuevo capítulo" value={epName} onChange={(e) => setEpName(e.target.value)} maxLength={200} required aria-label="Nombre del capítulo" />
        <button className="btn" disabled={busy}>+ Capítulo</button>
      </form>
      {d.episodes.length > 0 && <ol className="episode-list">{d.episodes.map((e) => <li key={e.id}><b>{String(e.number).padStart(2, '0')}</b> {e.name} <code className="tiny">capitulos/CAPITULO_{String(e.number).padStart(2, '0')}/ (imagenes, video, metadata.json)</code></li>)}</ol>}

      <form className="inline-form" onSubmit={doUpload}>
        <select value={kind} onChange={(e) => { setKind(e.target.value); if (!EPISODE_KINDS.includes(e.target.value)) setEpisodeId('') }} aria-label="Tipo de recurso">
          {Object.entries(KIND_LABEL).map(([k, l]) => <option key={k} value={k}>{l}</option>)}
        </select>
        <select value={episodeId} onChange={(e) => setEpisodeId(e.target.value)} aria-label="Capítulo" disabled={!EPISODE_KINDS.includes(kind)}>
          <option value="">Del título</option>{d.episodes.map((e) => <option key={e.id} value={e.id}>Capítulo {e.number}</option>)}
        </select>
        <input type="file" accept={kind === 'VIDEO' ? 'video/mp4,video/webm' : 'image/jpeg,image/png,image/webp'} onChange={(e) => setFile(e.target.files[0])} required aria-label="Archivo" />
        <button className="btn primary" disabled={busy || !file}>{busy ? 'Subiendo…' : 'Subir'}</button>
      </form>
      <p className="tiny muted">Formatos: jpg, png, webp (imágenes) y mp4, webm (vídeo). Se comprueba el contenido real del archivo, no solo su extensión.</p>

      <div className="inline-form">
        <button className="btn" onClick={doScan} disabled={busy}>⟳ Escanear carpeta</button>
        <span className="tiny muted">Registra los archivos copiados a mano en <code>{folder}</code></span>
      </div>
      {scan && (
        <div className="scan-result">
          <p>{scan.registered} archivo(s) registrado(s).</p>
          {scan.rejected.length > 0 && <ul>{scan.rejected.map((r) => <li key={r.file} className="tiny"><code>{r.file}</code>: {r.reason}</li>)}</ul>}
        </div>
      )}
      {error && <p className="login-error" role="alert">{error}</p>}

      <table className="media-table">
        <thead><tr><th>Tipo</th><th>Archivo</th><th>Capítulo</th><th>Tamaño</th><th /></tr></thead>
        <tbody>
          {d.media.length === 0 && <tr><td colSpan="5" className="muted">Sin archivos registrados todavía.</td></tr>}
          {d.media.map((m) => (
            <tr key={m.id}>
              <td>{KIND_LABEL[m.kind]}</td><td><code className="tiny">{m.path}</code></td>
              <td>{d.episodes.find((e) => e.id === m.episodeId)?.number ?? '—'}</td><td>{mb(m.sizeBytes)}</td>
              <td className="row-actions">
                <a href={m.url} target="_blank" rel="noreferrer">Ver</a>
                <button className={'link-btn' + (confirmId === m.id ? ' danger' : '')} onClick={() => doRetire(m)} disabled={busy}
                  title="Mueve el archivo a STREAMFLIX/_papelera (no se borra)">{confirmId === m.id ? '¿Retirar?' : 'Retirar'}</button>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  )
}

// Ficha de produccion: contexto creativo, checklist y prompts para Google Flow armados con plantillas (sin llamar a una IA)
function ProductionPanel({ id }) {
  const { notify } = useContext(AppContext)
  const [d, setD] = useState(null)
  const [f, setF] = useState({ context: '', characters: '', settings: '', visualStyle: '', wardrobe: '', palette: '' })
  const [done, setDone] = useState([])
  const [error, setError] = useState(null)
  const apply = (r) => {
    setD(r)
    setF({ context: r.sheet.context || '', characters: r.sheet.characters || '', settings: r.sheet.settings || '', visualStyle: r.sheet.visualStyle || '',
      wardrobe: r.sheet.wardrobe || '', palette: r.sheet.palette || '' })
    setDone(r.checklist.filter((c) => c.done).map((c) => c.key))
  }
  useEffect(() => { api.production(id).then(apply).catch((e) => setError(e.message)) }, [id])
  const save = async (e) => {
    e?.preventDefault()
    setError(null)
    try { apply(await api.saveProduction(id, { ...f, done })); notify('Ficha de producción guardada') } catch (x) { setError(x.message) }
  }
  const copy = async (k) => { await navigator.clipboard.writeText(d.prompts[k]); notify(`Prompt de ${PROMPT_LABEL[k].toLowerCase()} copiado`) }
  if (!d) return error ? <p className="login-error">{error}</p> : <div className="loader" />
  const set = (k) => (e) => setF({ ...f, [k]: e.target.value })
  const resources = Object.entries(d.resources).map(([k, n]) => `${n} ${KIND_LABEL[k] || k}`).join(' · ') || 'ninguno todavía'
  return (
    <form className="glass admin-form" onSubmit={save}>
      <h2>Ficha de producción (Google Flow)</h2>
      <div className="form-grid">
        <label className="wide">Contexto<textarea rows="2" value={f.context} onChange={set('context')} maxLength={2000} /></label>
        <label>Personajes<textarea rows="3" value={f.characters} onChange={set('characters')} maxLength={2000} /></label>
        <label>Escenarios<textarea rows="3" value={f.settings} onChange={set('settings')} maxLength={2000} /></label>
        <label>Vestuario<textarea rows="2" value={f.wardrobe} onChange={set('wardrobe')} maxLength={2000} /></label>
        <label>Paleta visual<textarea rows="2" value={f.palette} onChange={set('palette')} maxLength={1000} placeholder="p. ej. ocres, ámbar, sombras frías" /></label>
        <label className="wide">Estilo visual<input value={f.visualStyle} onChange={set('visualStyle')} maxLength={1000} /></label>
      </div>
      <fieldset>
        <legend>Checklist ({done.length}/{d.checklist.length})</legend>
        <ul className="checklist">
          {d.checklist.map((c) => (
            <li key={c.key}><label className="check">
              <input type="checkbox" checked={done.includes(c.key)} onChange={() => setDone(done.includes(c.key) ? done.filter((k) => k !== c.key) : [...done, c.key])} />
              {c.label}
            </label></li>
          ))}
        </ul>
      </fieldset>
      <p className="tiny muted">Recursos asociados a este título: {resources}. Súbelos o escanea la carpeta en el panel de multimedia.</p>
      <div className="prompt-list">
        {Object.entries(d.prompts).map(([k, text]) => (
          <details key={k} className="prompt-box" open={k === 'portada'}>
            <summary><b>Prompt de {PROMPT_LABEL[k].toLowerCase()}</b>
              <button type="button" className="btn ghost" onClick={(e) => { e.preventDefault(); copy(k) }}>Copiar</button></summary>
            <p className="tiny">{text}</p>
          </details>
        ))}
        <p className="tiny muted">Todos comparten la misma biblia visual (estilo, paleta, vestuario y continuidad). Se arman con los datos guardados: guarda la ficha para actualizarlos.</p>
      </div>
      {error && <p className="login-error" role="alert">{error}</p>}
      <button className="btn primary">Guardar ficha</button>
    </form>
  )
}

function Accounts() {
  const { me, notify } = useContext(AppContext)
  const [rows, setRows] = useState(null)
  const [q, setQ] = useState('')
  const [error, setError] = useState(null)
  const load = () => api.accounts().then(setRows).catch((e) => setError(e.message))
  useEffect(() => { load() }, [])
  const change = async (username, role) => {
    setError(null)
    try { await api.setRole(username, role); notify(`${username} ahora es ${role}. Sus sesiones abiertas se cerraron.`); load() } catch (x) { setError(x.message) }
  }
  if (!rows) return <div className="loader" />
  const shown = rows.filter((r) => !q || r.username.includes(q.toLowerCase()) || (r.name || '').toLowerCase().includes(q.toLowerCase()))
  return (
    <div className="glass admin-form">
      <h2>Cuentas ({rows.length})</h2>
      <p className="tiny muted">El rol se comprueba en el servidor en cada petición. Al cambiarlo, la persona debe volver a iniciar sesión.</p>
      <input className="admin-search" type="search" placeholder="Buscar cuenta…" value={q} onChange={(e) => setQ(e.target.value)} aria-label="Buscar cuenta" />
      {error && <p className="login-error" role="alert">{error}</p>}
      <table className="media-table">
        <thead><tr><th>Usuario</th><th>Nombre</th><th>Rol</th></tr></thead>
        <tbody>
          {shown.slice(0, 100).map((r) => (
            <tr key={r.username}>
              <td><code>{r.username}</code></td><td>{r.name || '—'}</td>
              <td>
                <select value={r.role} disabled={r.username === me.username} onChange={(e) => change(r.username, e.target.value)} aria-label={`Rol de ${r.username}`}>
                  <option value="USUARIO" disabled={!r.userId}>Cliente</option><option value="ADMIN">Administrador</option>
                </select>
              </td>
            </tr>
          ))}
        </tbody>
      </table>
      {shown.length > 100 && <p className="tiny muted">Mostrando 100 de {shown.length}. Usa el buscador.</p>}
    </div>
  )
}
