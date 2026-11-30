package com.fiberperu.demo.entity;

import com.fiberperu.demo.util.HoraPeru;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "usuario")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Usuario {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "id_usuario")
    private Long idUsuario;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "id_rol", nullable = false)
    private Rol rol;

    @Column(name = "nombres", nullable = false, length = 100)
    private String nombres;

    @Column(name = "apellidos", nullable = false, length = 100)
    private String apellidos;

    @Column(name = "correo", nullable = false, unique = true, length = 150)
    private String correo;

    @Column(name = "contrasena_hash", nullable = false, length = 255)
    private String contrasenaHash;

    @Builder.Default
    @Column(name = "version_credenciales", nullable = false, columnDefinition = "bigint default 0")
    private Long versionCredenciales = 0L;

    @Column(name = "telefono", length = 20)
    private String telefono;

    @Builder.Default
    @Column(name = "estado", nullable = false)
    private Boolean estado = true;

    @Column(
            name = "fecha_creacion",
            nullable = false,
            updatable = false
    )
    private LocalDateTime fechaCreacion;

    @PrePersist
    protected void antesDeCrear() {
        if (fechaCreacion == null) {
            fechaCreacion = HoraPeru.ahora();
        }

        if (estado == null) {
            estado = true;
        }
    }
}
