package com.fiberperu.demo.security;

import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;
import com.fiberperu.demo.repository.UsuarioRepository;
import lombok.RequiredArgsConstructor;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.Date;

@Component
@RequiredArgsConstructor
public class JwtTokenProvider {

    private final UsuarioRepository usuarioRepository;

    @Value("${jwt.secret}")
    private String jwtSecret;

    @Value("${jwt.expiration-ms}")
    private long jwtExpirationMs;

    private SecretKey getSigningKey() {
        return Keys.hmacShaKeyFor(
                jwtSecret.getBytes(StandardCharsets.UTF_8)
        );
    }

    public String generateToken(Authentication authentication) {
        Date fechaActual = new Date();
        Date fechaExpiracion =
                new Date(fechaActual.getTime() + jwtExpirationMs);

        return Jwts.builder()
                .subject(authentication.getName())
                .claim("versionCredenciales", usuarioRepository.findByCorreo(authentication.getName())
                        .orElseThrow(() -> new IllegalStateException("Usuario no encontrado"))
                        .getVersionCredenciales())
                .issuedAt(fechaActual)
                .expiration(fechaExpiracion)
                .signWith(getSigningKey())
                .compact();
    }

    public String getCorreoFromJwt(String token) {
        return Jwts.parser()
                .verifyWith(getSigningKey())
                .build()
                .parseSignedClaims(token)
                .getPayload()
                .getSubject();
    }

    public boolean validateToken(String token) {
        try {
            Jwts.parser()
                    .verifyWith(getSigningKey())
                    .build()
                    .parseSignedClaims(token);

            return true;
        } catch (JwtException | IllegalArgumentException exception) {
            return false;
        }
    }

    public boolean credencialesVigentes(String token) {
        try {
            var claims = Jwts.parser().verifyWith(getSigningKey()).build().parseSignedClaims(token).getPayload();
            Number version = claims.get("versionCredenciales", Number.class);
            long versionToken = version == null ? 0L : version.longValue();
            return usuarioRepository.findByCorreo(claims.getSubject())
                    .filter(u -> Boolean.TRUE.equals(u.getEstado()))
                    .map(u -> u.getVersionCredenciales() == versionToken).orElse(false);
        } catch (JwtException | IllegalArgumentException exception) {
            return false;
        }
    }
}
