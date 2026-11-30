package com.fiberperu.demo.controller;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class SaludControllerTest {
    @Test @SuppressWarnings("unchecked")
    void noDevuelveSaludCorrectaCuandoLaBaseNoResponde() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        when(jdbc.execute(any(ConnectionCallback.class))).thenThrow(new DataAccessResourceFailureException("detalle privado de conexion"));
        var response=new SaludController(jdbc,"instancia-de-prueba").comprobar();
        assertEquals(503,response.getStatusCode().value());
        assertEquals("DOWN",response.getBody().get("baseDatos"));
        assertFalse(response.getBody().toString().contains("detalle privado"));
        assertEquals("no-store",response.getHeaders().getCacheControl());
    }
    @Test @SuppressWarnings("unchecked")
    void identificaLaInstanciaCuandoLaBaseResponde() {
        JdbcTemplate jdbc=mock(JdbcTemplate.class);
        when(jdbc.execute(any(ConnectionCallback.class))).thenReturn(true);
        var response=new SaludController(jdbc,"instancia-de-prueba").comprobar();
        assertEquals(200,response.getStatusCode().value());
        assertEquals("UP",response.getBody().get("baseDatos"));
        assertEquals("instancia-de-prueba",response.getBody().get("instancia"));
    }
}
