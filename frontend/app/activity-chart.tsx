'use client'

import { useMemo, useState } from 'react'

type Grouping = 'dia' | 'semana' | 'mes' | 'anio'
type Preset = 'todo' | '7d' | '30d' | 'anio' | 'personalizado'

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
  const format = new Intl.DateTimeFormat('es-PE', { day: '2-digit', month: 'short', year: 'numeric', timeZone: 'UTC' })
  if (grouping === 'semana') return format.format(date)
  if (grouping === 'mes') return new Intl.DateTimeFormat('es-PE', { month: 'short', year: 'numeric', timeZone: 'UTC' }).format(date)
  return format.format(date)
}

function localDate(date: Date): string {
  return `${date.getFullYear()}-${String(date.getMonth() + 1).padStart(2, '0')}-${String(date.getDate()).padStart(2, '0')}`
}

const periodNames: Record<Grouping, string> = { dia: 'día', semana: 'semana', mes: 'mes', anio: 'año' }

export default function ActivityChart({ title, description, dates, itemLabel }: Props) {
  const [grouping, setGrouping] = useState<Grouping>('mes')
  const [preset, setPreset] = useState<Preset>('todo')
  const [from, setFrom] = useState('')
  const [to, setTo] = useState('')

  const choosePreset = (value: Exclude<Preset, 'personalizado'>) => {
    setPreset(value)
    if (value === 'todo') { setFrom(''); setTo(''); setGrouping('mes'); return }
    const today = new Date()
    const start = new Date(today)
    if (value === '7d') { start.setDate(today.getDate() - 6); setGrouping('dia') }
    if (value === '30d') { start.setDate(today.getDate() - 29); setGrouping('semana') }
    if (value === 'anio') { start.setMonth(0, 1); setGrouping('mes') }
    setFrom(localDate(start))
    setTo(localDate(today))
  }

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
  const activePeriods = result.bars.filter(bar => bar.count > 0).length
  return <section className="panel activity-chart-panel" aria-label={title}>
    <div className="activity-chart-heading"><div><h2>{title}</h2><p>{description}</p></div><div className="activity-chart-summary"><strong>{result.total}</strong><span>{itemLabel}<br />en el periodo</span></div></div>
    <div className="activity-chart-filter-panel">
      <div className="activity-chart-presets" role="group" aria-label="Seleccionar periodo">
        {([['todo', 'Todo'], ['7d', '7 días'], ['30d', '30 días'], ['anio', 'Este año']] as const).map(([value, name]) => <button key={value} type="button" className={preset === value ? 'active' : ''} aria-pressed={preset === value} onClick={() => choosePreset(value)}>{name}</button>)}
      </div>
      <div className="activity-chart-filters">
        <label>Desde<input type="date" value={from} max={to || undefined} onChange={event => { setFrom(event.target.value); setPreset('personalizado') }} /></label>
        <label>Hasta<input type="date" value={to} min={from || undefined} onChange={event => { setTo(event.target.value); setPreset('personalizado') }} /></label>
        <label>Agrupar por<select value={grouping} onChange={event => setGrouping(event.target.value as Grouping)}><option value="dia">Día</option><option value="semana">Semana</option><option value="mes">Mes</option><option value="anio">Año</option></select></label>
      </div>
    </div>
    <div className="activity-chart-legend"><strong>Registros por {periodNames[grouping]}</strong><span>{activePeriods} {activePeriods === 1 ? 'periodo con actividad' : 'periodos con actividad'}</span></div>
    {result.error ? <p className="activity-chart-message" role="alert">{result.error}</p> : result.bars.length ?
      <div className="activity-chart-list" role="list" aria-label={`${title}: ${result.bars.map(bar => `${bar.name}, ${bar.count}`).join('; ')}`}>
        {result.bars.map(bar => <div className="activity-chart-row" role="listitem" key={bar.key} aria-label={`${bar.name}: ${bar.count} ${itemLabel}`}>
          <span className="activity-chart-period">{bar.name}</span>
          <div className="activity-chart-track"><span style={{ width: bar.count ? `${bar.count / maximum * 100}%` : '0%' }} /></div>
          <strong className="activity-chart-count">{bar.count}</strong>
        </div>)}
      </div> : <p className="activity-chart-message">No hay {itemLabel} con fecha en este periodo. Prueba otro rango.</p>}
  </section>
}
