import React, { useContext, useEffect, useRef, useState } from 'react'
import { AppContext } from '../App.jsx'
import { api, fmt } from '../api.js'
import Poster from './Poster.jsx'

/**
 * Reproductor. Si el titulo tiene un VIDEO registrado (subido o escaneado por el administrador) lo reproduce con la
 * etiqueta video y una URL firmada; si no, simula el avance (1 s = 1 % del titulo). En ambos casos, al cerrar,
 * registra el porcentaje visto en el backend para que entre en el historial y en los modelos.
 */
export default function Player({ title, onClose }) {
  const { userId, notify } = useContext(AppContext)
  const [pct, setPct] = useState(0)
  const [paused, setPaused] = useState(false)
  const [rating, setRating] = useState(null)
  const [video, setVideo] = useState(undefined) // undefined: cargando · null: sin video real
  const start = useRef(0)

  useEffect(() => {
    api.title(title.id, userId).then((d) => {
      const p = d.card.progress ?? 0
      start.current = p < 90 ? p : 0
      setPct(start.current)
      const videos = (d.media || []).filter((m) => m.kind === 'VIDEO')
      setVideo(videos.find((m) => !m.episodeId) || videos[0] || null)
    }).catch(() => setVideo(null))
  }, [title.id, userId])
  useEffect(() => {
    if (video !== null || paused || pct >= 100) return
    const t = setTimeout(() => setPct((p) => Math.min(100, p + 1)), 1000)
    return () => clearTimeout(t)
  }, [pct, paused])

  const close = async () => {
    if (pct > start.current || rating) {
      await api.watch(userId, title.id, pct, rating ?? undefined)
      notify(`Guardado: ${pct} % visto${rating ? `, ${rating} ★` : ''}`)
    }
    onClose()
  }
  useEffect(() => {
    // con video real, la barra espaciadora la gestiona el propio reproductor del navegador
    const k = (e) => { if (e.key === 'Escape') close(); if (e.key === ' ' && !video) { e.preventDefault(); setPaused((p) => !p) } }
    window.addEventListener('keydown', k)
    return () => window.removeEventListener('keydown', k)
  })

  const mins = Math.round((title.durationMin * title.episodes * pct) / 100)
  if (video) return (
    <div className="player" role="dialog" aria-modal="true" aria-label={`Reproduciendo ${title.title}`}>
      <div className="player-ui player-real">
        <div className="player-top">
          <button className="btn ghost" onClick={close}>← Volver</button>
          <span className="chip">{title.title} · {pct} %</span>
        </div>
        <video className="player-video" src={video.url} controls autoPlay playsInline
          onLoadedMetadata={(e) => { if (start.current > 0) e.currentTarget.currentTime = (e.currentTarget.duration * start.current) / 100 }}
          onTimeUpdate={(e) => { const v = e.currentTarget; if (v.duration) setPct(Math.min(100, Math.round((v.currentTime / v.duration) * 100))) }}
          onEnded={() => setPct(100)} />
        {pct >= 90 && (
          <div className="rate-box glass rise">
            <p>¿Qué te pareció?</p>
            {[1, 2, 3, 4, 5].map((s) => <button key={s} className={'star' + (rating >= s ? ' on' : '')} onClick={() => setRating(s)} aria-label={`${s} estrellas`}>★</button>)}
          </div>
        )}
      </div>
    </div>
  )
  return (
    <div className="player" role="dialog" aria-modal="true" aria-label={`Reproduciendo ${title.title}`}>
      <div className={'player-bg' + (paused ? '' : ' moving')}><Poster title={title} wide /></div>
      <div className="player-ui">
        <div className="player-top">
          <button className="btn ghost" onClick={close}>← Volver</button>
          <span className="chip">Reproductor de demostración · sin video real</span>
        </div>
        <div className="player-center">
          <h1>{title.title}</h1>
          <p className="muted">{title.genres.join(' · ')} · {fmt.dur(title)}</p>
          <button className="play-big" onClick={() => setPaused(!paused)} aria-label={paused ? 'Reanudar' : 'Pausar'}>{paused ? '▶' : '❚❚'}</button>
          {pct >= 90 && (
            <div className="rate-box glass rise">
              <p>¿Qué te pareció?</p>
              {[1, 2, 3, 4, 5].map((s) => <button key={s} className={'star' + (rating >= s ? ' on' : '')} onClick={() => setRating(s)} aria-label={`${s} estrellas`}>★</button>)}
            </div>
          )}
        </div>
        <div className="player-bottom">
          <input type="range" min="0" max="100" value={pct} onChange={(e) => setPct(Number(e.target.value))} aria-label="Progreso" />
          <div className="player-times"><span>{mins} min</span><span>{pct} %</span><span>{title.durationMin * title.episodes} min</span></div>
        </div>
      </div>
    </div>
  )
}
