package com.fiberperu.demo.service;

import com.fiberperu.demo.dto.historial.ControlDispositivosRequest;
import com.fiberperu.demo.dto.historial.HistorialOrdenResponse;
import com.fiberperu.demo.entity.HistorialOrden;
import com.fiberperu.demo.entity.OrdenTrabajo;
import com.fiberperu.demo.exception.RecursoNoEncontradoException;
import com.fiberperu.demo.repository.HistorialOrdenRepository;
import com.fiberperu.demo.repository.OrdenTrabajoRepository;
import com.fiberperu.demo.repository.UsuarioRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ControlDispositivosService {
    public static final String SIN_RETRASO = "CONTROL_DISPOSITIVOS_SIN_RETRASO";
    public static final String CON_RETRASO = "RETRASO_FALTA_DISPOSITIVOS";
    private final OrdenTrabajoRepository ordenes;
    private final HistorialOrdenRepository historial;
    private final UsuarioRepository usuarios;
    private final HistorialOrdenService historialService;

    /** Añade un control auditable; conserva intactos los datos de la orden cerrada. */
    @Transactional
    public HistorialOrdenResponse registrar(Long idOrden, ControlDispositivosRequest request, String correo) {
        OrdenTrabajo orden = ordenes.findById(idOrden).orElseThrow(() ->
                new RecursoNoEncontradoException("Orden no encontrada con id: " + idOrden));
        if (!"FINALIZADA".equals(orden.getEstado())) {
            throw new IllegalStateException("El control de dispositivos se registra sobre una orden finalizada");
        }
        String detalle = request.getDetalle() == null ? "" : request.getDetalle().trim();
        if (request.getRetrasoFaltaDispositivos() == null || detalle.isEmpty() || detalle.length() > 500) {
            throw new IllegalArgumentException("Indique si hubo retraso y un sustento de entre 1 y 500 caracteres");
        }
        var usuario = usuarios.findByCorreo(correo).orElseThrow(() ->
                new RecursoNoEncontradoException("Usuario autenticado no encontrado"));
        var evento = historial.save(HistorialOrden.builder().orden(orden).usuario(usuario)
                .tipoEvento(request.getRetrasoFaltaDispositivos() ? CON_RETRASO : SIN_RETRASO)
                .motivo(detalle).build());
        return historialService.convertirAResponse(evento);
    }

    public Medicion medir(LocalDate desde, LocalDate hasta) {
        if (desde == null || hasta == null || hasta.isBefore(desde)) {
            throw new IllegalArgumentException("El periodo debe tener fechas válidas y ordenadas");
        }
        var finalizadas = ordenes.findByEstadoAndFechaFinalizacionGreaterThanEqualAndFechaFinalizacionLessThan(
                "FINALIZADA", desde.atStartOfDay(), hasta.plusDays(1).atStartOfDay());
        int sinRetraso = 0;
        int conRetraso = 0;
        for (var orden : finalizadas) {
            var control = historial.findFirstByOrdenIdOrdenAndTipoEventoInOrderByFechaHoraDescIdHistorialDesc(
                    orden.getIdOrden(), List.of(SIN_RETRASO, CON_RETRASO));
            if (control.isPresent()) {
                if (SIN_RETRASO.equals(control.get().getTipoEvento())) sinRetraso++;
                else conRetraso++;
            }
        }
        int sinClasificar = finalizadas.size() - sinRetraso - conRetraso;
        String estado = finalizadas.isEmpty() ? "SIN_DATOS" : sinClasificar > 0 ? "INCOMPLETO" : "CALCULADO";
        BigDecimal porcentaje = "CALCULADO".equals(estado)
                ? BigDecimal.valueOf(sinRetraso).multiply(BigDecimal.valueOf(100))
                    .divide(BigDecimal.valueOf(finalizadas.size()), 2, RoundingMode.HALF_UP)
                : null;
        return new Medicion(desde, hasta, finalizadas.size(), sinRetraso, conRetraso, sinClasificar, porcentaje, estado);
    }

    public record Medicion(LocalDate desde, LocalDate hasta, int ordenesFinalizadas,
                           int sinRetrasoDispositivos, int conRetrasoDispositivos,
                           int sinClasificar, BigDecimal porcentaje, String estado) {}
}
