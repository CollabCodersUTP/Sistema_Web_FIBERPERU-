package com.fiberperu.demo.service;

import com.fiberperu.demo.dto.usuario.RecuperarAccesoRequest;
import com.fiberperu.demo.entity.RecuperacionAcceso;
import com.fiberperu.demo.entity.RoleName;
import com.fiberperu.demo.entity.Usuario;
import com.fiberperu.demo.exception.RecursoNoEncontradoException;
import com.fiberperu.demo.repository.RecuperacionAccesoRepository;
import com.fiberperu.demo.repository.UsuarioRepository;
import com.fiberperu.demo.util.HoraPeru;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.util.List;

@Service @RequiredArgsConstructor
@Transactional(readOnly = true)
public class RecuperacionAccesoService {
    private final UsuarioRepository usuarios;
    private final RecuperacionAccesoRepository recuperaciones;
    private final PasswordEncoder passwordEncoder;

    public record Resultado(Long idRecuperacion, Long idUsuario, String correoUsuario,
            String administrador, String referenciaSolicitud, String motivo,
            LocalDateTime fechaRestablecimiento, LocalDateTime fechaIngresoVerificado, String estado) {}

    @Transactional
    public Resultado restablecer(Long idUsuario, RecuperarAccesoRequest request, String correoAdministrador) {
        Usuario administrador = usuarios.findByCorreo(correoAdministrador)
                .orElseThrow(() -> new AccessDeniedException("Administrador no encontrado"));
        if (!Boolean.TRUE.equals(administrador.getEstado())
                || administrador.getRol().getNombre() != RoleName.ROLE_ADMINISTRADOR) {
            throw new AccessDeniedException("Se requiere un administrador activo");
        }
        Usuario usuario = usuarios.buscarParaActualizarCredenciales(idUsuario)
                .orElseThrow(() -> new RecursoNoEncontradoException("Usuario no encontrado"));
        if (usuario.getIdUsuario().equals(administrador.getIdUsuario())) {
            throw new IllegalStateException("La recuperación debe ser atendida por otro administrador");
        }
        if (!Boolean.TRUE.equals(usuario.getEstado())) {
            throw new IllegalStateException("Active la cuenta después de verificar su identidad antes de restablecer el acceso");
        }
        if (!Boolean.TRUE.equals(request.getIdentidadVerificada())) {
            throw new IllegalArgumentException("Debe verificar la identidad del titular");
        }
        String nueva = request.getNuevaContrasena();
        if (nueva == null || nueva.length() < 8 || nueva.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new IllegalArgumentException("La contraseña debe tener al menos 8 caracteres y como máximo 72 bytes UTF-8");
        }
        if (passwordEncoder.matches(nueva, usuario.getContrasenaHash())) {
            throw new IllegalArgumentException("La nueva contraseña debe ser diferente de la anterior");
        }
        if (request.getMotivo() == null || request.getMotivo().trim().length() < 10
                || request.getReferenciaSolicitud() == null || request.getReferenciaSolicitud().isBlank()) {
            throw new IllegalArgumentException("Registre la referencia de la solicitud y el sustento de la recuperación");
        }
        // Un nuevo restablecimiento sustituye al anterior aún sin verificar.
        recuperaciones.findFirstByUsuarioCorreoAndEstadoOrderByIdRecuperacionDesc(
                usuario.getCorreo(), "PENDIENTE_INGRESO").ifPresent(anterior -> anterior.setEstado("SUSTITUIDA"));
        usuario.setContrasenaHash(passwordEncoder.encode(nueva));
        usuario.setVersionCredenciales(usuario.getVersionCredenciales() + 1);
        usuarios.save(usuario);
        RecuperacionAcceso registro = RecuperacionAcceso.builder().usuario(usuario).administrador(administrador)
                .referenciaSolicitud(request.getReferenciaSolicitud().trim()).motivo(request.getMotivo().trim())
                .fechaRestablecimiento(HoraPeru.ahora()).estado("PENDIENTE_INGRESO").build();
        return convertir(recuperaciones.save(registro));
    }

    public List<Resultado> listar(Long idUsuario) {
        return recuperaciones.findByUsuarioIdUsuarioOrderByIdRecuperacionDesc(idUsuario)
                .stream().map(this::convertir).toList();
    }

    @Transactional
    public void confirmarIngreso(String correo) {
        // Solo AuthController invoca este método tras autenticar la contraseña.
        recuperaciones.findFirstByUsuarioCorreoAndEstadoOrderByIdRecuperacionDesc(correo, "PENDIENTE_INGRESO")
                .ifPresent(registro -> {
                    registro.setFechaIngresoVerificado(HoraPeru.ahora());
                    registro.setEstado("VERIFICADA");
                });
    }

    private Resultado convertir(RecuperacionAcceso r) {
        return new Resultado(r.getIdRecuperacion(), r.getUsuario().getIdUsuario(), r.getUsuario().getCorreo(),
                r.getAdministrador().getCorreo(), r.getReferenciaSolicitud(), r.getMotivo(),
                r.getFechaRestablecimiento(), r.getFechaIngresoVerificado(), r.getEstado());
    }
}
