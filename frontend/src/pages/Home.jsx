import React, { useContext, useEffect, useState } from 'react'
import { AppContext } from '../App.jsx'
import { api, fmt } from '../api.js'
import Poster from '../components/Poster.jsx'
import Row from '../components/Row.jsx'

export default function Home() {
  const { userId, version, openTitle, play } = useContext(AppContext)
  const [data, setData] = useState(null)
  const [hero, setHero] = useState(0)

  useEffect(() => { api.home(userId).then(setData) }, [userId, version])
  useEffect(() => {
    const t = setInterval(() => setHero((h) => (h + 1) % 5), 9000)
    return () => clearInterval(t)
  }, [])

  if (!data) return <div className="hero skeleton" />
  const f = data.featured[hero % data.featured.length]
  const t = f.title
  return (
    <>
      <section className="hero" key={t.id}>
        <div className="hero-art">{f.image ? <img className="poster hero-img" src={f.image} alt={`Banner de ${t.title}`} /> : <Poster title={t} wide />}</div>
        <div className="hero-shade" />
        <div className="hero-content rise">
          <span className="chip glow">✦ Elegido para ti por StreamFlix AI</span>
          <h1>{t.title}</h1>
          <div className="meta-line"><span className="rating">★ {t.rating.toFixed(1)}</span><span>{t.year}</span><span>{fmt.dur(t)}</span><span>{t.genres.join(' · ')}</span></div>
          <p className="lead">{t.description}</p>
          {f.reasons?.[0] && <p className="why">“{f.reasons[0]}”</p>}
          <div className="actions">
            <button className="btn primary" onClick={() => play(t)}>▶ Reproducir</button>
            <button className="btn" onClick={() => openTitle(t.id)}>Más información</button>
          </div>
        </div>
        <div className="hero-dots">
          {data.featured.map((x, i) => <button key={x.title.id} className={i === hero % data.featured.length ? 'on' : ''} onClick={() => setHero(i)} aria-label={`Destacado ${i + 1}`} />)}
        </div>
      </section>
      {data.rows.map((r, i) => <Row key={r.key + i} title={r.title} subtitle={r.subtitle} items={r.items} delay={i * 90} />)}
    </>
  )
}
