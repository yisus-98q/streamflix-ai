import React, { useEffect, useRef } from 'react'

/**
 * Esfera de StreamFlix AI DJ dibujada en <canvas>.
 * Estados: idle (inactivo), listening (escuchando), thinking (pensando), responding (respondiendo),
 * recommending (recomendando), error.  Cada estado cambia velocidad, color, anillos y particulas;
 * la transicion entre estados se interpola suavemente. `energy` (0-1) reacciona a lo que escribe el usuario.
 */
const STATES = {
  idle:         { speed: 0.35, hue: 34, spread: 0.10, rings: 1, ringSpeed: 0.25, particles: 0,  glow: 0.55 },
  listening:    { speed: 0.6,  hue: 28, spread: 0.16, rings: 3, ringSpeed: 0.7,  particles: 0,  glow: 0.75 },
  thinking:     { speed: 1.6,  hue: 40, spread: 0.22, rings: 2, ringSpeed: 1.4,  particles: 18, glow: 0.8 },
  responding:   { speed: 0.9,  hue: 24, spread: 0.18, rings: 4, ringSpeed: 1.0,  particles: 6,  glow: 0.9 },
  recommending: { speed: 0.8,  hue: 36, spread: 0.2,  rings: 3, ringSpeed: 0.8,  particles: 28, glow: 1.0 },
  error:        { speed: 0.25, hue: 8,  spread: 0.06, rings: 0, ringSpeed: 0.1,  particles: 0,  glow: 0.4 },
}

