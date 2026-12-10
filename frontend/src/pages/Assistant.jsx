import React, { useContext, useEffect, useRef, useState } from 'react'
import { AppContext } from '../App.jsx'
import { api } from '../api.js'
import Sphere from '../components/Sphere.jsx'
import TitleCard from '../components/TitleCard.jsx'
import { speak, stopSpeaking, voiceAvailable } from '../voice.js'

const EXAMPLES = ['Recomiéndame una película.', 'Quiero una historia emocionante.', '¿Qué película está siendo popular?', 'Cuéntame las escenas más emotivas.',
  '¿De qué trata El Peso de Nadie?', 'Pásame una peli pa chillar con mi jerma', 'Algo con una casa embrujada']

// Lo que el asistente entendio, en palabras para el usuario (las claves vienen del motor)
const pct = (x) => Math.round(x * 100) + ' %'
const UNDERSTOOD = {
  generos: (v) => v.length ? 'Géneros: ' + v.join(', ') : null,
  formato: (v) => v === 'SERIE' ? 'Serie' : 'Película',
  duracionMax: (v) => 'Hasta ' + v + ' min',
  duracionMin: (v) => 'Desde ' + v + ' min',
  desde: (v) => 'Desde ' + v,
  hasta: (v) => 'Hasta ' + v,
  parecidoA: (v) => 'Parecido a ' + v,
  titulo: (v) => 'Sobre: ' + v,
  continuaConversacion: (v) => v ? 'Sigue lo anterior' : null,
  expresiones: (v) => 'Jerga: ' + v.join(' · '),
  corregido: (v) => 'Corregí: ' + v,
  generoAprendido: (v) => `Aprendido: ${v.genero} (${pct(v.probabilidad)}, por «${v.palabras.join(', ')}»)`,
}
const MAX_REC_MS = 15000 // grabacion maxima por turno
const micSupported = typeof window !== 'undefined' && !!navigator.mediaDevices?.getUserMedia && 'MediaRecorder' in window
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
  const { userId } = useContext(AppContext)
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
  // Microfono: graba con MediaRecorder, el backend lo pasa al servicio local de voz a texto
  const [recording, setRecording] = useState(false)
  const [voiceUp, setVoiceUp] = useState(null) // null: aun no se sabe
  useEffect(() => {
    if (!micSupported) return
    const check = () => api.voiceStatus().then((s) => setVoiceUp(s.available)).catch(() => setVoiceUp(false))
    check()
    const t = setInterval(check, 20000) // el servicio puede arrancarse despues de abrir la pagina
    return () => clearInterval(t)
  }, [])
  const [level, setLevel] = useState(0)
  const rec = useRef(null)
  useEffect(() => () => rec.current?.cleanup(), [])
  const toggleSound = () => { if (soundOn) stopSpeaking(); localStorage.setItem('sf-voice', soundOn ? 'off' : 'on'); setSoundOn(!soundOn) }

  useEffect(() => { endRef.current?.scrollIntoView({ behavior: 'smooth', block: 'end' }) }, [msgs])
  useEffect(() => {
    if (state !== 'listening' || recording) return
    const t = setTimeout(() => { if (!text) setState('idle') }, 1500)
    return () => clearTimeout(t)
  }, [text, state, recording])

  // fromVoice: tras transcribir, el estado visible aun puede ser 'thinking'
  const send = async (q, fromVoice = false) => {
    const message = (q ?? text).trim()
    if (!message || (state === 'thinking' && !fromVoice)) return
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
      console.warn('StreamFlix AI:', e.message) // el detalle tecnico queda en la consola, no en el chat
      setMsgs((m) => [...m, { from: 'ai', text: 'No puedo conectarme ahora mismo. Inténtalo en un momento.' }])
      setState('error')
      setTimeout(() => setState((s) => (s === 'error' ? 'idle' : s)), 3000)
    }
  }

  const say = (t) => setMsgs((m) => [...m, { from: 'ai', text: t }])

  const startMic = async () => {
    let stream
    try {
      stream = await navigator.mediaDevices.getUserMedia({ audio: true })
    } catch {
      return say('No tengo permiso para usar el micrófono. Actívalo en el navegador o escríbeme.')
    }
    stopSpeaking()
    const mr = new MediaRecorder(stream)
    const chunks = []
    // nivel de voz para la esfera (10 veces por segundo, sin re-renderizar a 60 fps)
    const ctx = new AudioContext()
    const an = ctx.createAnalyser()
    an.fftSize = 512
    ctx.createMediaStreamSource(stream).connect(an)
    const buf = new Uint8Array(an.fftSize)
    const meter = setInterval(() => {
      an.getByteTimeDomainData(buf)
      let peak = 0
      for (const v of buf) peak = Math.max(peak, Math.abs(v - 128))
      setLevel(Math.min(1, peak / 64))
    }, 100)
    const limit = setTimeout(() => mr.state === 'recording' && mr.stop(), MAX_REC_MS)
    const cleanup = () => { clearInterval(meter); clearTimeout(limit); stream.getTracks().forEach((t) => t.stop()); ctx.close(); setLevel(0) }
    rec.current = { mr, cleanup }
    mr.ondataavailable = (e) => e.data.size && chunks.push(e.data)
    mr.onstop = async () => {
      cleanup()
      rec.current = null
      setRecording(false)
      setState('thinking')
      try {
        const r = await api.transcribe(new Blob(chunks, { type: mr.mimeType }))
        setState('idle')
        if (r.text) send(r.text, true)
        else say('No te escuché bien. ¿Me lo repites?')
      } catch (e) {
        say(e.message) // el backend ya devuelve un mensaje para el usuario
        setState('error')
        setTimeout(() => setState((s) => (s === 'error' ? 'idle' : s)), 3000)
      }
    }
    mr.start()
    setRecording(true)
    setState('listening')
  }
  const toggleMic = () => (recording ? rec.current?.mr.stop() : startMic())

  return (
    <div className="assistant">
      <aside className="assistant-orb">
        <div className="orb-box" ref={orbRef}>
          <div className={'sphere-wrap state-' + state}>
            <Sphere size={orb} state={state} energy={recording ? level : state === 'listening' ? Math.min(1, typed / 30) : 0} />
          </div>
        </div>
        <span className="state-pill" aria-live="polite" title="Motor conversacional local con tu historial del catálogo de prueba">
          <span className={'state-dot ' + state} /> {STATE_LABEL[state]}
        </span>
      </aside>

      <section className="assistant-main">
      <header className="assistant-head">
        <div className="assistant-greet">
          <h1>¡Hey! ¿Qué tal?</h1>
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
                  {m.data.understood && Object.keys(m.data.understood).length > 0 && (
                    <div className="understood">
                      {Object.entries(m.data.understood).map(([k, v]) => {
                        const label = UNDERSTOOD[k] ? UNDERSTOOD[k](v) : null
                        return label && <span key={k} className={'tag' + (k === 'generoAprendido' ? ' learned' : '')}>{label}</span>
                      })}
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
          <button type="button" className={'mic-btn' + (recording ? ' on' : '')} onClick={toggleMic}
            disabled={!micSupported || voiceUp === false || (state === 'thinking' && !recording)} aria-pressed={recording}
            aria-label={recording ? 'Dejar de grabar y enviar' : 'Hablar con StreamFlix AI'}
            title={!micSupported ? 'Este navegador no permite grabar audio'
              : voiceUp === false ? 'El servicio de voz no está activo: arráncalo con iniciar.bat (puedes escribir)' : recording ? 'Pulsa para terminar (máx. 15 s)' : 'Pulsa para hablar'}>
            {recording ? '■' : '🎙'}
          </button>
          <input value={text} placeholder="Escribe o habla conmigo…" aria-label="Mensaje para StreamFlix AI"
            onChange={(e) => { setText(e.target.value); setTyped(e.target.value.length); if (state === 'idle' || state === 'recommending') setState('listening') }} />
          <button className="btn primary" disabled={!text.trim() || state === 'thinking'}>Enviar</button>
        </form>
      </div>
      </section>
    </div>
  )
}
