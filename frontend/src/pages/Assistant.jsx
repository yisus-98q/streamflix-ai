import React, { useContext, useEffect, useRef, useState } from 'react'
import { AppContext } from '../App.jsx'
import { api } from '../api.js'
import Sphere from '../components/Sphere.jsx'
import TitleCard from '../components/TitleCard.jsx'
import { speak, stopSpeaking, voiceAvailable } from '../voice.js'

const EXAMPLES = ['Recomiéndame una película.', 'Quiero una historia emocionante.', '¿Qué película está siendo popular?', 'Cuéntame las escenas más emotivas.']
const STATE_LABEL = { idle: 'En reposo', listening: 'Escuchando', thinking: 'Procesando', responding: 'Respondiendo', recommending: 'Recomendando', error: 'Error' }

// Tamano de la esfera segun el hueco disponible: siempre cuadrada, sin deformarse
function useOrbSize(ref) {
  const [size, setSize] = useState(220)
  useEffect(() => {
    const ro = new ResizeObserver(([e]) => {
      const { width, height } = e.contentRect
      setSize(Math.max(110, Math.min(360, Math.floor(Math.min(width, height) / 10) * 10))) // pasos de 10 px: no recrea el canvas a cada pixel
    })
    ro.observe(ref.current)
    return () => ro.disconnect()
  }, [ref])
  return size
}

export default function Assistant() {
  const { userId, users } = useContext(AppContext)
  const [msgs, setMsgs] = useState([])
  const [text, setText] = useState('')
  const [state, setState] = useState('idle')
  const [typed, setTyped] = useState(0)
  const endRef = useRef(null)
  const orbRef = useRef(null)
  const orb = useOrbSize(orbRef)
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
      setState('error')
      setTimeout(() => setState((s) => (s === 'error' ? 'idle' : s)), 3000)
    }
  }

  return (
    <div className="assistant">
      <aside className="assistant-orb">
        <div className="orb-box" ref={orbRef}>
          <div className={'sphere-wrap state-' + state}>
            <Sphere size={orb} state={state} energy={state === 'listening' ? Math.min(1, typed / 30) : 0} />
          </div>
        </div>
        <span className="state-pill" aria-live="polite" title="Motor conversacional local con tu historial del catálogo de prueba">
          <span className={'state-dot ' + state} /> {STATE_LABEL[state]}
        </span>
      </aside>

      <section className="assistant-main">
      <header className="assistant-head">
        <div className="assistant-greet">
          <h1>¡Hey{name && `, ${name}`}! ¿Qué tal?</h1>
          <p className="muted">Soy StreamFlix AI. ¿Qué película te gustaría descubrir hoy?</p>
        </div>
        <div className="assistant-tools">
          {voiceAvailable && (
            <button className="chip-btn" onClick={toggleSound} aria-pressed={soundOn} title="Leer las respuestas en voz alta">
              {soundOn ? '🔊 Sonido: activo' : '🔇 Sonido: inactivo'}
            </button>
          )}
        </div>
      </header>

      <div className="chat">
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
          {/* shortcut: el reconocimiento de voz llega con la fase de voz de PCI; hasta entonces el boton esta desactivado */}
          <button type="button" className="mic-btn" disabled aria-label="Hablar (próximamente)" title="Hablar con StreamFlix AI: próximamente">🎙</button>
          <input value={text} placeholder="Escribe o habla conmigo…" aria-label="Mensaje para StreamFlix AI"
            onChange={(e) => { setText(e.target.value); setTyped(e.target.value.length); if (state === 'idle' || state === 'recommending') setState('listening') }} />
          <button className="btn primary" disabled={!text.trim() || state === 'thinking'}>Enviar</button>
        </form>
      </div>
      </section>
    </div>
  )
}
