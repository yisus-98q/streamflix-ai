// Lectura en voz alta con la voz en español del sistema operativo: sin claves ni servicios externos.
// Se excluyen las voces de Google (remotas en Chrome); si no hay voz local en español, decide el navegador.
export const voiceAvailable = typeof window !== 'undefined' && 'speechSynthesis' in window

export function pickVoice() {
  if (!voiceAvailable) return null
  const es = speechSynthesis.getVoices().filter((v) => /^es/i.test(v.lang) && !/google/i.test(v.name))
  return es.find((v) => v.localService) ?? es[0] ?? null
}

/** Lee el texto en voz alta; la promesa se resuelve al terminar (o al cancelarse). */
export function speak(text) {
  if (!voiceAvailable) return Promise.resolve()
  speechSynthesis.cancel()
  return new Promise((done) => {
    const u = new SpeechSynthesisUtterance(text)
    const v = pickVoice()
    if (v) u.voice = v
    u.lang = v?.lang ?? 'es-ES'
    u.rate = 1.03
    u.pitch = 1.05
    u.onend = u.onerror = () => done()
    setTimeout(done, text.length * 90 + 3000) // algunos navegadores no emiten onend: la esfera no se queda "respondiendo"
    speechSynthesis.speak(u)
  })
}

export const stopSpeaking = () => { if (voiceAvailable) speechSynthesis.cancel() }
