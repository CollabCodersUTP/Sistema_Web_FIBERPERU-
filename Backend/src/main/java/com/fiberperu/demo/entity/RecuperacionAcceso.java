package com.fiberperu.demo.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity
@Table(name = "recuperacion_acceso")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class RecuperacionAcceso {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_recuperacion")
    private Long idRecuperacion;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_usuario", nullable = false)
    private Usuario usuario;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "id_administrador", nullable = false)
    private Usuario administrador;

    @Column(name = "referencia_solicitud", nullable = false, length = 100)
    private String referenciaSolicitud;

    @Column(nullable = false, length = 500)
    private String motivo;

    @Column(name = "fecha_restablecimiento", nullable = false)
    private LocalDateTime fechaRestablecimiento;

    @Column(name = "fecha_ingreso_verificado")
    private LocalDateTime fechaIngresoVerificado;

    @Column(nullable = false, length = 30)
    private String estado;
}
