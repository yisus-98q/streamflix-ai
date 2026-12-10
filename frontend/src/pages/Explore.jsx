import React, { useContext, useEffect, useLayoutEffect, useRef, useState } from 'react'
import { AppContext } from '../App.jsx'
import { api } from '../api.js'
import TitleCard from '../components/TitleCard.jsx'

/** Arbol de generos con conteos; componente RECURSIVO (cada nodo se pinta a si mismo y a sus hijos). */
function GenreNode({ node, depth, selected, onSelect }) {
  const [open, setOpen] = useState(depth < 1)
  if (depth > 6) return null // limite de profundidad
  const hasKids = node.children.length > 0
  return (
    <li>
      <div className={'gnode' + (selected === node.name ? ' on' : '')}>
        {hasKids ? <button className="twisty" onClick={() => setOpen(!open)} aria-label={open ? 'Contraer' : 'Expandir'}>{open ? '▾' : '▸'}</button> : <span className="twisty" />}
        <button className="gname" onClick={() => onSelect(node.level === 'RAIZ' || node.level === 'CATEGORIA' ? '' : node.name)}>
          {node.name} <small>{node.titles}</small>
        </button>
      </div>
      {hasKids && open && (
        <ul>{node.children.map((c) => <GenreNode key={c.name} node={c} depth={depth + 1} selected={selected} onSelect={onSelect} />)}</ul>
      )}
    </li>
  )
}

const EMPTY = { q: '', type: '', genre: '', yearFrom: '', yearTo: '', maxDuration: '', minRating: '', sort: 'relevance' }
const GAP = 16

/** Cuantas tarjetas caben sin desplazamiento: filas segun el alto disponible y columnas segun el ancho. */
function useFit(ref) {
  const [fit, setFit] = useState({ cols: 6, rows: 2, w: 160 })
  useLayoutEffect(() => {
    const ro = new ResizeObserver(([e]) => {
      const { width, height } = e.contentRect
      if (window.innerWidth <= 900 || height < 120) return setFit({ cols: 0, rows: 0, w: 0 }) // movil: rejilla normal de 12
      const rows = Math.max(1, Math.floor((height + GAP) / (210 + GAP)))
      const h = (height - GAP * (rows - 1)) / rows
      const w = Math.min(h / 1.5, 230)
      const cols = Math.max(1, Math.floor((width + GAP) / (w + GAP)))
      setFit({ cols, rows, w: Math.floor(w) })
    })
    ro.observe(ref.current)
    return () => ro.disconnect()
  }, [])
  return fit
}

export default function Explore() {
  const { userId, version } = useContext(AppContext)
  const [f, setF] = useState(EMPTY)
  const [items, setItems] = useState(null)
  const [tree, setTree] = useState(null)
  const [pageNo, setPageNo] = useState(0)
  const area = useRef(null)
  const fit = useFit(area)
  const perPage = fit.cols ? fit.cols * fit.rows : 12
  const pages = items ? Math.max(1, Math.ceil(items.length / perPage)) : 1
  const current = Math.min(pageNo, pages - 1)
  const visible = items?.slice(current * perPage, (current + 1) * perPage)
  useEffect(() => setPageNo(0), [f])

  useEffect(() => { api.genres().then(setTree) }, [])
  useEffect(() => {
    const t = setTimeout(() => api.titles({ ...f, userId }).then(setItems), f.q ? 250 : 0)
    return () => clearTimeout(t)
  }, [f, userId, version])
  const set = (k) => (e) => setF({ ...f, [k]: e.target ? e.target.value : e })

  return (
    <div className="explore">
      <div className="explore-top">
        <h1 className="page-title">Explorar</h1>
        <div className="search glass">
          <span aria-hidden="true">⌕</span>
          <input value={f.q} onChange={set('q')} placeholder="Busca por título, género, director, actor o tema (p. ej. «espacio», «mafia 2021»)" aria-label="Buscador inteligente" />
        </div>
        <div className="tabs" role="tablist">
          {[['', 'Todo'], ['PELICULA', 'Películas'], ['SERIE', 'Series']].map(([v, l]) => (
            <button key={l} role="tab" aria-selected={f.type === v} className={f.type === v ? 'on' : ''} onClick={() => setF({ ...f, type: v })}>{l}</button>
          ))}
        </div>
      </div>
      <div className="explore-layout">
        <aside className="filters glass">
          <h3>Géneros y categorías</h3>
          {tree && <ul className="gtree"><GenreNode node={tree} depth={0} selected={f.genre} onSelect={(g) => setF({ ...f, genre: g })} /></ul>}
          <h3>Filtros</h3>
          <label>Año desde<input type="number" min="1980" max="2026" value={f.yearFrom} onChange={set('yearFrom')} /></label>
          <label>Año hasta<input type="number" min="1980" max="2026" value={f.yearTo} onChange={set('yearTo')} /></label>
          <label>Duración máxima
            <select value={f.maxDuration} onChange={set('maxDuration')}>
              <option value="">Cualquiera</option><option value="60">Hasta 60 min</option><option value="100">Hasta 100 min</option><option value="130">Hasta 130 min</option>
            </select>
          </label>
          <label>Valoración mínima: {f.minRating || 'todas'}<input type="range" min="0" max="9" step="0.5" value={f.minRating || 0} onChange={(e) => setF({ ...f, minRating: e.target.value === '0' ? '' : e.target.value })} /></label>
          <label>Ordenar por
            <select value={f.sort} onChange={set('sort')}>
              <option value="relevance">Relevancia</option><option value="rating">Valoración</option><option value="year">Más recientes</option><option value="duration">Duración</option><option value="title">Título</option>
            </select>
          </label>
          <button className="btn ghost" onClick={() => setF(EMPTY)}>Limpiar filtros</button>
        </aside>
        <div className="explore-results">
          <div className="results-bar">
            <p className="muted">{items ? `${items.length} títulos` : 'Cargando…'}{f.genre && ` · ${f.genre}`}</p>
            {pages > 1 && (
              <div className="pager" role="navigation" aria-label="Páginas de resultados">
                <button className="icon-btn" onClick={() => setPageNo(current - 1)} disabled={current === 0} aria-label="Página anterior">‹</button>
                <span>{current + 1} / {pages}</span>
                <button className="icon-btn" onClick={() => setPageNo(current + 1)} disabled={current >= pages - 1} aria-label="Página siguiente">›</button>
              </div>
            )}
          </div>
          <div className="results-area" ref={area}>
            {!items ? (
              <div className="grid">{Array.from({ length: perPage }, (_, i) => <div key={i} className="card skeleton" />)}</div>
            ) : !items.length ? (
              <p className="empty glass">Ningún título coincide con la búsqueda. Prueba con menos filtros.</p>
            ) : (
              <div className="grid" style={fit.cols ? { gridTemplateColumns: `repeat(${fit.cols}, ${fit.w}px)` } : undefined}>
                {visible.map((c) => <TitleCard key={c.title.id} card={c} />)}
              </div>
            )}
          </div>
        </div>
      </div>
    </div>
  )
}
