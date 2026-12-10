import React, { useContext, useEffect, useState } from 'react'
import { AppContext } from '../App.jsx'
import { api } from '../api.js'
import Grid from '../components/Grid.jsx'

const TABS = [['myList', 'Mi lista'], ['favorites', 'Favoritos'], ['continueWatching', 'Continuar viendo'], ['history', 'Historial']]

export default function Library() {
  const { userId, version, openTitle } = useContext(AppContext)
  const [data, setData] = useState(null)
  const [tab, setTab] = useState('myList')
  useEffect(() => { api.library(userId).then(setData) }, [userId, version])

  return (
    <div>
      <h1 className="page-title">Mi contenido</h1>
      <div className="tabs" role="tablist">
        {TABS.map(([k, l]) => (
          <button key={k} role="tab" aria-selected={tab === k} className={tab === k ? 'on' : ''} onClick={() => setTab(k)}>
            {l} {data && <small>{data[k].length}</small>}
          </button>
        ))}
      </div>
      {tab === 'history' && data ? (
        <div className="history glass">
          {data.history.map((c) => (
            <button key={c.title.id} className="history-row" onClick={() => openTitle(c.title.id)}>
              <span className="h-title">{c.title.title}</span>
              <span className="muted">{c.title.genres[0]}</span>
              <span className="bar"><span style={{ width: c.progress + '%' }} /></span>
              <span>{c.progress} %</span>
              <span>{c.userRating ? '★'.repeat(c.userRating) : '—'}</span>
              <span className="muted">{new Date(c.watchedAt).toLocaleDateString('es')}</span>
            </button>
          ))}
        </div>
      ) : (
        <Grid items={data?.[tab]} empty={tab === 'myList' ? 'Tu lista está vacía. Añade títulos con «+ Mi lista».' : 'Nada por aquí todavía.'} />
      )}
    </div>
  )
}
