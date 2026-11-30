package com.fiberperu.demo.dto.usuario;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class RecuperarAccesoRequest {
    @NotBlank @Size(min = 8, max = 72)
    private String nuevaContrasena;

    @NotBlank @Size(min = 10, max = 500)
    private String motivo;

    @NotBlank @Size(max = 100)
    private String referenciaSolicitud;

    @NotNull @AssertTrue(message = "Debe confirmar la identidad del titular antes de restablecer el acceso")
    private Boolean identidadVerificada;
}
