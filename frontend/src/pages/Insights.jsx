import React, { useContext, useEffect, useState } from 'react'
import { Bar, BarChart, CartesianGrid, Cell, ErrorBar, Legend, Line, LineChart, ResponsiveContainer, Tooltip, XAxis, YAxis } from 'recharts'
import { AppContext } from '../App.jsx'
import { api, fmt } from '../api.js'

// Paletas de los graficos por tema (Recharts necesita colores concretos en los atributos SVG)
const PALETTE = {
  light: { grid: 'rgba(98,71,31,.10)', axis: '#6b5a42', old: '#c4bdb2', a: '#62471f', b: '#a06d2b', c: '#d9a86c', label: '#4a3a22', err: '#2b2013' },
  dark: { grid: 'rgba(238,235,229,.10)', axis: '#a89a86', old: '#6b5f4f', a: '#f9dab2', b: '#a06d2b', c: '#d2d2d2', label: '#eeebe5', err: '#fff' },
}
let C = PALETTE.light
const tip = { contentStyle: { background: 'var(--surface-strong)', border: '1px solid var(--border)', borderRadius: 12, color: 'var(--text)', boxShadow: 'var(--shadow)', backdropFilter: 'blur(12px)' }, cursor: { fill: 'var(--surface-tint)' } }
const short = (n) => n.replace(' (sistema anterior)', ' (anterior)').replace('Filtrado ', '')
const isOld = (n) => n.startsWith('Popularidad')
const tiny = (n) => isOld(n) ? 'Anterior' : n.replace('Filtrado colaborativo', 'Colaborativo').replace('Filtrado por contenido', 'Contenido').replace('Árbol de decisión', 'Árbol')

/** Nodo del arbol de decision, dibujado de forma RECURSIVA. */
function TreeNode({ node, depth = 0 }) {
  const [open, setOpen] = useState(depth < 2)
  if (!node || depth > 8) return null
  const n = node.counts.reduce((a, b) => a + b, 0)
  if (!node.left) {
    return (
      <div className={'tnode leaf ' + node.label}>
        <b>{node.label}</b>
        <span>{n} casos · {Math.round((100 * node.counts[node.prediction]) / n)} %</span>
      </div>
    )
  }
  return (
    <div className="tbranch">
      <button className="tnode" onClick={() => setOpen(!open)} aria-expanded={open}>
        <b>{node.featureName} ≤ {node.threshold.toFixed(2)}</b>
        <span>{n} casos · gini {node.gini.toFixed(2)} {open ? '▾' : '▸'}</span>
      </button>
      {open && (
        <div className="tkids">
          <div><small className="muted">sí</small><TreeNode node={node.left} depth={depth + 1} /></div>
          <div><small className="muted">no</small><TreeNode node={node.right} depth={depth + 1} /></div>
        </div>
      )}
    </div>
  )
}

export function Survey({ onSent }) {
  const { userId, notify } = useContext(AppContext)
  const [s, setS] = useState({ matches: 0, interesting: 0, satisfaction: 0, wouldReturn: null, improvement: '' })
  const Q = [['matches', '1. ¿Las recomendaciones coinciden con tus gustos?'], ['interesting', '2. ¿Encontraste películas interesantes?'], ['satisfaction', '3. ¿Qué tan satisfecho estás con las recomendaciones?']]
  const ok = s.matches && s.interesting && s.satisfaction && s.wouldReturn !== null
  const send = async () => {
    await api.sendSurvey({ userId, ...s, model: JSON.parse(localStorage.getItem('sf-rec') || '{}').model || 'hybrid' })
    notify('¡Gracias! Respuesta guardada en la base de datos')
    setS({ matches: 0, interesting: 0, satisfaction: 0, wouldReturn: null, improvement: '' })
    onSent?.()
  }
  return (
    <div className="survey">
      {Q.map(([k, q]) => (
        <fieldset key={k}><legend>{q}</legend>
          <div className="scale">{[1, 2, 3, 4, 5].map((v) => <button key={v} type="button" className={s[k] === v ? 'on' : ''} onClick={() => setS({ ...s, [k]: v })} aria-pressed={s[k] === v}>{v}</button>)}</div>
        </fieldset>
      ))}
      <fieldset><legend>4. ¿Volverías a utilizar la plataforma?</legend>
        <div className="scale">{[[true, 'Sí'], [false, 'No']].map(([v, l]) => <button key={l} type="button" className={s.wouldReturn === v ? 'on' : ''} onClick={() => setS({ ...s, wouldReturn: v })}>{l}</button>)}</div>
      </fieldset>
      <fieldset><legend>5. ¿Qué mejorarías del sistema?</legend>
        <textarea rows="3" value={s.improvement} maxLength={1000} onChange={(e) => setS({ ...s, improvement: e.target.value })} />
      </fieldset>
      <button className="btn primary" disabled={!ok} onClick={send}>Enviar encuesta</button>
    </div>
  )
}