export default function Sphere({ size = 320, state = 'idle', energy = 0, mini = false }) {
  const ref = useRef(null)
  const target = useRef(STATES[state])
  const energyRef = useRef(energy)
  target.current = STATES[state] || STATES.idle
  energyRef.current = energy

  useEffect(() => {
    const canvas = ref.current
    const ctx = canvas.getContext('2d')
    const dpr = Math.min(window.devicePixelRatio || 1, 2)
    canvas.width = size * dpr
    canvas.height = size * dpr
    ctx.scale(dpr, dpr)
    const reduce = window.matchMedia('(prefers-reduced-motion: reduce)').matches
    const cur = { ...STATES.idle, e: 0 }
    let t = 0, raf, last = performance.now()
    const parts = Array.from({ length: 30 }, (_, i) => ({ a: (i / 30) * Math.PI * 2, r: 0.62 + Math.random() * 0.25, s: 0.3 + Math.random() * 0.7 }))

    const frame = (now) => {
      const dt = Math.min(0.05, (now - last) / 1000)
      last = now
      const g = target.current
      // interpolacion suave hacia el estado objetivo (~500 ms)
      for (const k of Object.keys(g)) cur[k] += (g[k] - cur[k]) * Math.min(1, dt * 4)
      cur.e += (energyRef.current - cur.e) * Math.min(1, dt * 6)
      t += dt * cur.speed * (reduce ? 0.2 : 1)

      const W = size, c = W / 2, R = W * 0.3 * (1 + cur.e * 0.06)
      // tema blanco: colores mas saturados y mezcla normal; tema oscuro: mezcla aditiva luminosa
      const light = document.documentElement.dataset.theme !== 'dark'
      ctx.clearRect(0, 0, W, W)
      ctx.globalCompositeOperation = light ? 'source-over' : 'lighter'

      if (light && !mini) { // sombra suave bajo la esfera
        const sh = ctx.createRadialGradient(c, c + R * 1.22, 0, c, c + R * 1.22, R * 0.9)
        sh.addColorStop(0, 'rgba(98,71,31,0.16)')
        sh.addColorStop(1, 'rgba(98,71,31,0)')
        ctx.fillStyle = sh
        ctx.fillRect(0, 0, W, W)
      }

      // halo exterior
      const halo = ctx.createRadialGradient(c, c, R * 0.4, c, c, R * 1.7)
      halo.addColorStop(0, `hsla(${cur.hue},90%,${light ? 68 : 60}%,${(light ? 0.3 : 0.25) * cur.glow})`)
      halo.addColorStop(1, `hsla(34,90%,${light ? 80 : 40}%,0)`)
      ctx.fillStyle = halo
      ctx.fillRect(0, 0, W, W)

      // anillos / ondas
      if (!mini) for (let i = 0; i < Math.round(cur.rings); i++) {
        const p = (t * cur.ringSpeed * 0.5 + i / Math.max(1, cur.rings)) % 1
        ctx.beginPath()
        ctx.ellipse(c, c, R * (1.05 + p * 0.75), R * (1.05 + p * 0.75) * (0.92 + 0.08 * Math.sin(t + i)), t * 0.2 + i, 0, Math.PI * 2)
        ctx.strokeStyle = light ? `hsla(${cur.hue + i * 4},75%,58%,${(1 - p) * 0.45})` : `hsla(${cur.hue + i * 4},90%,70%,${(1 - p) * 0.35})`
        ctx.lineWidth = 1.5
        ctx.stroke()
      }

      // nucleo: varias "burbujas" de luz que se mueven organicamente dentro de la esfera
      ctx.save()
      ctx.beginPath()
      ctx.arc(c, c, R, 0, Math.PI * 2)
      ctx.clip()
      if (light) {
        const base = ctx.createRadialGradient(c - R * 0.3, c - R * 0.3, 0, c, c, R)
        base.addColorStop(0, '#ffffff')
        base.addColorStop(1, `hsl(${cur.hue},80%,90%)`)
        ctx.fillStyle = base
      } else ctx.fillStyle = `hsl(${cur.hue - 20},70%,12%)`
      ctx.fillRect(0, 0, W, W)
      for (let i = 0; i < 5; i++) {
        const a = t * (0.6 + i * 0.17) + i * 1.3
        const off = R * (cur.spread + 0.25 + cur.e * 0.15)
        const x = c + Math.cos(a) * off * Math.sin(t * 0.7 + i)
        const y = c + Math.sin(a * 1.1) * off * Math.cos(t * 0.5 + i)
        const br = R * (0.55 + 0.15 * Math.sin(t * 1.3 + i))
        const grd = ctx.createRadialGradient(x, y, 0, x, y, br)
        grd.addColorStop(0, light ? `hsla(${cur.hue + i * 5 - 10},90%,${58 + i * 3}%,0.72)` : `hsla(${cur.hue + i * 5 - 10},95%,${62 + i * 3}%,0.85)`)
        grd.addColorStop(1, `hsla(${cur.hue + i * 5},90%,50%,0)`)
        ctx.fillStyle = grd
        ctx.fillRect(0, 0, W, W)
      }
      ctx.restore()

      // brillo especular y borde de cristal
      ctx.globalCompositeOperation = 'source-over'
      const spec = ctx.createRadialGradient(c - R * 0.35, c - R * 0.4, 0, c - R * 0.35, c - R * 0.4, R * 0.7)
      spec.addColorStop(0, `rgba(255,255,255,${light ? 0.6 : 0.35})`)
      spec.addColorStop(1, 'rgba(255,255,255,0)')
      ctx.fillStyle = spec
      ctx.beginPath(); ctx.arc(c, c, R, 0, Math.PI * 2); ctx.fill()
      ctx.strokeStyle = light ? `hsla(${cur.hue},70%,60%,0.45)` : `hsla(${cur.hue},80%,85%,0.35)`
      ctx.lineWidth = 1
      ctx.stroke()

      // particulas en orbita (pensando / recomendando)
      const np = Math.round(cur.particles)
      for (let i = 0; i < np && !mini; i++) {
        const p = parts[i]
        const a = p.a + t * p.s
        const rr = R * (1.15 + p.r * 0.6)
        ctx.fillStyle = `hsla(${cur.hue + 8},${light ? '85%,58%' : '100%,80%'},${0.4 + 0.4 * Math.sin(t * 3 + i)})`
        ctx.beginPath()
        ctx.arc(c + Math.cos(a) * rr, c + Math.sin(a) * rr * 0.55, 1.6, 0, Math.PI * 2)
        ctx.fill()
      }
      raf = requestAnimationFrame(frame)
    }
    raf = requestAnimationFrame(frame)
    return () => cancelAnimationFrame(raf)
  }, [size, mini])

  return <canvas ref={ref} className="sphere" style={{ width: size, height: size }} aria-hidden="true" />
}
