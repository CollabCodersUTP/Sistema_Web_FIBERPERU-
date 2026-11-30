package com.fiberperu.demo;

import com.fiberperu.demo.dto.historial.ControlDispositivosRequest;
import com.fiberperu.demo.service.ControlDispositivosService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:kpi04;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa",
        "spring.datasource.password=", "spring.jpa.hibernate.ddl-auto=create-drop"
})
@ActiveProfiles("test")
@AutoConfigureMockMvc
@Transactional
class ControlDispositivosIntegrationTest {
    @Autowired JdbcTemplate jdbc;
    @Autowired ControlDispositivosService service;
    @Autowired MockMvc mvc;
    private final LocalDate desde = LocalDate.of(2026, 11, 23);
    private final LocalDate hasta = LocalDate.of(2026, 11, 29);

    @BeforeEach
    void datosFicticiosDelPiloto() {
        jdbc.update("INSERT INTO rol(id_rol,nombre,estado) VALUES (9001,'ROLE_ADMINISTRADOR',true)");
        jdbc.update("INSERT INTO usuario(id_usuario,id_rol,nombres,apellidos,correo,contrasena_hash,estado,fecha_creacion) VALUES (9001,9001,'Piloto','Académico','piloto@fiberperu.test','hash-de-prueba',true,CURRENT_TIMESTAMP)");
        jdbc.update("INSERT INTO cliente(id_cliente,id_usuario,tipo_documento,numero_documento,direccion,estado) VALUES (9001,9001,'DNI','PILOTO-01','Entorno de prueba',true)");
        jdbc.update("INSERT INTO coordinador(id_coordinador,id_usuario,cargo,estado) VALUES (9001,9001,'Piloto',true)");
        for (int i = 1; i <= 3; i++) {
            jdbc.update("INSERT INTO solicitud_instalacion(id_solicitud,id_cliente,codigo_solicitud,tipo_servicio,descripcion_servicio,direccion_instalacion,fecha_solicitud,estado) VALUES (?,9001,?,'PILOTO','Datos ficticios','Prueba',CURRENT_TIMESTAMP,'APROBADA')", 9000+i, "PILOTO-SOL-"+i);
            jdbc.update("INSERT INTO orden_trabajo(id_orden,id_solicitud,id_coordinador,codigo_orden,estado,fecha_finalizacion) VALUES (?,?,9001,?,?,?)", 9000+i,9000+i,"PILOTO-OT-"+i,i==3?"EN_PROCESO":"FINALIZADA",i==3?null:"2026-11-24 10:00:00");
        }
    }

    private void registrar(long id, boolean retraso) {
        var request = new ControlDispositivosRequest();
        request.setRetrasoFaltaDispositivos(retraso);
        request.setDetalle("Control ficticio del piloto académico");
        service.registrar(id, request, "piloto@fiberperu.test");
    }

    @Test
    void calculaDesdeEventosPersistidosYConservaElCierre() {
        registrar(9001L, false);
        registrar(9002L, true);
        var resultado = service.medir(desde, hasta);
        assertEquals(2, resultado.ordenesFinalizadas());
        assertEquals(1, resultado.sinRetrasoDispositivos());
        assertEquals(1, resultado.conRetrasoDispositivos());
        assertEquals(new BigDecimal("50.00"), resultado.porcentaje());
        assertEquals("CALCULADO", resultado.estado());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM historial_orden WHERE tipo_evento IN ('CONTROL_DISPOSITIVOS_SIN_RETRASO','RETRASO_FALTA_DISPOSITIVOS')", Integer.class));
        assertEquals("FINALIZADA", jdbc.queryForObject("SELECT estado FROM orden_trabajo WHERE id_orden=9001",String.class));
        System.out.println("PILOTO KPI-04 (H2, datos ficticios): finalizadas=2; sin retraso=1; con retraso=1; sin clasificar=0; porcentaje=50.00");
    }

    @Test
    void noPresumeAusenciaDeRetrasoCuandoFaltaControl() {
        registrar(9001L, false);
        var resultado = service.medir(desde, hasta);
        assertEquals("INCOMPLETO", resultado.estado());
        assertEquals(1, resultado.sinClasificar());
        assertNull(resultado.porcentaje());
    }

    @Test
    void sinOrdenesNoDevuelveCienNiCeroPorCiento() {
        var resultado = service.medir(LocalDate.of(2025,1,1), LocalDate.of(2025,1,7));
        assertEquals("SIN_DATOS", resultado.estado());
        assertNull(resultado.porcentaje());
    }

    @Test
    void correccionConservaHistorialYUsaElUltimoControl() {
        registrar(9001L, true);
        registrar(9001L, false);
        registrar(9002L, false);
        var resultado = service.medir(desde, hasta);
        assertEquals(new BigDecimal("100.00"), resultado.porcentaje());
        assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM historial_orden WHERE id_orden=9001", Integer.class));
    }

    @Test
    void rechazaOrdenAbiertaSustentoVacioYPeriodoInvertido() {
        assertThrows(IllegalStateException.class, () -> registrar(9003L, false));
        var request = new ControlDispositivosRequest();
        request.setRetrasoFaltaDispositivos(false);
        request.setDetalle("   ");
        assertThrows(IllegalArgumentException.class, () -> service.registrar(9001L, request, "piloto@fiberperu.test"));
        assertThrows(IllegalArgumentException.class, () -> service.medir(hasta, desde));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM historial_orden",Integer.class));
    }

    @Test
    @WithMockUser(username = "piloto@fiberperu.test", roles = "ADMINISTRADOR")
    void administradorPuedeRegistrarYMedirPorLaApi() throws Exception {
        mvc.perform(post("/historial-ordenes/orden/9001/control-dispositivos").contentType("application/json")
                .content("{\"retrasoFaltaDispositivos\":false,\"detalle\":\"Control académico\"}"))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.tipoEvento").value("CONTROL_DISPOSITIVOS_SIN_RETRASO"));
        mvc.perform(get("/indicadores/kpi04").param("desde",desde.toString()).param("hasta",hasta.toString()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("INCOMPLETO"));
    }

    @Test
    @WithMockUser(roles = "CLIENTE")
    void clienteNoPuedeRegistrarNiConsultarElIndicador() throws Exception {
        mvc.perform(post("/historial-ordenes/orden/9001/control-dispositivos").contentType("application/json")
                .content("{\"retrasoFaltaDispositivos\":false,\"detalle\":\"Prueba\"}"))
                .andExpect(status().isForbidden());
        mvc.perform(get("/indicadores/kpi04").param("desde",desde.toString()).param("hasta",hasta.toString()))
                .andExpect(status().isForbidden());
    }
}
