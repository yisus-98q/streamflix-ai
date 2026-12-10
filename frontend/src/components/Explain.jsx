import React from 'react'

const LABEL = { colaborativo: 'Filtrado colaborativo', contenido: 'Filtrado por contenido', popularidad: 'Popularidad' }

/** Explicacion de una recomendacion: aporte de cada componente, vecinos y ruta del arbol de decision. */
export default function Explain({ data }) {
  if (!data) return <div className="explain glass"><div className="loader" /></div>
  const h = data.hybrid
  const w = data.weights
  const tree = data.tree
  return (
    <div className="explain glass rise">
      <h3>¿Por qué te lo recomendamos?</h3>
      {h ? (
        <>
          <p className="muted">Puntuación híbrida = Σ peso × puntuación normalizada de cada modelo</p>
          {Object.entries(h.components).map(([k, v]) => (
            <div key={k} className="bar-line">
              <span>{LABEL[k]} <small className="muted">peso {(w[{ colaborativo: 'collaborative', contenido: 'content', popularidad: 'popularity' }[k]] * 100).toFixed(0)} %</small></span>
              <div className="bar"><span style={{ width: Math.min(100, v * 100) + '%' }} /></div>
              <b>{v.toFixed(3)}</b>
            </div>
          ))}
          <div className="bar-line total"><span>Total</span><div /><b>{h.score.toFixed(3)}</b></div>
          <ul className="reasons">{h.reasons.map((r, i) => <li key={i}>{r}</li>)}</ul>
        </>
      ) : <p className="muted">Ya viste este título: no entra en tus recomendaciones.</p>}
      <p>Calificación prevista para ti: <b>{data.predictedRating} / 5</b></p>
      {tree?.ruta && (
        <>
          <h4>Árbol de decisión → interés <span className={'tag ' + tree.categoria}>{tree.categoria}</span></h4>
          <ol className="path">{tree.ruta.map((r, i) => <li key={i}>{r}</li>)}</ol>
        </>
      )}
      <h4>Tus usuarios más afines</h4>
      <ul className="neighbors">
        {data.neighbors.map((n) => (
          <li key={n.user}>{n.user} <small className="muted">similitud {n.similarity}</small> {n.liked ? <span className="tag ALTO">le gustó</span> : n.watched ? <span className="tag MEDIO">lo vio</span> : <span className="muted">no lo vio</span>}</li>
        ))}
      </ul>
    </div>
  )
}
