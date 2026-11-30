'use client'

import { FormEvent, useRef, useState } from 'react'
import { fetchApi } from '../services/api'

type Medicion = { ordenesFinalizadas: number; sinRetrasoDispositivos: number; conRetrasoDispositivos: number; sinClasificar: number; porcentaje: number | null; estado: string }

export default function ControlDispositivos({ idOrden }: { idOrden: number }) {
  const guardando = useRef(false)
  const [ocupado, setOcupado] = useState(false)
  const [mensaje, setMensaje] = useState('')
  const [medicion, setMedicion] = useState<Medicion | null>(null)
  async function registrar(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (guardando.current) return
    guardando.current = true
    setOcupado(true)
    setMensaje('')
    const form = event.currentTarget
    const datos = new FormData(form)
    try {
      await fetchApi(`/historial-ordenes/orden/${idOrden}/control-dispositivos`, {
        method: 'POST',
        body: JSON.stringify({ retrasoFaltaDispositivos: datos.get('retraso') === 'si', detalle: datos.get('detalle') }),
      })
      setMensaje('Control registrado en la auditoría. La orden conserva sus datos de cierre.')
      form.reset()
      setMedicion(null)
    } catch (error) {
      setMensaje(error instanceof Error ? error.message : 'No fue posible registrar el control.')
    } finally {
      guardando.current = false
      setOcupado(false)
    }
  }
  async function consultar(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const datos = new FormData(event.currentTarget)
    setMedicion(null)
    try {
      setMedicion(await fetchApi<Medicion>(`/indicadores/kpi04?desde=${datos.get('desde')}&hasta=${datos.get('hasta')}`))
    } catch (error) {
      setMensaje(error instanceof Error ? error.message : 'No fue posible calcular el indicador.')
    }
  }
  return <section className="subsection">
    <h3>Control de disponibilidad de dispositivos</h3>
    <p className="form-help">Registra el resultado de la instalación y susténtalo con los registros de atención. Una corrección agrega un nuevo evento; el historial conserva los anteriores.</p>
    <form className="form-grid" onSubmit={registrar}>
      <label>¿Hubo retraso por falta de dispositivos?<select name="retraso" required disabled={ocupado} defaultValue=""><option value="" disabled>Seleccionar resultado</option><option value="no">No</option><option value="si">Sí</option></select></label>
      <label>Sustento<textarea name="detalle" required minLength={1} maxLength={500} disabled={ocupado} rows={2}/></label>
      <button className="secondary" disabled={ocupado}>{ocupado ? 'Registrando…' : 'Registrar control'}</button>
    </form>
    {mensaje && <p role="status">{mensaje}</p>}
    <h3>KPI-04 por periodo de finalización</h3>
    <form className="form-grid two" onSubmit={consultar}><label>Desde<input name="desde" type="date" required/></label><label>Hasta<input name="hasta" type="date" required/></label><button className="secondary">Consultar indicador</button></form>
    {medicion && <p role="status">Finalizadas: {medicion.ordenesFinalizadas}. Sin retraso por dispositivos: {medicion.sinRetrasoDispositivos}. Con retraso: {medicion.conRetrasoDispositivos}. Sin clasificar: {medicion.sinClasificar}. {medicion.estado === 'CALCULADO' ? `KPI-04: ${medicion.porcentaje} %.` : medicion.estado === 'SIN_DATOS' ? 'Sin órdenes finalizadas en el periodo.' : 'Completa los controles de todas las órdenes del periodo para calcular el porcentaje.'}</p>}
  </section>
}
