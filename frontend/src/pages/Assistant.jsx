import React, { useContext, useEffect, useRef, useState } from 'react'
import { AppContext } from '../App.jsx'
import { api } from '../api.js'
import Sphere from '../components/Sphere.jsx'
import TitleCard from '../components/TitleCard.jsx'
import { speak, stopSpeaking, voiceAvailable } from '../voice.js'

const EXAMPLES = ['Recomiéndame una película de ciencia ficción', 'Quiero ver algo parecido a Interstellar', 'Recomiéndame una película de suspenso para esta noche',
  '¿Qué película se adapta a mis gustos?', 'Recomiéndame algo que todavía no haya visto', 'Analiza mis gustos', 'Una serie de comedia reciente']
const STATE_LABEL = { idle: 'Inactivo', listening: 'Escuchando', thinking: 'Pensando', responding: 'Respondiendo', recommending: 'Recomendando' }

export default function Assistant() {
  const { userId, users } = useContext(AppContext)
  const [msgs, setMsgs] = useState([])
  const [text, setText] = useState('')
  const [state, setState] = useState('idle')
  const [typed, setTyped] = useState(0)
  const endRef = useRef(null)
  // Sonido: lee las respuestas con la voz del sistema; se recuerda la eleccion (clave previa sf-voice)
  const [soundOn, setSoundOn] = useState(() => localStorage.getItem('sf-voice') !== 'off')
  useEffect(() => stopSpeaking, [])
  const toggleSound = () => { if (soundOn) stopSpeaking(); localStorage.setItem('sf-voice', soundOn ? 'off' : 'on'); setSoundOn(!soundOn) }
  const name = users.find((u) => u.id === userId)?.name?.split(' ')[0] ?? ''

  useEffect(() => { endRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' }) }, [msgs])
  useEffect(() => {
    if (state !== 'listening') return
    const t = setTimeout(() => { if (!text) setState('idle') }, 1500)
    return () => clearTimeout(t)
  }, [text, state])

  const send = async (q) => {
    const message = (q ?? text).trim()
    if (!message || state === 'thinking') return
    setText('')
    setMsgs((m) => [...m, { from: 'user', text: message }])
    setState('thinking')
    try {
      const [r] = await Promise.all([api.chat(userId, message), new Promise((ok) => setTimeout(ok, 700))])
      setState('responding')
      const spoken = soundOn ? speak(r.message) : Promise.resolve() // la esfera sigue "respondiendo" mientras habla
      // el texto aparece progresivamente mientras la esfera "habla"
      const id = Date.now()
      setMsgs((m) => [...m, { from: 'ai', id, text: '', full: r.message, data: r }])
      const words = r.message.split(' ')
      for (let i = 1; i <= words.length; i++) {
        await new Promise((ok) => setTimeout(ok, 28))
        setMsgs((m) => m.map((x) => (x.id === id ? { ...x, text: words.slice(0, i).join(' ') } : x)))
      }
      await spoken
      setState(r.items?.length ? 'recommending' : 'idle')
      if (r.items?.length) setTimeout(() => setState((s) => (s === 'recommending' ? 'idle' : s)), 6000)
    } catch (e) {
      setMsgs((m) => [...m, { from: 'ai', text: 'No pude consultar el motor de recomendaciones: ' + e.message }])
      setState('idle')
    }
  }

  return (
    <div className="assistant">
      <header className="assistant-head">
        <div className={'sphere-wrap state-' + state}>
          <Sphere size={64} state={state} energy={state === 'listening' ? Math.min(1, typed / 30) : 0} />
        </div>
        <div className="assistant-greet">
          <h1>Bienvenido{name && `, ${name}`}</h1>
          <p className="muted">¿En qué te podemos ayudar?</p>
        </div>
        <div className="assistant-tools">
          <span className="state-pill glass" aria-live="polite" title="Motor conversacional local con tu historial del catálogo de prueba">
            <span className={'state-dot ' + state} /> {STATE_LABEL[state]}
          </span>
          {voiceAvailable && (
            <button className="chip-btn" onClick={toggleSound} aria-pressed={soundOn} title="Leer las respuestas en voz alta">
              {soundOn ? '🔊 Sonido: activo' : '🔇 Sonido: inactivo'}
            </button>
          )}
        </div>
      </header>

      <div className="chat glass">
        <div className="chat-log" aria-live="polite">
          {msgs.length === 0 && (
            <div className="suggestions">
              {EXAMPLES.map((e) => <button key={e} className="suggestion" onClick={() => send(e)}>{e}</button>)}
            </div>
          )}
          {msgs.map((m, i) => (
            <div key={i} className={'msg ' + m.from + ' rise'}>
              <p>{m.text}</p>
              {m.data && m.text === m.full && (
                <>
                  {m.data.understood && Object.keys(m.data.understood).length > 1 && (
                    <div className="understood">
                      {Object.entries(m.data.understood).map(([k, v]) => (Array.isArray(v) && !v.length) || v === true ? null : <span key={k} className="tag">{k}: {Array.isArray(v) ? v.join(', ') : String(v)}</span>)}
                      <span className="tag">{m.data.ms} ms</span>
                    </div>
                  )}
                  {m.data.items?.length > 0 && (
                    <div className="chat-results">
                      {m.data.items.map((c) => (
                        <div key={c.title.id} className="chat-card">
                          <TitleCard card={c} showReason={false} />
                          <p className="tiny">{c.reasons?.[0]}</p>
                        </div>
                      ))}
                    </div>
                  )}
                  {m.data.intent === 'analisis' && (
                    <div className="mini-bars">
                      {m.data.analysis.generos.slice(0, 5).map((g) => (
                        <div key={g.genero} className="bar-line"><span>{g.genero}</span><div className="bar"><span style={{ width: g.afinidad * 100 + '%' }} /></div><b>{Math.round(g.afinidad * 100)}</b></div>
                      ))}
                    </div>
                  )}
                </>
              )}
            </div>
          ))}
          <div ref={endRef} />
        </div>
        <form className="chat-input" onSubmit={(e) => { e.preventDefault(); send() }}>
          <input value={text} placeholder="Escribe: «algo de terror corto para hoy»…" aria-label="Mensaje para StreamFlix AI"
            onChange={(e) => { setText(e.target.value); setTyped(e.target.value.length); if (state === 'idle' || state === 'recommending') setState('listening') }} />
          <button className="btn primary" disabled={!text.trim() || state === 'thinking'}>Enviar</button>
        </form>
      </div>
    </div>
  )
}
