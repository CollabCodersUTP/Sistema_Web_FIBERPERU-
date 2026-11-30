'use client'

import { FormEvent, useCallback, useEffect, useRef, useState } from 'react'
import { fetchApi, fetchApiBlob } from '../services/api'

type Servicio = { idSolicitudServicio: number; codigo: string; tipo: string; detalle: string; estado: string; solicitante: string; aprobador?: string; correoBeneficiario?: string; rolSolicitado?: string; desde?: string; hasta?: string; fechaSolicitud: string; fechaAprobacion?: string; fechaCierre?: string; resultado?: string; archivoResultado?: string }
type Evento = { id: number; usuario: string; evento: string; motivo: string; fechaHora: string }
const estado = (value: string) => value.replaceAll('_', ' ')
const fecha = (value: string) => new Intl.DateTimeFormat('es-PE', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(value))

export default function ServiciosView({ admin, puedeReportes }: { admin: boolean; puedeReportes: boolean }) {
  const [items, setItems] = useState<Servicio[]>([])
  const [tipo, setTipo] = useState(puedeReportes ? 'SOL-02' : 'SOL-03')
  const [crear, setCrear] = useState(false)
  const [detail, setDetail] = useState<Servicio | null>(null)
  const [events, setEvents] = useState<Evento[]>([])
  const [error, setError] = useState('')
  const [message, setMessage] = useState('')
  const [busy, setBusy] = useState(false)
  const sending = useRef(false)
  const cargar = useCallback(async () => { setItems(await fetchApi<Servicio[]>('/servicios')) }, [])
  useEffect(() => { cargar().catch(e => setError(e instanceof Error ? e.message : 'No se pudieron consultar las solicitudes.')) }, [cargar])

  async function run(action: () => Promise<void>) {
    if (sending.current) return
    sending.current = true; setBusy(true); setError(''); setMessage('')
    try { await action(); await cargar() }
    catch (e) { setError(e instanceof Error ? e.message : 'No se pudo completar la operación.') }
    finally { sending.current = false; setBusy(false) }
  }
  async function registrar(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    const data = new FormData(event.currentTarget)
    await run(async () => {
      await fetchApi('/servicios', { method: 'POST', body: JSON.stringify({ tipo,
        detalle: data.get('detalle'), desde: tipo === 'SOL-02' ? data.get('desde') : null,
        hasta: tipo === 'SOL-02' ? data.get('hasta') : null,
        correoBeneficiario: tipo === 'SOL-03' ? data.get('correoBeneficiario') : null,
        rolSolicitado: tipo === 'SOL-03' ? data.get('rolSolicitado') : null,
      }) })
      setCrear(false); setMessage('Solicitud registrada. Requiere la evaluación del administrador.')
    })
  }
  async function abrir(item: Servicio) {
    setError(''); setDetail(item); setEvents([])
    try { setEvents(await fetchApi<Evento[]>(`/servicios/${item.idSolicitudServicio}/historial`)) }
    catch (e) { setError(e instanceof Error ? e.message : 'No se pudo consultar el historial.') }
  }
  async function decidir(event: FormEvent<HTMLFormElement>) {
    event.preventDefault(); if (!detail) return
    const data = new FormData(event.currentTarget)
    await run(async () => {
      await fetchApi(`/servicios/${detail.idSolicitudServicio}/decision`, { method: 'POST', body: JSON.stringify({ aprobar: data.get('decision') === 'aprobar', motivo: data.get('motivo') }) })
      setDetail(null); setMessage('Decisión registrada con responsable y fecha.')
    })
  }
  async function descargar(item: Servicio) {
    await run(async () => {
      const blob = await fetchApiBlob(`/servicios/${item.idSolicitudServicio}/reporte`, { method: 'POST' })
      const url = URL.createObjectURL(blob)
      const link = document.createElement('a'); link.href = url; link.download = `SOL-02-${item.idSolicitudServicio}.csv`
      document.body.appendChild(link); link.click(); link.remove(); setTimeout(() => URL.revokeObjectURL(url), 1000)
      setDetail(null); setMessage('Reporte generado y descargado. La atención conserva su aprobación, archivo e historial de cierre.')
    })
  }
  async function cerrarAlta(item: Servicio) {
    await run(async () => {
      await fetchApi(`/servicios/${item.idSolicitudServicio}/cerrar-alta`, { method: 'POST' })
      setDetail(null); setMessage('Alta verificada y solicitud cerrada.')
    })
  }
  return <>
    <div className="page-title"><div><h1>Atención de servicios</h1><p>Solicitudes de reportes y altas de cuentas, con aprobación y seguimiento.</p></div><button className="primary" onClick={() => { setTipo(puedeReportes ? 'SOL-02' : 'SOL-03'); setCrear(true) }}>+ Solicitar servicio</button></div>
    {error && !crear && !detail && <p className="recuperacion-error" role="alert">{error}</p>}
    {message && <p className="notice success" role="status">{message}</p>}
    <section className="panel"><div className="table-wrap"><table><thead><tr>{['Código', 'Solicitud', 'Solicitante', 'Estado', 'Acciones'].map(h => <th key={h}>{h}</th>)}</tr></thead><tbody>
      {items.map(item => <tr key={item.idSolicitudServicio}><td><b>{item.codigo}</b><br /><small>{fecha(item.fechaSolicitud)}</small></td><td>{item.tipo === 'SOL-02' ? `Reporte: ${item.desde} a ${item.hasta}` : `Alta: ${item.correoBeneficiario}`}<br /><small>{item.detalle}</small></td><td>{item.solicitante}</td><td><span className={`status ${item.estado === 'CERRADA' ? 'success' : item.estado === 'APROBADA' ? 'info' : 'neutral'}`}>{estado(item.estado)}</span></td><td><div className="action-row"><button className="secondary mini" disabled={busy} onClick={() => abrir(item)}>Ver atención</button>{item.tipo === 'SOL-02' && ['APROBADA','CERRADA'].includes(item.estado) && <button className="secondary mini" disabled={busy} onClick={() => descargar(item)}>Descargar reporte</button>}</div></td></tr>)}
      {!items.length && <tr><td colSpan={5}><p className="empty">No hay solicitudes de servicio registradas.</p></td></tr>}
    </tbody></table></div></section>
    {crear && <div className="modal-backdrop" role="presentation"><section className="modal" role="dialog" aria-modal="true" aria-label="Solicitar servicio"><header><h2>Solicitar servicio</h2><button aria-label="Cerrar" disabled={busy} onClick={() => setCrear(false)}>×</button></header><form className="form-grid" onSubmit={registrar}>
      {error && <p className="recuperacion-error" role="alert">{error}</p>}
      <label>Servicio<select value={tipo} onChange={e => setTipo(e.target.value)}>{puedeReportes && <option value="SOL-02">SOL-02 · Reporte consolidado</option>}<option value="SOL-03">SOL-03 · Alta de cuenta</option></select></label>
      {tipo === 'SOL-02' ? <><label>Desde<input name="desde" type="date" required /></label><label>Hasta<input name="hasta" type="date" required /></label></> : <><label>Correo de la nueva cuenta<input name="correoBeneficiario" type="email" required maxLength={150} /></label><label>Perfil solicitado<select name="rolSolicitado" required><option value="ROLE_CLIENTE">Cliente</option><option value="ROLE_TECNICO">Técnico</option><option value="ROLE_COORDINADOR">Coordinador</option><option value="ROLE_ADMINISTRADOR">Administrador</option></select></label></>}
      <label>Motivo de la solicitud<textarea name="detalle" required minLength={10} maxLength={500} rows={3} /></label>
      <button className="primary" disabled={busy}>{busy ? 'Registrando…' : 'Enviar para aprobación'}</button>
    </form></section></div>}
    {detail && <div className="modal-backdrop" role="presentation"><section className="modal" role="dialog" aria-modal="true" aria-label="Atención de solicitud"><header><h2>{detail.codigo} · {estado(detail.estado)}</h2><button aria-label="Cerrar" disabled={busy} onClick={() => setDetail(null)}>×</button></header>
      {error && <p className="recuperacion-error" role="alert">{error}</p>}
      <p>{detail.detalle}</p><p className="form-help">Solicitante: {detail.solicitante}<br />Aprobador: {detail.aprobador || 'Por evaluar'}</p>
      {detail.resultado && <p className="notice success">{detail.resultado}</p>}
      {admin && detail.estado === 'PENDIENTE_APROBACION' && <form className="form-grid subsection" onSubmit={decidir}><label>Decisión<select name="decision"><option value="aprobar">Aprobar</option><option value="rechazar">Rechazar</option></select></label><label>Motivo y validación realizada<textarea name="motivo" required minLength={10} maxLength={500} rows={3} /></label><button className="primary" disabled={busy}>Registrar decisión</button></form>}
      {detail.tipo === 'SOL-03' && detail.estado === 'APROBADA' && <section className="subsection"><p className="form-help">Cuenta autorizada: {detail.correoBeneficiario}<br />Perfil: {detail.rolSolicitado?.replace('ROLE_', '')}<br />El administrador debe registrar esta cuenta desde Personas y accesos. El cierre comprobará que se creó después de la aprobación y con el perfil autorizado.</p>{admin && <button className="primary" disabled={busy} onClick={() => cerrarAlta(detail)}>Verificar alta y cerrar</button>}</section>}
      <section className="subsection"><h3>Historial de atención</h3>{events.map(h => <div className="assignment" key={h.id}><div><b>{estado(h.evento)}</b><span>{h.motivo}</span><small>{h.usuario} · {fecha(h.fechaHora)}</small></div></div>)}</section>
    </section></div>}
  </>
}
