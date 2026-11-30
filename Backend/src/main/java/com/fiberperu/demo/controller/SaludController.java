package com.fiberperu.demo.controller;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.dao.DataAccessException;
import org.springframework.http.CacheControl;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
public class SaludController {
    private final JdbcTemplate jdbc;
    private final String instancia;
    public SaludController(JdbcTemplate jdbc,@Value("${WEBSITE_INSTANCE_ID:local}") String instancia){this.jdbc=jdbc;this.instancia=instancia;}

    @GetMapping("/public/salud")
    public ResponseEntity<Map<String,String>> comprobar() {
        boolean disponible;
        try {
            disponible=Boolean.TRUE.equals(jdbc.execute((ConnectionCallback<Boolean>) connection -> {
                try(var statement=connection.createStatement()) {
                    statement.setQueryTimeout(3);
                    try(var result=statement.executeQuery("SELECT 1")){return result.next()&&result.getInt(1)==1;}
                }
            }));
        } catch(DataAccessException e) { disponible=false; }
        return ResponseEntity.status(disponible?200:503).cacheControl(CacheControl.noStore())
                .body(Map.of("estado",disponible?"UP":"DOWN","baseDatos",disponible?"UP":"DOWN","instancia",instancia));
    }
}