export default function Insights({ embedded = false }) {
  const { theme } = useContext(AppContext)
  C = PALETTE[theme] || PALETTE.light
  const [stats, setStats] = useState(null)
  const [ev, setEv] = useState(null)
  const [tree, setTree] = useState(null)
  const [survey, setSurvey] = useState(null)
  const loadSurvey = () => api.survey().then(setSurvey)

  useEffect(() => {
    api.stats().then(setStats)
    api.tree().then(setTree)
    loadSurvey()
    let stop = false
    const poll = async () => {
      const r = await api.evaluation()
      if (stop) return
      setEv(r)
      if (r.status !== 'done') setTimeout(poll, 3000)
      else api.tree().then(setTree)
    }
    poll()
    return () => { stop = true }
  }, [])

  const rerun = async () => { await api.runEvaluation(); setEv({ status: 'running', report: ev?.report }); setTimeout(async function p() { const r = await api.evaluation(); setEv(r); if (r.status !== 'done') setTimeout(p, 3000) }, 3000) }
  const r = ev?.report
  const cv = r?.crossValidation.map((m) => ({ name: short(m.model), P: m.precision, R: m.recall, N: m.ndcg, Pe: m.precisionStd, Re: m.recallStd, Ne: m.ndcgStd, old: isOld(m.model) }))
  const cmp = r?.comparison.map((b) => ({ ...b, name: tiny(b.model), old: isOld(b.model) }))

  return (
    <div className="insights">
      {!embedded && <h1 className="page-title">Evidencias y pruebas</h1>}
      <p className="notice glass">⚠ Todas las cifras proceden de pruebas con el <b>conjunto de datos ficticio</b> generado para este proyecto. No son resultados de una empresa real.</p>

      {stats && (
        <section className="kpis big rise">
          <div><b>{stats.users}</b><span>usuarios de prueba</span></div>
          <div><b>{stats.titles}</b><span>títulos ({stats.movies} películas · {stats.series} series)</span></div>
          <div><b>{stats.interactions.toLocaleString('es')}</b><span>interacciones</span></div>
          <div><b>{stats.ratings.toLocaleString('es')}</b><span>calificaciones</span></div>
          <div><b>{stats.completedPct} %</b><span>completadas</span></div>
          <div><b>{r ? (r.totalMs / 1000).toFixed(1) + ' s' : '…'}</b><span>evaluación completa</span></div>
        </section>
      )}
      {stats && <p className="tiny muted">Base de datos activa: {stats.database}</p>}

      {stats && (
        <div className="two">
          <section className="glass panel"><h3>Reproducciones por género</h3>
            <ResponsiveContainer width="100%" height={260}>
              <BarChart data={Object.entries(stats.viewsByGenre).map(([k, v]) => ({ k, v }))} layout="vertical" margin={{ left: 40 }}>
                <CartesianGrid stroke={C.grid} horizontal={false} /><XAxis type="number" stroke={C.axis} /><YAxis type="category" dataKey="k" stroke={C.axis} width={100} fontSize={12} />
                <Tooltip {...tip} /><Bar dataKey="v" name="Reproducciones" fill={C.a} radius={[0, 6, 6, 0]} />
              </BarChart>
            </ResponsiveContainer>
          </section>
          <section className="glass panel"><h3>Interacciones por mes</h3>
            <ResponsiveContainer width="100%" height={260}>
              <LineChart data={Object.entries(stats.viewsByMonth).map(([k, v]) => ({ k, v }))}>
                <CartesianGrid stroke={C.grid} /><XAxis dataKey="k" stroke={C.axis} fontSize={11} /><YAxis stroke={C.axis} />
                <Tooltip {...tip} /><Line type="monotone" dataKey="v" name="Interacciones" stroke={C.b} strokeWidth={2} dot={false} />
              </LineChart>
            </ResponsiveContainer>
          </section>
        </div>
      )}

      <section className="glass panel">
        <div className="panel-head">
          <h2>Validación de los modelos</h2>
          <button className="btn ghost" onClick={rerun} disabled={ev?.status === 'running'}>{ev?.status === 'running' ? 'Evaluando…' : '↻ Volver a evaluar'}</button>
        </div>
        {!r ? <div className="eval-wait"><div className="loader" /><p className="muted">Ejecutando validación cruzada de 5 particiones y separación cronológica (≈30 s)…</p></div> : (
          <>
            <p className="muted">K = {r.k} · {r.folds} particiones · relevante = preferencia ≥ 0.6 · generado {new Date(r.generatedAt).toLocaleString('es')}</p>
            <h3>Validación cruzada ({r.folds} particiones): media ± desviación</h3>
            <ResponsiveContainer width="100%" height={300}>
              <BarChart data={cv}>
                <CartesianGrid stroke={C.grid} vertical={false} /><XAxis dataKey="name" stroke={C.axis} fontSize={12} /><YAxis stroke={C.axis} domain={[0, 'auto']} />
                <Tooltip {...tip} formatter={(v) => v.toFixed(3)} /><Legend />
                <Bar dataKey="P" name={`Precision@${r.k}`} fill={C.a} radius={[6, 6, 0, 0]}><ErrorBar dataKey="Pe" stroke={C.err} /></Bar>
                <Bar dataKey="R" name={`Recall@${r.k}`} fill={C.b} radius={[6, 6, 0, 0]}><ErrorBar dataKey="Re" stroke={C.err} /></Bar>
                <Bar dataKey="N" name={`NDCG@${r.k}`} fill={C.c} radius={[6, 6, 0, 0]}><ErrorBar dataKey="Ne" stroke={C.err} /></Bar>
              </BarChart>
            </ResponsiveContainer>
            <h3>Separación cronológica <small className="muted">entrena con lo anterior a {r.temporalCutoff.slice(0, 10)} y prueba con lo posterior</small></h3>
            <div className="table-wrap">
              <table>
                <thead><tr><th>Modelo</th><th>Precision@K</th><th>Recall@K</th><th>F1@K</th><th>NDCG@K</th><th>RMSE</th><th>MAE</th><th>ms/usuario</th><th>Cobertura</th></tr></thead>
                <tbody>{r.temporal.map((m) => (
                  <tr key={m.model} className={m.model === r.bestModel ? 'best' : ''}>
                    <td>{m.model}{m.model === r.bestModel && ' ★'}</td><td>{fmt.n(m.precision)}</td><td>{fmt.n(m.recall)}</td><td>{fmt.n(m.f1)}</td><td>{fmt.n(m.ndcg)}</td>
                    <td>{fmt.n(m.rmse)}</td><td>{fmt.n(m.mae)}</td><td>{fmt.n(m.msPerUser, 2)}</td><td>{fmt.pct(m.coverage, 0)}</td>
                  </tr>))}
                </tbody>
              </table>
            </div>
            <p>Mejor modelo según NDCG@{r.k} en la separación cronológica: <b>{r.bestModel}</b>.</p>
          </>
        )}
      </section>

      {cmp && (
        <section className="glass panel">
          <h2>Sistema anterior vs. sistema propuesto</h2>
          <p className="muted">Sobre el periodo de prueba cronológico: qué pasa con los títulos recomendados que el usuario vio después.</p>
          <div className="compare">
            {[['precision', 'Precisión de recomendaciones', (v) => v.toFixed(3)], ['responseMs', 'Tiempo de respuesta (ms/usuario)', (v) => v.toFixed(2)],
              ['satisfaction', 'Satisfacción estimada (1-5)', (v) => v.toFixed(2)], ['watchMinutesPerUser', 'Minutos vistos por usuario', (v) => v.toFixed(0)],
              ['completionRate', 'Títulos completados', (v) => (v * 100).toFixed(1) + ' %']].map(([k, title, f]) => (
              <div key={k} className="compare-chart">
                <h4>{title}</h4>
                <ResponsiveContainer width="100%" height={190}>
                  <BarChart data={cmp} margin={{ top: 16 }}>
                    <XAxis dataKey="name" stroke={C.axis} fontSize={11} interval={0} /><YAxis stroke={C.axis} fontSize={11} domain={k === 'satisfaction' ? [1, 5] : [0, 'auto']} />
                    <Tooltip {...tip} formatter={(v) => f(v)} />
                    <Bar dataKey={k} name={title} radius={[6, 6, 0, 0]} label={{ position: 'top', fill: C.label, fontSize: 10, formatter: f }}>
                      {cmp.map((d) => <Cell key={d.name} fill={d.old ? C.old : C.a} />)}
                    </Bar>
                  </BarChart>
                </ResponsiveContainer>
              </div>
            ))}
          </div>
          <p className="tiny muted">Satisfacción estimada = calificación (o preferencia implícita escalada a 1-5) de los títulos recomendados que el usuario vio en el periodo de prueba. Gris = sistema anterior.</p>
          <h3>Ajuste de pesos del modelo híbrido</h3>
          <div className="table-wrap"><table>
            <thead><tr><th>Colaborativo</th><th>Contenido</th><th>Popularidad</th><th>NDCG@K</th><th>Precision@K</th></tr></thead>
            <tbody>{r.hybridWeights.map((w, i) => {
              const s = w.weights.collaborative + w.weights.content + w.weights.popularity
              return <tr key={i}><td>{fmt.pct(w.weights.collaborative / s, 0)}</td><td>{fmt.pct(w.weights.content / s, 0)}</td><td>{fmt.pct(w.weights.popularity / s, 0)}</td><td>{fmt.n(w.ndcg)}</td><td>{fmt.n(w.precision)}</td></tr>
            })}</tbody>
          </table></div>
        </section>
      )}

      {tree && (
        <section className="glass panel">
          <h2>Árbol de decisión (CART propio)</h2>
          <p className="muted">{tree.nodes} nodos · profundidad {tree.depth} (máx. {tree.maxDepth}) · hoja mínima {tree.minLeaf} · {tree.trainRows.toLocaleString('es')} filas · entrenado en {tree.trainMs} ms.
            Variables: {tree.features.join(', ')}. Salida: interés {tree.classes.join(' / ')}.</p>
          {tree.comparison && (
            <div className="kpis">
              <div><b>{fmt.pct(tree.comparison.ownAccuracy)}</b><span>exactitud CART propio</span></div>
              <div><b>{fmt.pct(tree.comparison.smileAccuracy)}</b><span>exactitud Smile</span></div>
              <div><b>{fmt.pct(tree.comparison.majorityAccuracy)}</b><span>clase mayoritaria (referencia)</span></div>
              <div><b>{tree.comparison.ownTrainMs} / {tree.comparison.smileTrainMs} ms</b><span>entrenamiento propio / Smile</span></div>
            </div>
          )}
          <div className="tree-view"><TreeNode node={tree.root} /></div>
          <details><summary>Ver las {tree.rules.length} reglas SI… ENTONCES…</summary>
            <ol className="rules">{tree.rules.map((x, i) => <li key={i}>{x}</li>)}</ol>
          </details>
        </section>
      )}

      <div className="two">
        <section className="glass panel"><h2>Encuesta de satisfacción</h2><Survey onSent={loadSurvey} /></section>
        <section className="glass panel"><h2>Resultados de la encuesta</h2>
          {!survey?.responses ? <p className="muted">Aún no hay respuestas. Las respuestas reales de la demo se guardan en la base de datos y aparecen aquí.</p> : (
            <>
              <p>{survey.responses} respuestas · {survey.wouldReturnPct} % volvería a usar la plataforma</p>
              <ResponsiveContainer width="100%" height={220}>
                <BarChart data={[['matches', 'Coinciden'], ['interesting', 'Interesantes'], ['satisfaction', 'Satisfacción']].map(([k, l]) => ({ l, v: survey[k].average }))}>
                  <CartesianGrid stroke={C.grid} vertical={false} /><XAxis dataKey="l" stroke={C.axis} /><YAxis domain={[0, 5]} stroke={C.axis} />
                  <Tooltip {...tip} /><Bar dataKey="v" name="Media (1-5)" fill={C.c} radius={[6, 6, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
              <ResponsiveContainer width="100%" height={180}>
                <BarChart data={[1, 2, 3, 4, 5].map((v, i) => ({ v: `${v} ★`, n: survey.satisfaction.distribution[i] }))}>
                  <XAxis dataKey="v" stroke={C.axis} /><YAxis allowDecimals={false} stroke={C.axis} /><Tooltip {...tip} />
                  <Bar dataKey="n" name="Respuestas (satisfacción)" fill={C.b} radius={[6, 6, 0, 0]} />
                </BarChart>
              </ResponsiveContainer>
              {survey.comments.length > 0 && <ul className="comments">{survey.comments.map((c, i) => <li key={i}>“{c}”</li>)}</ul>}
            </>
          )}
        </section>
      </div>
    </div>
  )
}
