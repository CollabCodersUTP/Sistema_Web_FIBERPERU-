package com.fiberperu.demo.entity;

import jakarta.persistence.*;
import lombok.*;
import java.time.LocalDateTime;

@Entity @Table(name="historial_servicio")
@Getter @Setter @Builder @NoArgsConstructor @AllArgsConstructor
public class HistorialServicio {
    @Id @GeneratedValue(strategy=GenerationType.IDENTITY)
    @Column(name="id_historial_servicio") private Long idHistorialServicio;
    @ManyToOne(fetch=FetchType.LAZY,optional=false)
    @JoinColumn(name="id_solicitud_servicio",nullable=false) private SolicitudServicio solicitud;
    @ManyToOne(fetch=FetchType.LAZY,optional=false)
    @JoinColumn(name="id_usuario",nullable=false) private Usuario usuario;
    @Column(nullable=false,length=40) private String evento;
    @Column(nullable=false,length=500) private String motivo;
    @Column(name="fecha_hora",nullable=false) private LocalDateTime fechaHora;
}
