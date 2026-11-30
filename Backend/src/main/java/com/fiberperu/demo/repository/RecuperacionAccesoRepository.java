package com.fiberperu.demo.repository;

import com.fiberperu.demo.entity.RecuperacionAcceso;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;

public interface RecuperacionAccesoRepository extends JpaRepository<RecuperacionAcceso, Long> {
    List<RecuperacionAcceso> findByUsuarioIdUsuarioOrderByIdRecuperacionDesc(Long idUsuario);
    Optional<RecuperacionAcceso> findFirstByUsuarioCorreoAndEstadoOrderByIdRecuperacionDesc(String correo, String estado);
}
