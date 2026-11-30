package com.fiberperu.demo;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiberperu.demo.entity.Rol;
import com.fiberperu.demo.entity.RoleName;
import com.fiberperu.demo.entity.Usuario;
import com.fiberperu.demo.repository.RolRepository;
import com.fiberperu.demo.repository.UsuarioRepository;
import com.fiberperu.demo.repository.RecuperacionAccesoRepository;
import com.fiberperu.demo.security.JwtTokenProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:recuperacion;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver", "spring.datasource.username=sa",
        "spring.datasource.password=", "spring.jpa.hibernate.ddl-auto=create-drop"
})
@ActiveProfiles("test") @AutoConfigureMockMvc @Transactional
class RecuperacionAccesoIntegrationTest {
    @Autowired MockMvc mvc;
    @Autowired ObjectMapper json;
    @Autowired UsuarioRepository usuarios;
    @Autowired RolRepository roles;
    @Autowired RecuperacionAccesoRepository recuperaciones;
    @Autowired PasswordEncoder passwords;
    @Autowired JwtTokenProvider tokens;
    @Autowired JdbcTemplate jdbc;
    Usuario admin, titular;
    private static final String ADMIN="admin-recuperacion@fiberperu.test";
    private static final String TITULAR="titular-recuperacion@fiberperu.test";
    private static final String ANTERIOR="Anterior-Prueba-2026";
    private static final String NUEVA="Nueva-Prueba-2026";

