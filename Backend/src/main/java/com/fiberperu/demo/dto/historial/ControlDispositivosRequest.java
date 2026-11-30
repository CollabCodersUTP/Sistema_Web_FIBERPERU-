package com.fiberperu.demo.dto.historial;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class ControlDispositivosRequest {
    @NotNull
    private Boolean retrasoFaltaDispositivos;
    @NotBlank
    @Size(max = 500)
    private String detalle;
}
