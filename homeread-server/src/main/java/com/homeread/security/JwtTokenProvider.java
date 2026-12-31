package com.homeread.security;

import com.homeread.common.enums.UserRole;
import com.homeread.config.HomeReadProperties;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.JwtException;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import jakarta.annotation.PostConstruct;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;

@Component
@RequiredArgsConstructor
public class JwtTokenProvider {

    private static final String CLAIM_UID = "uid";
    private static final String CLAIM_ROLE = "role";
    private static final String CLAIM_TYPE = "typ";
    private static final String TYPE_ACCESS = "access";
    private static final String TYPE_REFRESH = "refresh";

    private final HomeReadProperties properties;
    private SecretKey secretKey;

    @PostConstruct
    public void init() {
        byte[] keyBytes = properties.getJwt().getSecret().getBytes(StandardCharsets.UTF_8);
        if (keyBytes.length < 32) {
            throw new IllegalStateException("homeread.jwt.secret must be at least 32 bytes long");
        }
        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
    }

    public String createAccessToken(Long userId, String username, UserRole role) {
        return createToken(userId, username, role, TYPE_ACCESS, properties.getJwt().getAccessTokenExpireSeconds());
    }

    public String createRefreshToken(Long userId, String username, UserRole role) {
        return createToken(userId, username, role, TYPE_REFRESH, properties.getJwt().getRefreshTokenExpireSeconds());
    }

    private String createToken(Long userId, String username, UserRole role, String type, long expireSeconds) {
        Instant now = Instant.now();
        return Jwts.builder()
                .subject(username)
                .claim(CLAIM_UID, userId)
                .claim(CLAIM_ROLE, role.name())
                .claim(CLAIM_TYPE, type)
                .issuedAt(Date.from(now))
                .expiration(Date.from(now.plusSeconds(expireSeconds)))
                .signWith(secretKey)
                .compact();
    }

    public LoginUser parseAccessToken(String token) {
        return parseToken(token, TYPE_ACCESS);
    }

    public LoginUser parseRefreshToken(String token) {
        return parseToken(token, TYPE_REFRESH);
    }

    private LoginUser parseToken(String token, String expectedType) {
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            String type = claims.get(CLAIM_TYPE, String.class);
            if (!expectedType.equals(type)) {
                return null;
            }
            Number uidNum = claims.get(CLAIM_UID, Number.class);
            if (uidNum == null) {
                return null;
            }
            Long userId = uidNum.longValue();
            String username = claims.getSubject();
            UserRole role = UserRole.valueOf(claims.get(CLAIM_ROLE, String.class));
            return new LoginUser(userId, username, role);
        } catch (JwtException | IllegalArgumentException ex) {
            return null;
        }
    }
}
