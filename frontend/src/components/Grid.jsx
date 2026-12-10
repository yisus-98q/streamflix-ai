import React from 'react'
import TitleCard from './TitleCard.jsx'

export default function Grid({ items, empty = 'No hay títulos aquí todavía.' }) {
  if (!items) return <div className="grid">{Array.from({ length: 12 }, (_, i) => <div key={i} className="card skeleton" />)}</div>
  if (!items.length) return <p className="empty glass">{empty}</p>
  return <div className="grid">{items.map((c) => <TitleCard key={c.title.id} card={c} />)}</div>
}
