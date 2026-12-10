import React, { useContext, useEffect, useState } from 'react'
import { AppContext } from '../App.jsx'
import { api, fmt } from '../api.js'
import Poster from './Poster.jsx'
import TitleCard from './TitleCard.jsx'
import Explain from './Explain.jsx'

export default function TitleModal({ id, onClose }) {
  const { userId, play, notify, refresh, version } = useContext(AppContext)
  const [data, setData] = useState(null)
  const [explain, setExplain] = useState(null)
  const [showWhy, setShowWhy] = useState(false)

  useEffect(() => {
    setData(null); setExplain(null); setShowWhy(false)
    api.title(id, userId).then(setData)
  }, [id, userId, version])
  useEffect(() => {
    const k = (e) => e.key === 'Escape' && onClose()
    window.addEventListener('keydown', k)
    document.body.style.overflow = 'hidden'
    return () => { window.removeEventListener('keydown', k); document.body.style.overflow = '' }
  }, [onClose])

  const why = async () => {
    setShowWhy((s) => !s)
    if (!explain) setExplain(await api.explain(userId, id))
  }
  const toggleList = async () => {
    const r = await api.toggleList(userId, id)
    notify(r.inMyList ? 'Añadido a Mi lista' : 'Quitado de Mi lista')
    refresh()
  }
  const toggleFav = async () => {
    const r = await api.toggleFavorite(userId, id)
    notify(r.favorite ? 'Marcado como favorito' : 'Quitado de favoritos')
    refresh()
  }
  const rate = async (stars) => {
    await api.watch(userId, id, data.card.progress ?? 0, stars)
    notify(`Calificaste con ${stars} ★. El modelo ya lo tiene en cuenta.`)
    refresh()
  }

  const c = data?.card, t = c?.title
  const media = data?.media || []
  const banner = media.find((m) => m.kind === 'BANNER')
  const cover = media.find((m) => m.kind === 'PORTADA')
  const images = media.filter((m) => m.kind === 'IMAGEN' && !m.episodeId)
  const galleries = [['Personajes', media.filter((m) => m.kind === 'PERSONAJE')], ['Escenarios', media.filter((m) => m.kind === 'ESCENARIO')], ['Imágenes', images]]
  const episodes = data?.episodes || []
  return (
    <div className="modal-bg" onClick={onClose}>
      <div className="modal glass rise" role="dialog" aria-modal="true" aria-label={t?.title ?? 'Cargando'} onClick={(e) => e.stopPropagation()}>
        <button className="icon-btn modal-close" onClick={onClose} aria-label="Cerrar">✕</button>
        {!t ? <div className="loader" /> : (
          <>
            <div className="modal-hero">
              {banner || cover ? <img className="hero-cover" src={(banner || cover).url} alt={`${banner ? 'Banner' : 'Portada'} de ${t.title}`} /> : <Poster title={t} wide />}
              <div className="modal-hero-text">
                <span className="chip">{t.type === 'SERIE' ? 'Serie' : 'Película'} ficticia</span>
                <h1>{t.title}</h1>
                <div className="meta-line">
                  <span className="rating">★ {t.rating.toFixed(1)}</span><span>{t.year}</span><span>{fmt.dur(t)}</span>
                  <span>{data.views} reproducciones</span>
                </div>
                <div className="actions">
                  <button className="btn primary" onClick={() => { play(t); onClose() }}>▶ {c.progress > 0 && c.progress < 90 ? `Continuar (${c.progress} %)` : 'Reproducir'}</button>
                  <button className="btn" onClick={toggleList} aria-pressed={c.inMyList}>{c.inMyList ? '✓ En mi lista' : '+ Mi lista'}</button>
                  <button className="btn" onClick={toggleFav} aria-pressed={c.favorite}>{c.favorite ? '♥ Favorito' : '♡ Favorito'}</button>
                  <button className="btn ghost" onClick={why} aria-expanded={showWhy}>✦ ¿Por qué me lo recomiendan?</button>
                </div>
              </div>
            </div>
            <div className="modal-body">
              <div>
                <p className="lead">{t.description}</p>
                <dl className="facts">
                  <dt>Géneros</dt><dd>{t.genres.join(', ')} · {t.subgenre}</dd>
                  <dt>Clasificación</dt><dd>{data.genrePath.join(' › ')}</dd>
                  <dt>Dirección</dt><dd>{t.director}</dd>
                  <dt>Reparto</dt><dd>{t.actors.join(', ')}</dd>
                  <dt>Temas</dt><dd>{t.keywords.join(', ')}</dd>
                </dl>
                <div className="stars-line">
                  <span className="muted">Tu calificación:</span>
                  {[1, 2, 3, 4, 5].map((s) => (
                    <button key={s} className={'star' + (c.userRating >= s ? ' on' : '')} onClick={() => rate(s)} aria-label={`${s} estrellas`}>★</button>
                  ))}
                </div>
              </div>
              {showWhy && <Explain data={explain} />}
            </div>
            {episodes.length > 0 && (
              <div className="modal-similar">
                <h3>Capítulos</h3>
                <ol className="episode-list">
                  {episodes.map((e) => (
                    <li key={e.id}><b>{String(e.number).padStart(2, '0')}</b> {e.name}
                      {media.some((m) => m.episodeId === e.id && m.kind === 'VIDEO') && <span className="chip">vídeo</span>}</li>
                  ))}
                </ol>
              </div>
            )}
            {galleries.map(([label, list]) => list.length > 0 && (
              <div key={label} className="modal-similar">
                <h3>{label}</h3>
                <div className="row-track">{list.map((m) => <img key={m.id} className="media-thumb" src={m.url} alt={`${label}: ${t.title}`} loading="lazy" decoding="async" />)}</div>
              </div>
            ))}
            {data.similar.length > 0 && (
              <div className="modal-similar">
                <h3>Títulos parecidos</h3>
                <div className="row-track">{data.similar.map((s) => <TitleCard key={s.title.id} card={s} />)}</div>
              </div>
            )}
          </>
        )}
      </div>
    </div>
  )
}
