import React, { useMemo } from 'react'

// Posters generados por codigo (SVG): sin imagenes con derechos de autor y coherentes con el catalogo ficticio.
// Cada genero tiene una paleta y un motivo visual; la semilla es el id del titulo.
const PALETTES = {
  'Ciencia ficción': ['#0b1a4a', '#3a2ba0', '#5ee7ff'],
  'Acción': ['#2a0a0a', '#b3261e', '#ffb347'],
  'Drama': ['#1a1426', '#5b4b8a', '#f4c095'],
  'Comedia': ['#3b1d4a', '#ff7eb6', '#ffe66d'],
  'Suspenso': ['#07141a', '#1f5560', '#c9f0ff'],
  'Terror': ['#050507', '#3d0b14', '#d7263d'],
  'Romance': ['#2b0f25', '#c2477a', '#ffd1dc'],
  'Animación': ['#0e2a47', '#2bb6a8', '#ffd166'],
  'Documental': ['#0d1f16', '#2f7a4f', '#e9f5db'],
  'Fantasía': ['#170b33', '#7b2ff7', '#f9c74f'],
  'Crimen': ['#0c0c10', '#3a3f58', '#f2c14e'],
  'Aventura': ['#1f1208', '#c06014', '#ffe8a3'],
}

// mulberry32: generador pseudoaleatorio con buena dispersion entre semillas consecutivas
function rng(seed) {
  let a = (seed * 2654435761) >>> 0
  return () => {
    a = (a + 0x6d2b79f5) >>> 0
    let t = a
    t = Math.imul(t ^ (t >>> 15), t | 1)
    t ^= t + Math.imul(t ^ (t >>> 7), t | 61)
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296
  }
}

function Motif({ genre, r, c, gid }) {
  const [, mid, hi] = c
  switch (genre) {
    case 'Ciencia ficción':
      return (<g>
        {Array.from({ length: 40 }, (_, i) => <circle key={i} cx={r() * 200} cy={r() * 300} r={r() * 1.2 + 0.2} fill="#fff" opacity={r() * 0.8} />)}
        <circle cx={60 + r() * 80} cy={110 + r() * 40} r={48} fill={`url(#${gid})`} />
        <ellipse cx="100" cy="130" rx="92" ry="16" fill="none" stroke={hi} strokeWidth="2" opacity=".55" transform={`rotate(${-18 + r() * 10} 100 130)`} />
      </g>)
    case 'Acción':
      return (<g>{Array.from({ length: 6 }, (_, i) => <rect key={i} x={-40 + i * 45} y="-20" width={8 + r() * 18} height="360" fill={i % 2 ? hi : mid} opacity={0.18 + r() * 0.3} transform="rotate(25 100 150)" />)}
        <circle cx={140} cy={90} r={30} fill={hi} opacity=".5" /></g>)
    case 'Terror':
      return (<g>{Array.from({ length: 14 }, (_, i) => <rect key={i} x={i * 15 + r() * 6} y={r() * 60} width="2" height={150 + r() * 150} fill={hi} opacity={0.08 + r() * 0.2} />)}
        <circle cx="100" cy="120" r="26" fill="#000" stroke={hi} strokeOpacity=".6" /><circle cx="100" cy="120" r="5" fill={hi} /></g>)
    case 'Romance':
      return (<g><circle cx="80" cy="120" r="48" fill={mid} opacity=".55" /><circle cx="122" cy="128" r="48" fill={hi} opacity=".4" /></g>)
    case 'Comedia':
    case 'Animación':
      return (<g>{Array.from({ length: 9 }, (_, i) => <circle key={i} cx={r() * 200} cy={40 + r() * 200} r={10 + r() * 34} fill={i % 2 ? hi : mid} opacity={0.35 + r() * 0.4} />)}</g>)
    case 'Documental':
    case 'Aventura':
      return (<g><circle cx={60 + r() * 80} cy="95" r="30" fill={hi} opacity=".75" />
        <path d={`M0 200 L${40 + r() * 30} ${120 + r() * 30} L${100 + r() * 20} 190 L${140 + r() * 20} ${110 + r() * 30} L200 180 L200 300 L0 300Z`} fill={mid} opacity=".85" />
        <path d="M0 230 L70 170 L130 220 L200 190 L200 300 L0 300Z" fill="#000" opacity=".35" /></g>)
    case 'Fantasía':
      return (<g>{Array.from({ length: 24 }, (_, i) => <circle key={i} cx={r() * 200} cy={r() * 200} r={r() * 1.6} fill={hi} />)}
        <path d="M100 40 L135 150 L100 210 L65 150Z" fill={mid} opacity=".7" stroke={hi} strokeOpacity=".7" /></g>)
    case 'Crimen':
      return (<g>{Array.from({ length: 10 }, (_, i) => <line key={i} x1={i * 22} y1="0" x2={i * 22} y2="300" stroke={hi} strokeOpacity=".12" />)}
        <rect x="30" y={90 + r() * 30} width="140" height="10" fill={hi} opacity=".8" /></g>)
    case 'Suspenso':
      return (<g>{[70, 54, 38, 22].map((rad, i) => <circle key={i} cx="100" cy="125" r={rad} fill="none" stroke={hi} strokeOpacity={0.15 + i * 0.15} strokeWidth="2" />)}</g>)
    default:
      return <circle cx="100" cy="110" r="50" fill={hi} opacity=".5" />
  }
}

export default function Poster({ title, wide = false }) {
  const genre = title.genres[0]
  const c = PALETTES[genre] || PALETTES['Drama']
  const id = `p${title.id}${wide ? 'w' : ''}`
  const motif = useMemo(() => <Motif genre={genre} r={rng(title.id)} c={c} gid={`${id}glow`} />, [title.id, genre, id])
  const vb = wide ? '0 40 200 140' : '0 0 200 300'
  return (
    <svg className="poster" style={{ filter: `hue-rotate(${(rng(title.id + 999)() - 0.5) * 50}deg)` }} viewBox={vb} preserveAspectRatio="xMidYMid slice" role="img" aria-label={`Póster de ${title.title}`}>
      <defs>
        <linearGradient id={`${id}bg`} x1="0" y1="0" x2="0.4" y2="1">
          <stop offset="0" stopColor={c[1]} /><stop offset="1" stopColor={c[0]} />
        </linearGradient>
        <radialGradient id={`${id}glow`} cx="40%" cy="35%"><stop offset="0" stopColor={c[2]} /><stop offset="1" stopColor={c[1]} stopOpacity=".2" /></radialGradient>
        <linearGradient id={`${id}fade`} x1="0" y1="0" x2="0" y2="1"><stop offset=".45" stopColor="#000" stopOpacity="0" /><stop offset="1" stopColor="#000" stopOpacity=".85" /></linearGradient>
      </defs>
      <rect width="200" height="300" fill={`url(#${id}bg)`} />
      {motif}
      <rect width="200" height="300" fill={`url(#${id}fade)`} />
      {!wide && (
        <>
          <text x="12" y="20" className="poster-badge">{title.type === 'SERIE' ? 'SERIE' : 'FILM'}</text>
          <foreignObject x="10" y="215" width="180" height="80">
            <div className="poster-title">{title.title}</div>
          </foreignObject>
        </>
      )}
    </svg>
  )
}
