import React, { useContext } from 'react'
import { AppContext } from '../App.jsx'
import Poster from './Poster.jsx'

export default function TitleCard({ card, showReason = true }) {
  const { openTitle } = useContext(AppContext)
  const t = card.title
  return (
    <button className="card" onClick={() => openTitle(t.id)} aria-label={`${t.title}, ${t.genres[0]}, ${t.year}`}>
      {card.image ? (
        <div className="card-art">
          <img src={card.image} alt="" loading="lazy" />
          <span className="card-art-title">{t.title}</span>
        </div>
      ) : <Poster title={t} />}
      {card.progress != null && card.progress > 0 && card.progress < 100 && (
        <div className="progress"><span style={{ width: card.progress + '%' }} /></div>
      )}
      <div className="card-hover">
        <div className="card-meta">
          <span className="rating">★ {t.rating.toFixed(1)}</span>
          <span>{t.year}</span>
          {card.favorite && <span title="Favorito">♥</span>}
          {card.inMyList && <span title="En mi lista">✓</span>}
        </div>
        <div className="card-genres">{t.genres.join(' · ')}</div>
        {showReason && card.reasons?.[0] && <div className="card-reason">{card.reasons[0]}</div>}
        {card.score != null && <div className="card-score">Puntuación {card.score.toFixed(2)}</div>}
      </div>
    </button>
  )
}
