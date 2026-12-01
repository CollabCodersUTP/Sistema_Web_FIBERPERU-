package com.fiberperu.demo;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiberperu.demo.entity.*;
import com.fiberperu.demo.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties={
 "spring.datasource.url=jdbc:h2:mem:servicios;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
 "spring.datasource.driver-class-name=org.h2.Driver","spring.datasource.username=sa",
 "spring.datasource.password=","spring.jpa.hibernate.ddl-auto=create-drop","spring.jpa.show-sql=false"
})
@ActiveProfiles("test") @AutoConfigureMockMvc @Transactional
class SolicitudServicioIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired RolRepository roles;
    @Autowired UsuarioRepository usuarios;
    @Autowired SolicitudServicioRepository servicios;
    @Autowired HistorialServicioRepository historial;
    @Autowired JdbcTemplate jdbc;
    Usuario admin,coordinador,cliente;
    Rol tecnico;
    static final String ADMIN="admin-servicios@fiberperu.test", COORD="coord-servicios@fiberperu.test", CLIENTE="cliente-servicios@fiberperu.test";
    @BeforeEach void preparar(){
        admin=usuario(ADMIN,RoleName.ROLE_ADMINISTRADOR);
        coordinador=usuario(COORD,RoleName.ROLE_COORDINADOR);
        cliente=usuario(CLIENTE,RoleName.ROLE_CLIENTE);
        tecnico=roles.save(Rol.builder().nombre(RoleName.ROLE_TECNICO).estado(true).build());
        usuarios.flush();
        jdbc.update("INSERT INTO coordinador(id_coordinador,id_usuario,cargo,estado) VALUES (9001,?,'Prueba',true)",coordinador.getIdUsuario());
        jdbc.update("INSERT INTO cliente(id_cliente,id_usuario,tipo_documento,numero_documento,direccion,estado) VALUES (9001,?,'DNI','12345678','Prueba',true)",cliente.getIdUsuario());
        for(int i=1;i<=3;i++){
            jdbc.update("INSERT INTO solicitud_instalacion(id_solicitud,id_cliente,codigo_solicitud,tipo_servicio,descripcion_servicio,direccion_instalacion,fecha_solicitud,estado) VALUES (?,9001,?,'Prueba','Prueba','Prueba',CURRENT_TIMESTAMP,'APROBADA')",9000+i,"SOL-TEST-"+i);
            jdbc.update("INSERT INTO orden_trabajo(id_orden,id_solicitud,id_coordinador,codigo_orden,estado,fecha_programada) VALUES (?,?,9001,?,'PROGRAMADA',?)",9000+i,9000+i,"OT-TEST-"+i,i==3?"2026-12-01":"2026-11-29");
        }
    }
    Usuario usuario(String correo,RoleName nombre){
        var rol=roles.save(Rol.builder().nombre(nombre).estado(true).build());
        return usuarios.save(Usuario.builder().rol(rol).nombres("Prueba").apellidos("Servicios").correo(correo).contrasenaHash("hash-ficticio").estado(true).build());
    }
    String reporte() throws Exception {return json.writeValueAsString(Map.of("tipo","SOL-02","detalle","Reporte para comprobar el servicio","desde","2026-11-01","hasta","2026-11-30"));}
    String alta(String correo) throws Exception {return json.writeValueAsString(Map.of("tipo","SOL-03","detalle","Alta de cuenta del piloto de servicios","correoBeneficiario",correo,"rolSolicitado","ROLE_TECNICO"));}
    long crear(String body)throws Exception{
        var response=mvc.perform(post("/servicios").contentType(MediaType.APPLICATION_JSON).content(body)).andExpect(status().isCreated()).andReturn();
        return json.readTree(response.getResponse().getContentAsString()).get("idSolicitudServicio").asLong();
    }
    void decision(long id,boolean aprobar)throws Exception{
        mvc.perform(post("/servicios/"+id+"/decision").contentType(MediaType.APPLICATION_JSON)
            .content(json.writeValueAsString(Map.of("aprobar",aprobar,"motivo","Validación del administrador en ensayo"))))
            .andExpect(status().isOk());
    }
    @Test @WithMockUser(username=ADMIN,roles="ADMINISTRADOR")
    void reporteExigeAprobacionEntregaArchivoYConservaLaCopia()throws Exception{
        long id=crear(reporte());
        mvc.perform(post("/servicios/"+id+"/reporte")).andExpect(status().isConflict());
        decision(id,true);
        var response=mvc.perform(post("/servicios/"+id+"/reporte")).andExpect(status().isOk())
            .andExpect(header().string("Content-Disposition","attachment; filename=\"SOL-02-"+id+".csv\""))
            .andReturn().getResponse();
        String csv=response.getContentAsString(StandardCharsets.UTF_8);
        assertTrue(csv.contains("OT-TEST-1"));assertTrue(csv.contains("OT-TEST-2"));assertFalse(csv.contains("OT-TEST-3"));
        assertEquals("CERRADA",servicios.findById(id).orElseThrow().getEstado());
        assertEquals(3,historial.count());
        jdbc.update("UPDATE orden_trabajo SET codigo_orden='CAMBIADA' WHERE id_orden=9001");
        byte[] repetido=mvc.perform(post("/servicios/"+id+"/reporte")).andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertArrayEquals(response.getContentAsByteArray(),repetido);
        assertEquals(3,historial.count());
    }
    @Test @WithMockUser(username=ADMIN,roles="ADMINISTRADOR")
    void altaNoCierraSinCuentaActivaConElPerfilAprobado()throws Exception{
        long id=crear(alta("alta-nueva@fiberperu.test"));
        mvc.perform(post("/servicios/"+id+"/cerrar-alta")).andExpect(status().isConflict());
        decision(id,true);
        mvc.perform(post("/servicios/"+id+"/cerrar-alta")).andExpect(status().isConflict());
        var nueva=usuarios.saveAndFlush(Usuario.builder().rol(tecnico).nombres("Alta").apellidos("Prueba").correo("alta-nueva@fiberperu.test").contrasenaHash("hash-ficticio").estado(false).build());
        mvc.perform(post("/servicios/"+id+"/cerrar-alta")).andExpect(status().isConflict());
        nueva.setEstado(true);usuarios.saveAndFlush(nueva);
        mvc.perform(post("/servicios/"+id+"/cerrar-alta")).andExpect(status().isOk()).andExpect(jsonPath("$.estado").value("CERRADA"));
        mvc.perform(post("/servicios/"+id+"/cerrar-alta")).andExpect(status().isConflict());
        assertEquals(3,historial.count());
    }
    @Test @WithMockUser(username=CLIENTE,roles="CLIENTE")
    void clienteNoAccedeAAtencionDeServicios()throws Exception{
        mvc.perform(post("/servicios").contentType(MediaType.APPLICATION_JSON).content(reporte())).andExpect(status().isForbidden());
        mvc.perform(post("/servicios").contentType(MediaType.APPLICATION_JSON).content(alta("alta-cliente@fiberperu.test"))).andExpect(status().isForbidden());
        mvc.perform(get("/servicios")).andExpect(status().isForbidden());
        assertEquals(0,servicios.count());
    }
    @Test @WithMockUser(username="tecnico-servicios@fiberperu.test",roles="TECNICO")
    void tecnicoNoAccedeAAtencionDeServicios()throws Exception{
        mvc.perform(get("/servicios")).andExpect(status().isForbidden());
        mvc.perform(post("/servicios").contentType(MediaType.APPLICATION_JSON).content(alta("alta-tecnico@fiberperu.test"))).andExpect(status().isForbidden());
    }
    @Test @WithMockUser(username=COORD,roles="COORDINADOR")
    void coordinadorNoVeSolicitudesDeOtrosNiSuArchivo()throws Exception{
        var ajena=servicios.saveAndFlush(SolicitudServicio.builder().tipo("SOL-02").detalle("Reporte ajeno para prueba").solicitante(admin)
            .estado("APROBADA").desde(java.time.LocalDate.of(2026,11,1)).hasta(java.time.LocalDate.of(2026,11,30)).fechaSolicitud(java.time.LocalDateTime.now()).build());
        mvc.perform(get("/servicios")).andExpect(status().isOk()).andExpect(jsonPath("$.length()").value(0));
        mvc.perform(get("/servicios/"+ajena.getIdSolicitudServicio()+"/historial")).andExpect(status().isForbidden());
        mvc.perform(post("/servicios/"+ajena.getIdSolicitudServicio()+"/reporte")).andExpect(status().isForbidden());
        long propia=crear(reporte());
        mvc.perform(get("/servicios/"+propia+"/historial")).andExpect(status().isOk());
        long altaPropia=crear(alta("alta-coordinacion@fiberperu.test"));
        mvc.perform(get("/servicios/"+altaPropia+"/historial")).andExpect(status().isOk());
    }
    @Test @WithMockUser(username=ADMIN,roles="ADMINISTRADOR")
    void rechazadaNoSeReabreNiEntregaReporte()throws Exception{
        long id=crear(reporte());decision(id,false);
        mvc.perform(post("/servicios/"+id+"/decision").contentType(MediaType.APPLICATION_JSON)
            .content("{\"aprobar\":true,\"motivo\":\"Intento de reapertura de solicitud\"}" )).andExpect(status().isConflict());
        mvc.perform(post("/servicios/"+id+"/reporte")).andExpect(status().isConflict());
        assertEquals("RECHAZADA",servicios.findById(id).orElseThrow().getEstado());assertEquals(2,historial.count());
    }
    @Test @WithMockUser(username=ADMIN,roles="ADMINISTRADOR")
    void rechazaPeriodoInvalidoCuentaExistenteYSustentoVacio()throws Exception{
        mvc.perform(post("/servicios").contentType(MediaType.APPLICATION_JSON)
            .content("{\"tipo\":\"SOL-02\",\"detalle\":\"Periodo invertido del reporte\",\"desde\":\"2026-12-01\",\"hasta\":\"2026-11-01\"}" )).andExpect(status().isBadRequest());
        mvc.perform(post("/servicios").contentType(MediaType.APPLICATION_JSON).content(alta(ADMIN))).andExpect(status().isConflict());
        long id=crear(reporte());
        mvc.perform(post("/servicios/"+id+"/decision").contentType(MediaType.APPLICATION_JSON)
            .content("{\"aprobar\":true,\"motivo\":\" \"}" )).andExpect(status().isBadRequest());
        assertEquals("PENDIENTE_APROBACION",servicios.findById(id).orElseThrow().getEstado());
    }
}
