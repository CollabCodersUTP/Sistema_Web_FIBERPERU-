package com.fiberperu.demo.dto.solicitud;
import com.fiberperu.demo.entity.RoleName;
import jakarta.validation.constraints.*;
import lombok.Data;
import java.time.LocalDate;
@Data
public class SolicitudServicioRequest {
    @NotBlank @Pattern(regexp="SOL-02|SOL-03") private String tipo;
    @NotBlank @Size(min=10,max=500) private String detalle;
    @Email @Size(max=150) private String correoBeneficiario;
    private RoleName rolSolicitado;
    private LocalDate desde;
    private LocalDate hasta;
}