    @BeforeEach
    void preparar() {
        var rolAdmin=roles.save(Rol.builder().nombre(RoleName.ROLE_ADMINISTRADOR).estado(true).build());
        var rolTecnico=roles.save(Rol.builder().nombre(RoleName.ROLE_TECNICO).estado(true).build());
        admin=usuarios.save(Usuario.builder().rol(rolAdmin).nombres("Admin").apellidos("Prueba")
                .correo(ADMIN).contrasenaHash(passwords.encode(ANTERIOR)).estado(true).build());
        titular=usuarios.save(Usuario.builder().rol(rolTecnico).nombres("Titular").apellidos("Prueba")
                .correo(TITULAR).contrasenaHash(passwords.encode(ANTERIOR)).estado(true).build());
        usuarios.flush();
        jdbc.update("INSERT INTO tecnico(id_usuario,estado,disponibilidad) VALUES (?,true,true)",titular.getIdUsuario());
    }
    String endpoint() {return "/usuarios/"+titular.getIdUsuario()+"/recuperaciones-acceso";}
    String body(String password, boolean identidad) throws Exception {
        return json.writeValueAsString(Map.of("nuevaContrasena",password,"motivo","Identidad comprobada en prueba controlada",
                "referenciaSolicitud","SOL-04-PRUEBA","identidadVerificada",identidad));
    }
    String login(String correo,String password) throws Exception {
        var result=mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("correo",correo,"password",password))))
                .andExpect(status().isOk()).andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("accessToken").asText();
    }
    @Test @WithMockUser(username=ADMIN,roles="ADMINISTRADOR")
    void persisteHashAuditoriaYDejaPendienteHastaElIngreso() throws Exception {
        mvc.perform(post(endpoint()).contentType(MediaType.APPLICATION_JSON).content(body(NUEVA,true)))
                .andExpect(status().isCreated()).andExpect(jsonPath("$.estado").value("PENDIENTE_INGRESO"))
                .andExpect(jsonPath("$.administrador").value(ADMIN))
                .andExpect(jsonPath("$.nuevaContrasena").doesNotExist())
                .andExpect(jsonPath("$.contrasenaHash").doesNotExist());
        Usuario actualizado=usuarios.findById(titular.getIdUsuario()).orElseThrow();
        assertTrue(passwords.matches(NUEVA,actualizado.getContrasenaHash()));
        assertFalse(passwords.matches(ANTERIOR,actualizado.getContrasenaHash()));
        assertEquals(1L,actualizado.getVersionCredenciales());
        var registro=recuperaciones.findAll().getFirst();
        assertNull(registro.getFechaIngresoVerificado());
        assertEquals("SOL-04-PRUEBA",registro.getReferenciaSolicitud());
        mvc.perform(get(endpoint())).andExpect(status().isOk()).andExpect(jsonPath("$[0].estado").value("PENDIENTE_INGRESO"));
    }
    @Test
    void rechazaClaveAnteriorRevocaJwtYVerificaElIngresoConLaNueva() throws Exception {
        String tokenAnterior=login(TITULAR,ANTERIOR);
        String tokenAdmin=login(ADMIN,ANTERIOR);
        mvc.perform(post(endpoint()).header("Authorization","Bearer "+tokenAdmin)
                .contentType(MediaType.APPLICATION_JSON).content(body(NUEVA,true))).andExpect(status().isCreated());
        assertFalse(tokens.credencialesVigentes(tokenAnterior));
        mvc.perform(get("/ordenes/mis-ordenes").header("Authorization","Bearer "+tokenAnterior))
                .andExpect(status().is4xxClientError());
        mvc.perform(post("/auth/login").contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("correo",TITULAR,"password",ANTERIOR))))
                .andExpect(status().isUnauthorized());
        assertEquals("PENDIENTE_INGRESO",recuperaciones.findAll().getFirst().getEstado());
        String nuevoToken=login(TITULAR,NUEVA);
        assertTrue(tokens.credencialesVigentes(nuevoToken));
        mvc.perform(get("/ordenes/mis-ordenes").header("Authorization","Bearer "+nuevoToken)).andExpect(status().isOk());
        var registro=recuperaciones.findAll().getFirst();
        assertEquals("VERIFICADA",registro.getEstado());
        assertNotNull(registro.getFechaIngresoVerificado());
    }
    @Test @WithMockUser(username=TITULAR,roles="TECNICO")
    void tecnicoNoPuedeRestablecerNiVerAuditoria() throws Exception {
        mvc.perform(post(endpoint()).contentType(MediaType.APPLICATION_JSON).content(body(NUEVA,true)))
                .andExpect(status().isForbidden());
        mvc.perform(get(endpoint())).andExpect(status().isForbidden());
        assertEquals(0,recuperaciones.count());
        assertTrue(passwords.matches(ANTERIOR,titular.getContrasenaHash()));
    }
    @Test @WithMockUser(username=ADMIN,roles="ADMINISTRADOR")
    void exigeIdentidadSustentoYClaveValidaSinCambiarLaCuenta() throws Exception {
        mvc.perform(post(endpoint()).contentType(MediaType.APPLICATION_JSON).content(body(NUEVA,false))).andExpect(status().isBadRequest());
        mvc.perform(post(endpoint()).contentType(MediaType.APPLICATION_JSON).content(body("corta",true))).andExpect(status().isBadRequest());
        mvc.perform(post(endpoint()).contentType(MediaType.APPLICATION_JSON).content(body(ANTERIOR,true))).andExpect(status().isBadRequest());
        mvc.perform(post(endpoint()).contentType(MediaType.APPLICATION_JSON).content(body("ñ".repeat(40),true))).andExpect(status().isBadRequest());
        assertEquals(0,recuperaciones.count());
        assertEquals(0L,titular.getVersionCredenciales());
    }
    @Test @WithMockUser(username=ADMIN,roles="ADMINISTRADOR")
    void noActivaCuentasNiPermiteRestablecerLaPropia() throws Exception {
        titular.setEstado(false);usuarios.saveAndFlush(titular);
        mvc.perform(post(endpoint()).contentType(MediaType.APPLICATION_JSON).content(body(NUEVA,true))).andExpect(status().isConflict());
        mvc.perform(post("/usuarios/"+admin.getIdUsuario()+"/recuperaciones-acceso")
                .contentType(MediaType.APPLICATION_JSON).content(body(NUEVA,true))).andExpect(status().isConflict());
        assertFalse(titular.getEstado());
        assertEquals(0,recuperaciones.count());
    }
    @Test @WithMockUser(username=ADMIN,roles="ADMINISTRADOR")
    void segundoRestablecimientoConservaElHistorialYRevocaLaClaveIntermedia() throws Exception {
        mvc.perform(post(endpoint()).contentType(MediaType.APPLICATION_JSON).content(body(NUEVA,true))).andExpect(status().isCreated());
        mvc.perform(post(endpoint()).contentType(MediaType.APPLICATION_JSON).content(body("Tercera-Prueba-2026",true))).andExpect(status().isCreated());
        var registros=recuperaciones.findByUsuarioIdUsuarioOrderByIdRecuperacionDesc(titular.getIdUsuario());
        assertEquals(2,registros.size());
        assertEquals("PENDIENTE_INGRESO",registros.get(0).getEstado());
        assertEquals("SUSTITUIDA",registros.get(1).getEstado());
        assertEquals(2L,titular.getVersionCredenciales());
        assertFalse(passwords.matches(NUEVA,titular.getContrasenaHash()));
    }
}
