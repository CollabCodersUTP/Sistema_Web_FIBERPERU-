'use client'

import { useMemo, useState } from 'react'

type Grouping = 'dia' | 'semana' | 'mes' | 'anio'

type Props = {
  title: string
  description: string
  dates: Array<string | undefined>
  itemLabel: string
}

const datePattern = /^\d{4}-\d{2}-\d{2}$/
const day = 24 * 60 * 60 * 1000

function parseDate(value: string): Date | null {
  if (!datePattern.test(value)) return null
  const date = new Date(`${value}T00:00:00Z`)
  return Number.isNaN(date.getTime()) || date.toISOString().slice(0, 10) !== value ? null : date
}

function startOf(date: Date, grouping: Grouping): Date {
  const result = new Date(date)
  if (grouping === 'semana') result.setUTCDate(result.getUTCDate() - (result.getUTCDay() + 6) % 7)
  if (grouping === 'mes') result.setUTCDate(1)
  if (grouping === 'anio') { result.setUTCMonth(0); result.setUTCDate(1) }
  return result
}

function next(date: Date, grouping: Grouping): Date {
  const result = new Date(date)
  if (grouping === 'dia') result.setTime(result.getTime() + day)
  if (grouping === 'semana') result.setUTCDate(result.getUTCDate() + 7)
  if (grouping === 'mes') result.setUTCMonth(result.getUTCMonth() + 1)
  if (grouping === 'anio') result.setUTCFullYear(result.getUTCFullYear() + 1)
  return result
}

function label(date: Date, grouping: Grouping): string {
  if (grouping === 'anio') return String(date.getUTCFullYear())
  const format = new Intl.DateTimeFormat('es-PE', { day: '2-digit', month: 'short', timeZone: 'UTC' })
  if (grouping === 'semana') return `Sem. ${format.format(date)}`
  if (grouping === 'mes') return new Intl.DateTimeFormat('es-PE', { month: 'short', year: 'numeric', timeZone: 'UTC' }).format(date)
  return format.format(date)
}

export default function ActivityChart({ title, description, dates, itemLabel }: Props) {
  const [grouping, setGrouping] = useState<Grouping>('mes')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')

  const result = useMemo(() => {
    if (from && to && from > to) return { error: 'La fecha inicial no puede ser posterior a la final.', bars: [], total: 0 }
    const all = dates.map(value => value?.slice(0, 10) || '').filter(value => parseDate(value) !== null)
    if (!all.length) return { error: '', bars: [], total: 0 }
    const matching = all.filter(value => (!from || value >= from) && (!to || value <= to))
    if (!matching.length) return { error: '', bars: [], total: 0 }
    const first = parseDate(from || matching.reduce((a, b) => a < b ? a : b))!
    const last = parseDate(to || matching.reduce((a, b) => a > b ? a : b))!
    const counts = new Map<string, number>()
    for (const value of matching) {
      const key = startOf(parseDate(value)!, grouping).toISOString().slice(0, 10)
      counts.set(key, (counts.get(key) || 0) + 1)
    }
    const bars: Array<{ key: string; name: string; count: number }> = []
    const end = startOf(last, grouping).getTime()
    for (let cursor = startOf(first, grouping); cursor.getTime() <= end; cursor = next(cursor, grouping)) {
      if (bars.length >= 90) return { error: 'Hay más de 90 periodos. Reduce el rango o agrupa por semana, mes o año.', bars: [], total: matching.length }
      const key = cursor.toISOString().slice(0, 10)
      bars.push({ key, name: label(cursor, grouping), count: counts.get(key) || 0 })
    }
    return { error: '', bars, total: matching.length }
  }, [dates, from, to, grouping])

  const maximum = Math.max(1, ...result.bars.map(bar => bar.count))
  return <section className="panel activity-chart-panel" aria-label={title}>
    <div className="activity-chart-heading"><div><h2>{title}</h2><p>{description}</p></div><strong>{result.total} en el periodo</strong></div>
    <div className="activity-chart-filters">
      <label>Desde<input type="date" value={from} max={to || undefined} onChange={event => setFrom(event.target.value)} /></label>
      <label>Hasta<input type="date" value={to} min={from || undefined} onChange={event => setTo(event.target.value)} /></label>
      <label>Agrupar por<select value={grouping} onChange={event => setGrouping(event.target.value as Grouping)}><option value="dia">Día</option><option value="semana">Semana</option><option value="mes">Mes</option><option value="anio">Año</option></select></label>
      {(from || to) && <button type="button" className="secondary mini" onClick={() => { setFrom(''); setTo('') }}>Limpiar fechas</button>}
    </div>
    {result.error ? <p className="activity-chart-message" role="alert">{result.error}</p> : result.bars.length ?
      <div className="activity-chart-scroll" role="img" aria-label={`${title}: ${result.bars.map(bar => `${bar.name}, ${bar.count}`).join('; ')}`}>
        <div className="activity-chart-bars" style={{ minWidth: `${Math.max(360, result.bars.length * 56)}px` }}>
          {result.bars.map(bar => <div className="activity-chart-column" key={bar.key} title={`${bar.name}: ${bar.count} ${itemLabel}`}>
            <b>{bar.count}</b><div className="activity-chart-track"><span style={{ height: bar.count ? `${Math.max(4, bar.count / maximum * 100)}%` : '0%' }} /></div><small>{bar.name}</small>
          </div>)}
        </div>
      </div> : <p className="activity-chart-message">No hay {itemLabel} con fecha dentro del periodo elegido.</p>}
  </section>
}
