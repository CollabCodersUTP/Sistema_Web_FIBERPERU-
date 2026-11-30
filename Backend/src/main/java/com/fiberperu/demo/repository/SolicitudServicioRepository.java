package com.fiberperu.demo.repository;
import com.fiberperu.demo.entity.SolicitudServicio;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.*;
import org.springframework.data.repository.query.Param;
import java.util.List;
import java.util.Optional;
public interface SolicitudServicioRepository extends JpaRepository<SolicitudServicio,Long> {
    List<SolicitudServicio> findAllByOrderByIdSolicitudServicioDesc();
    List<SolicitudServicio> findBySolicitanteIdUsuarioOrderByIdSolicitudServicioDesc(Long id);
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from SolicitudServicio s where s.idSolicitudServicio=:id")
    Optional<SolicitudServicio> buscarParaActualizar(@Param("id") Long id);
}
