import React, { useRef } from 'react'
import TitleCard from './TitleCard.jsx'

export default function Row({ title, subtitle, items, delay = 0 }) {
  const ref = useRef(null)
  const scroll = (d) => ref.current?.scrollBy({ left: d * ref.current.clientWidth * 0.8, behavior: 'smooth' })
  if (!items?.length) return null
  return (
    <section className="row rise" style={{ animationDelay: `${delay}ms` }}>
      <div className="row-head">
        <h2>{title}</h2>
        {subtitle && <span className="muted">{subtitle}</span>}
        <div className="row-arrows">
          <button className="icon-btn" onClick={() => scroll(-1)} aria-label="Anterior">‹</button>
          <button className="icon-btn" onClick={() => scroll(1)} aria-label="Siguiente">›</button>
        </div>
      </div>
      <div className="row-track" ref={ref}>
        {items.map((c) => <TitleCard key={c.title.id} card={c} />)}
      </div>
    </section>
  )
}
