package com.fiberperu.demo.controller;

import com.fiberperu.demo.dto.usuario.RecuperarAccesoRequest;
import com.fiberperu.demo.service.RecuperacionAccesoService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import java.util.List;

@RestController @RequiredArgsConstructor
@RequestMapping("/usuarios/{idUsuario}/recuperaciones-acceso")
@PreAuthorize("hasRole('ADMINISTRADOR')")
public class RecuperacionAccesoController {
    private final RecuperacionAccesoService service;

    @PostMapping @ResponseStatus(HttpStatus.CREATED)
    public RecuperacionAccesoService.Resultado restablecer(@PathVariable Long idUsuario,
            @Valid @RequestBody RecuperarAccesoRequest request, Authentication authentication) {
        return service.restablecer(idUsuario, request, authentication.getName());
    }

    @GetMapping
    public List<RecuperacionAccesoService.Resultado> listar(@PathVariable Long idUsuario) {
        return service.listar(idUsuario);
    }
}
