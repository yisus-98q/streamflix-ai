// Voz femenina en español con la síntesis de voz del navegador: sin claves ni servicios externos.
// Prioriza voces neuronales femeninas (Edge: Dalia, Elvira, Ximena…), luego Google español (Chrome) y las clásicas de Windows.
const FEMALE = ['Dalia', 'Elvira', 'Ximena', 'Paloma', 'Salome', 'Camila', 'Elena', 'Google español', 'Sabina', 'Helena', 'Laura', 'Paulina', 'Monica', 'Mónica']
export const voiceAvailable = typeof window !== 'undefined' && 'speechSynthesis' in window

const rank = (v) => {
  const i = FEMALE.findIndex((n) => v.name.includes(n))
  return i < 0 ? 100 : i - (/Natural|Neural|Online/.test(v.name) ? 50 : 0)
}

export function pickVoice() {
  if (!voiceAvailable) return null
  return speechSynthesis.getVoices().filter((v) => /^es/i.test(v.lang)).sort((a, b) => rank(a) - rank(b))[0] ?? null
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
