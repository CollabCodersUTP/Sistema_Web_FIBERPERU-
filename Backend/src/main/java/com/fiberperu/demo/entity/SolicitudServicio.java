package com.fiberperu.demo.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDate;
import java.time.LocalDateTime;

@Entity @Table(name="solicitud_servicio")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class SolicitudServicio {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    @Column(name="id_solicitud_servicio") private Long idSolicitudServicio;
    @Column(nullable=false,length=10) private String tipo;
    @Column(nullable=false,length=500) private String detalle;
    @ManyToOne(fetch=FetchType.LAZY,optional=false)
    @JoinColumn(name="id_solicitante",nullable=false) private Usuario solicitante;
    @ManyToOne(fetch=FetchType.LAZY)
    @JoinColumn(name="id_aprobador") private Usuario aprobador;
    @Column(nullable=false,length=30) private String estado;
    @Column(name="correo_beneficiario",length=150) private String correoBeneficiario;
    @Enumerated(EnumType.STRING)
    @Column(name="rol_solicitado",length=50) private RoleName rolSolicitado;
    private LocalDate desde;
    private LocalDate hasta;
    @Column(name="fecha_solicitud",nullable=false) private LocalDateTime fechaSolicitud;
    @Column(name="fecha_aprobacion") private LocalDateTime fechaAprobacion;
    @Column(name="fecha_cierre") private LocalDateTime fechaCierre;
    @Column(length=500) private String resultado;
    @Column(name="archivo_resultado",length=100) private String archivoResultado;
    @Column(name="contenido_resultado") private byte[] contenidoResultado;
}
