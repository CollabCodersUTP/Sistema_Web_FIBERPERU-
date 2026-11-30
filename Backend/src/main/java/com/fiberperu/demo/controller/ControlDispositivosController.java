package com.fiberperu.demo.controller;

import com.fiberperu.demo.dto.historial.ControlDispositivosRequest;
import com.fiberperu.demo.dto.historial.HistorialOrdenResponse;
import com.fiberperu.demo.service.ControlDispositivosService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;

@RestController
@RequiredArgsConstructor
@PreAuthorize("hasAnyRole('ADMINISTRADOR', 'COORDINADOR')")
public class ControlDispositivosController {
    private final ControlDispositivosService service;

    @PostMapping("/historial-ordenes/orden/{idOrden}/control-dispositivos")
    public ResponseEntity<HistorialOrdenResponse> registrar(@PathVariable Long idOrden,
            @Valid @RequestBody ControlDispositivosRequest request, Authentication authentication) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.registrar(idOrden, request, authentication.getName()));
    }

    @GetMapping("/indicadores/kpi04")
    public ControlDispositivosService.Medicion medir(
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate desde,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate hasta) {
        return service.medir(desde, hasta);
    }
}
