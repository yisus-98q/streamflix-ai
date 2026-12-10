import React, { useContext, useEffect, useRef, useState } from 'react'
import { AppContext } from '../App.jsx'
import { api } from '../api.js'
import Sphere from '../components/Sphere.jsx'
import TitleCard from '../components/TitleCard.jsx'
import { pickVoice, speak, stopSpeaking, voiceAvailable } from '../voice.js'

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
  const [voiceOn, setVoiceOn] = useState(() => localStorage.getItem('sf-voice') !== 'off')
  const [, setVoicesLoaded] = useState(0) // las voces cargan tarde: re-renderiza al llegar
  const voiceName = voiceAvailable ? pickVoice()?.name : null
  useEffect(() => {
    if (!voiceAvailable) return
    const on = () => setVoicesLoaded((n) => n + 1)
    speechSynthesis.addEventListener('voiceschanged', on)
    return () => { speechSynthesis.removeEventListener('voiceschanged', on); stopSpeaking() }
  }, [])
  const toggleVoice = () => { if (voiceOn) stopSpeaking(); localStorage.setItem('sf-voice', voiceOn ? 'off' : 'on'); setVoiceOn(!voiceOn) }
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
      const spoken = voiceOn ? speak(r.message) : Promise.resolve() // la esfera sigue "respondiendo" mientras habla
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
      <div className="assistant-stage">
        <div className={'sphere-wrap state-' + state}>
          <Sphere size={Math.min(340, window.innerWidth - 60)} state={state} energy={state === 'listening' ? Math.min(1, typed / 30) : 0} />
        </div>
        <div className="state-pill glass" aria-live="polite"><span className={'state-dot ' + state} /> {STATE_LABEL[state]}</div>
        {voiceAvailable && (
          <div>
            <button className="chip-btn" onClick={toggleVoice} aria-pressed={voiceOn}>{voiceOn ? '🔊 Voz activada' : '🔇 Voz desactivada'}</button>
            {voiceOn && voiceName && <p className="tiny muted">Voz: {voiceName}</p>}
          </div>
        )}
        <h1>StreamFlix AI DJ</h1>
        <p className="muted">Hola{name && `, ${name}`}. Pídeme lo que te apetece ver y consultaré el motor de recomendaciones con tu historial real del catálogo de prueba.</p>
        <p className="tiny muted">Motor conversacional local de demostración · preparado para conectar un modelo de lenguaje externo</p>
      </div>

      <div className="chat glass">
        <div className="chat-log" aria-live="polite">
          {msgs.length === 0 && (
            <div className="examples">
              {EXAMPLES.map((e) => <button key={e} className="chip-btn" onClick={() => send(e)}>{e}</button>)}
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
