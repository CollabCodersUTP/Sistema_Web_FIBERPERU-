package com.fiberperu.demo.repository;
import com.fiberperu.demo.entity.HistorialServicio;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
public interface HistorialServicioRepository extends JpaRepository<HistorialServicio,Long> {
    List<HistorialServicio> findBySolicitudIdSolicitudServicioOrderByIdHistorialServicioAsc(Long id);
}
