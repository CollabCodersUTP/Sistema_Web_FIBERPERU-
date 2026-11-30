'use client'

import { FormEvent, useRef, useState } from 'react'
import { fetchApi } from '../services/api'

type Usuario = { idUsuario: number; nombres: string; apellidos: string; correo: string; estado?: boolean }
type Recuperacion = { idRecuperacion: number; administrador: string; referenciaSolicitud: string; motivo: string; estado: string; fechaRestablecimiento: string; fechaIngresoVerificado?: string }

export default function RecuperarAcceso({ usuario }: { usuario: Usuario }) {
  const [open, setOpen] = useState(false)
  const [history, setHistory] = useState<Recuperacion[]>([])
  const [message, setMessage] = useState('')
  const [error, setError] = useState('')
  const [busy, setBusy] = useState(false)
  const sending = useRef(false)
  const endpoint = `/usuarios/${usuario.idUsuario}/recuperaciones-acceso`

  async function cargar() {
    setError('')
    try { setHistory(await fetchApi<Recuperacion[]>(endpoint)) }
    catch (e) { setError(e instanceof Error ? e.message : 'No se pudo consultar el historial.') }
  }
  async function abrir() { setMessage(''); setError(''); setOpen(true); await cargar() }
  async function restablecer(event: FormEvent<HTMLFormElement>) {
    event.preventDefault()
    if (sending.current) return
    const form = event.currentTarget
    const data = new FormData(form)
    const nueva = String(data.get('nuevaContrasena') || '')
    setError(''); setMessage('')
    if (nueva !== data.get('confirmacion')) { setError('Las contraseñas no coinciden.'); return }
    if (new TextEncoder().encode(nueva).length > 72) { setError('La contraseña excede los 72 bytes permitidos.'); return }
    sending.current = true; setBusy(true)
    try {
      await fetchApi(endpoint, { method: 'POST', body: JSON.stringify({
        nuevaContrasena: nueva, referenciaSolicitud: data.get('referenciaSolicitud'),
        motivo: data.get('motivo'), identidadVerificada: data.get('identidadVerificada') === 'on',
      }) })
      form.reset()
      setMessage('Contraseña restablecida. La recuperación se verificará cuando el titular inicie sesión con la nueva contraseña.')
      await cargar()
    } catch (e) { setError(e instanceof Error ? e.message : 'No fue posible restablecer el acceso.') }
    finally { sending.current = false; setBusy(false) }
  }
  const fecha = (value: string) => new Intl.DateTimeFormat('es-PE', { dateStyle: 'short', timeStyle: 'short' }).format(new Date(value))
  return <>
    <button className="secondary mini" onClick={abrir}>Recuperar acceso</button>
    {open && <div className="modal-backdrop" role="presentation"><section className="modal" role="dialog" aria-modal="true" aria-label="Recuperar acceso">
      <header><h2>Recuperar acceso</h2><button aria-label="Cerrar" disabled={busy} onClick={() => setOpen(false)}>×</button></header>
      <p className="form-help">{usuario.nombres} {usuario.apellidos} · {usuario.correo}</p>
      {message && <p role="status" className="notice success">{message}</p>}
      {error && <p role="alert" className="recuperacion-error">{error}</p>}
      {!usuario.estado ? <p className="form-help">La cuenta está inactiva. Verifica la identidad y su autorización antes de activarla desde Personas y accesos.</p> :
        <form className="form-grid subsection" onSubmit={restablecer}>
          <label>Referencia de la solicitud<input name="referenciaSolicitud" required maxLength={100} placeholder="Código del registro de atención" /></label>
          <label>Motivo y verificación realizada<textarea name="motivo" required minLength={10} maxLength={500} rows={3} /></label>
          <label>Nueva contraseña<input name="nuevaContrasena" type="password" required minLength={8} maxLength={72} autoComplete="new-password" /></label>
          <label>Confirmar contraseña<input name="confirmacion" type="password" required minLength={8} maxLength={72} autoComplete="new-password" /></label>
          <label className="recuperacion-confirmacion"><input name="identidadVerificada" type="checkbox" required />He verificado la identidad del titular y autorizo la recuperación.</label>
          <p className="form-help">Las sesiones anteriores dejarán de ser válidas. Entrega la nueva contraseña al titular por el canal acordado.</p>
          <button className="primary" disabled={busy}>{busy ? 'Restableciendo…' : 'Autorizar y restablecer acceso'}</button>
        </form>}
      <section className="subsection"><div className="panel-heading"><h3>Atenciones registradas</h3><button className="secondary mini" disabled={busy} onClick={cargar}>Actualizar</button></div>
        {!history.length && <p className="form-help">No hay recuperaciones registradas para esta cuenta.</p>}
        {history.map(r => <div className="assignment" key={r.idRecuperacion}><div><b>{r.referenciaSolicitud} · {r.estado === 'VERIFICADA' ? 'Ingreso verificado' : r.estado === 'SUSTITUIDA' ? 'Sustituida por otra recuperación' : 'Pendiente del ingreso del titular'}</b><span>{r.motivo}</span><small>Autorizó: {r.administrador} · {fecha(r.fechaRestablecimiento)}</small>{r.fechaIngresoVerificado && <small>Ingreso comprobado: {fecha(r.fechaIngresoVerificado)}</small>}</div></div>)}
      </section>
    </section></div>}
  </>
}
