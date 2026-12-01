package com.fiberperu.demo.service;

import com.fiberperu.demo.dto.solicitud.SolicitudServicioRequest;
import com.fiberperu.demo.entity.*;
import com.fiberperu.demo.exception.RecursoNoEncontradoException;
import com.fiberperu.demo.repository.*;
import com.fiberperu.demo.util.HoraPeru;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service @RequiredArgsConstructor @Transactional(readOnly=true)
public class SolicitudServicioService {
    private final SolicitudServicioRepository solicitudes;
    private final HistorialServicioRepository historial;
    private final UsuarioRepository usuarios;
    private final OrdenTrabajoService ordenes;

    public record Resultado(Long idSolicitudServicio,String codigo,String tipo,String detalle,String estado,
            String solicitante,String aprobador,String correoBeneficiario,String rolSolicitado,
            LocalDate desde,LocalDate hasta,LocalDateTime fechaSolicitud,LocalDateTime fechaAprobacion,
            LocalDateTime fechaCierre,String resultado,String archivoResultado) {}
    public record Evento(Long id,String usuario,String evento,String motivo,LocalDateTime fechaHora) {}
    public record Archivo(String nombre,byte[] contenido) {}

    public List<Resultado> listar(String correo) {
        Usuario actor=actor(correo);
        return (admin(actor)?solicitudes.findAllByOrderByIdSolicitudServicioDesc():
                solicitudes.findBySolicitanteIdUsuarioOrderByIdSolicitudServicioDesc(actor.getIdUsuario()))
                .stream().map(this::convertir).toList();
    }
    public List<Evento> historial(Long id,String correo) {
        ver(id,actor(correo),false);
        return historial.findBySolicitudIdSolicitudServicioOrderByIdHistorialServicioAsc(id).stream()
                .map(h->new Evento(h.getIdHistorialServicio(),h.getUsuario().getCorreo(),h.getEvento(),h.getMotivo(),h.getFechaHora())).toList();
    }
    @Transactional
    public Resultado crear(SolicitudServicioRequest r,String correo) {
        Usuario actor=actor(correo);
        if (!Set.of("SOL-02","SOL-03").contains(r.getTipo())) throw new IllegalArgumentException("Tipo de servicio no permitido");
        if ("SOL-02".equals(r.getTipo())) {
            if (!admin(actor)&&actor.getRol().getNombre()!=RoleName.ROLE_COORDINADOR)
                throw new AccessDeniedException("Los reportes consolidados se solicitan desde Coordinación o Administración");
            if (r.getDesde()==null||r.getHasta()==null||r.getDesde().isAfter(r.getHasta()))
                throw new IllegalArgumentException("Indique un rango de fechas válido");
        } else {
            if (r.getCorreoBeneficiario()==null||r.getCorreoBeneficiario().isBlank()||r.getRolSolicitado()==null)
                throw new IllegalArgumentException("Indique el correo y el perfil predefinido de la nueva cuenta");
            if (usuarios.existsByCorreo(r.getCorreoBeneficiario().trim().toLowerCase(Locale.ROOT)))
                throw new IllegalStateException("La cuenta ya existe; SOL-03 registra altas nuevas");
        }
        SolicitudServicio s=SolicitudServicio.builder().tipo(r.getTipo()).detalle(r.getDetalle().trim())
                .solicitante(actor).estado("PENDIENTE_APROBACION").fechaSolicitud(HoraPeru.ahora())
                .desde("SOL-02".equals(r.getTipo())?r.getDesde():null).hasta("SOL-02".equals(r.getTipo())?r.getHasta():null)
                .correoBeneficiario("SOL-03".equals(r.getTipo())?r.getCorreoBeneficiario().trim().toLowerCase(Locale.ROOT):null)
                .rolSolicitado("SOL-03".equals(r.getTipo())?r.getRolSolicitado():null).build();
        solicitudes.save(s); registrar(s,actor,"REGISTRO",s.getDetalle());return convertir(s);
    }
    @Transactional
    public Resultado decidir(Long id,boolean aprobar,String motivo,String correo) {
        Usuario actor=actor(correo);exigirAdmin(actor);
        SolicitudServicio s=ver(id,actor,true);
        if (!"PENDIENTE_APROBACION".equals(s.getEstado())) throw new IllegalStateException("La solicitud ya fue evaluada");
        validarMotivo(motivo);
        s.setAprobador(actor);s.setFechaAprobacion(HoraPeru.ahora());
        s.setEstado(aprobar?"APROBADA":"RECHAZADA");
        if (!aprobar) {s.setFechaCierre(HoraPeru.ahora());s.setResultado(motivo.trim());}
        registrar(s,actor,aprobar?"APROBACION":"RECHAZO",motivo.trim());return convertir(s);
    }
    @Transactional
    public Archivo atenderReporte(Long id,String correo) {
        Usuario actor=actor(correo);SolicitudServicio s=ver(id,actor,true);
        if (!"SOL-02".equals(s.getTipo())) throw new IllegalStateException("La solicitud no corresponde a un reporte");
        if ("CERRADA".equals(s.getEstado())&&s.getContenidoResultado()!=null)
            return new Archivo(s.getArchivoResultado(),s.getContenidoResultado());
        exigirAprobada(s);
        var datos=ordenes.listarTodas().stream().filter(o->o.getFechaProgramada()!=null
                &&!o.getFechaProgramada().isBefore(s.getDesde())&&!o.getFechaProgramada().isAfter(s.getHasta()))
                .sorted(Comparator.comparing(o->o.getCodigoOrden())).toList();
        StringBuilder csv=new StringBuilder("\uFEFFCódigo,Solicitud,Técnico,Fecha programada,Hora programada,Estado\r\n");
        for (var o:datos) csv.append(String.join(",",celda(o.getCodigoOrden()),celda(o.getCodigoSolicitud()),
                celda(o.getNombreTecnico()),celda(o.getFechaProgramada()),celda(o.getHoraProgramada()),celda(o.getEstado()))).append("\r\n");
        s.setArchivoResultado("SOL-02-"+id+".csv");s.setContenidoResultado(csv.toString().getBytes(StandardCharsets.UTF_8));
        s.setResultado("Reporte entregado: "+datos.size()+" órdenes; fechas "+s.getDesde()+" a "+s.getHasta()+".");
        s.setEstado("CERRADA");s.setFechaCierre(HoraPeru.ahora());registrar(s,actor,"ENTREGA_Y_CIERRE",s.getResultado());
        return new Archivo(s.getArchivoResultado(),s.getContenidoResultado());
    }
    @Transactional
    public Resultado cerrarAlta(Long id,String correo) {
        Usuario actor=actor(correo);exigirAdmin(actor);SolicitudServicio s=ver(id,actor,true);
        if (!"SOL-03".equals(s.getTipo())) throw new IllegalStateException("La solicitud no corresponde a un alta");
        exigirAprobada(s);
        Usuario creado=usuarios.findByCorreo(s.getCorreoBeneficiario())
                .orElseThrow(()->new IllegalStateException("Registre la cuenta aprobada desde Personas y accesos antes de cerrar"));
        if (!Boolean.TRUE.equals(creado.getEstado())||creado.getRol().getNombre()!=s.getRolSolicitado()
                ||creado.getFechaCreacion().isBefore(s.getFechaAprobacion()))
            throw new IllegalStateException("La cuenta debe estar activa, tener el perfil aprobado y haberse creado después de la aprobación");
        s.setEstado("CERRADA");s.setFechaCierre(HoraPeru.ahora());
        s.setResultado("Alta comprobada: "+creado.getCorreo()+"; perfil "+creado.getRol().getNombre()+"; usuario #"+creado.getIdUsuario()+".");
        registrar(s,actor,"VERIFICACION_Y_CIERRE",s.getResultado());return convertir(s);
    }
    private Usuario actor(String correo) {
        Usuario actor=usuarios.findByCorreo(correo).orElseThrow(()->new AccessDeniedException("Usuario no encontrado"));
        if(!Boolean.TRUE.equals(actor.getEstado()))throw new AccessDeniedException("Usuario inactivo");
        if(!admin(actor)&&actor.getRol().getNombre()!=RoleName.ROLE_COORDINADOR)
            throw new AccessDeniedException("La atención de servicios corresponde a Coordinación o Administración");
        return actor;
    }
    private boolean admin(Usuario u){return u.getRol().getNombre()==RoleName.ROLE_ADMINISTRADOR;}
    private void exigirAdmin(Usuario u){if(!admin(u))throw new AccessDeniedException("Solo el administrador puede aprobar o cerrar altas");}
    private SolicitudServicio ver(Long id,Usuario actor,boolean bloqueo) {
        SolicitudServicio s=(bloqueo?solicitudes.buscarParaActualizar(id):solicitudes.findById(id))
                .orElseThrow(()->new RecursoNoEncontradoException("Solicitud de servicio no encontrada"));
        if(!admin(actor)&&!s.getSolicitante().getIdUsuario().equals(actor.getIdUsuario()))
            throw new AccessDeniedException("No tiene acceso a esta solicitud");return s;
    }
    private void exigirAprobada(SolicitudServicio s){if(!"APROBADA".equals(s.getEstado()))throw new IllegalStateException("La solicitud debe estar aprobada y sin cerrar");}
    private void validarMotivo(String motivo){if(motivo==null||motivo.trim().length()<10||motivo.length()>500)throw new IllegalArgumentException("Registre un motivo de 10 a 500 caracteres");}
    private void registrar(SolicitudServicio s,Usuario u,String evento,String motivo){historial.save(HistorialServicio.builder().solicitud(s).usuario(u).evento(evento).motivo(motivo).fechaHora(HoraPeru.ahora()).build());}
    private String celda(Object value){String t=value==null?"":value.toString();String visible=t.stripLeading();if(!visible.isEmpty()&&"=+@-".indexOf(visible.charAt(0))>=0)t="'"+t;return "\""+t.replace("\"","\"\"")+"\"";}
    private Resultado convertir(SolicitudServicio s){return new Resultado(s.getIdSolicitudServicio(),s.getTipo()+"-"+s.getIdSolicitudServicio(),s.getTipo(),s.getDetalle(),s.getEstado(),s.getSolicitante().getCorreo(),s.getAprobador()==null?null:s.getAprobador().getCorreo(),s.getCorreoBeneficiario(),s.getRolSolicitado()==null?null:s.getRolSolicitado().name(),s.getDesde(),s.getHasta(),s.getFechaSolicitud(),s.getFechaAprobacion(),s.getFechaCierre(),s.getResultado(),s.getArchivoResultado());}
}
