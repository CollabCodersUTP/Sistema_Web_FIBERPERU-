package com.fiberperu.demo.controller;
import com.fiberperu.demo.dto.solicitud.SolicitudServicioRequest;
import com.fiberperu.demo.service.SolicitudServicioService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.RequiredArgsConstructor;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController @RequestMapping("/servicios") @RequiredArgsConstructor
public class SolicitudServicioController {
    private final SolicitudServicioService service;
    public record Decision(@NotNull Boolean aprobar,@NotBlank @Size(min=10,max=500) String motivo) {}
    @GetMapping @PreAuthorize("hasAnyRole('ADMINISTRADOR','COORDINADOR')")
    public List<SolicitudServicioService.Resultado> listar(Authentication a){return service.listar(a.getName());}
    @PostMapping @ResponseStatus(HttpStatus.CREATED) @PreAuthorize("hasAnyRole('ADMINISTRADOR','COORDINADOR')")
    public SolicitudServicioService.Resultado crear(@Valid @RequestBody SolicitudServicioRequest r,Authentication a){return service.crear(r,a.getName());}
    @GetMapping("/{id}/historial") @PreAuthorize("hasAnyRole('ADMINISTRADOR','COORDINADOR')")
    public List<SolicitudServicioService.Evento> historial(@PathVariable Long id,Authentication a){return service.historial(id,a.getName());}
    @PostMapping("/{id}/decision") @PreAuthorize("hasRole('ADMINISTRADOR')")
    public SolicitudServicioService.Resultado decidir(@PathVariable Long id,@Valid @RequestBody Decision r,Authentication a){return service.decidir(id,r.aprobar(),r.motivo(),a.getName());}
    @PostMapping("/{id}/reporte") @PreAuthorize("hasAnyRole('ADMINISTRADOR','COORDINADOR')")
    public ResponseEntity<byte[]> reporte(@PathVariable Long id,Authentication a){
        var file=service.atenderReporte(id,a.getName());
        return ResponseEntity.ok().contentType(MediaType.parseMediaType("text/csv;charset=UTF-8"))
                .header(HttpHeaders.CONTENT_DISPOSITION,ContentDisposition.attachment().filename(file.nombre()).build().toString())
                .header(HttpHeaders.CACHE_CONTROL,"no-store").body(file.contenido());
    }
    @PostMapping("/{id}/cerrar-alta") @PreAuthorize("hasRole('ADMINISTRADOR')")
    public SolicitudServicioService.Resultado cerrarAlta(@PathVariable Long id,Authentication a){return service.cerrarAlta(id,a.getName());}
}
