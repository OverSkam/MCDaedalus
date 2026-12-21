package overskam.projectM.util;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.MalformedJwtException;
import io.jsonwebtoken.security.Keys;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import javax.crypto.SecretKey;
import java.time.Duration;
import java.util.Base64;
import java.util.Date;
import java.util.UUID;

@Component
public class JwtUtil {
    private final SecretKey secretKey;
    private final Duration accessTtl;
    
    public JwtUtil(@Value("${app.jwt.secret}") String secret, @Value("${app.jwt.access-ttl}") Duration accessTtl) {
        byte[] keyBytes = Base64.getUrlDecoder().decode(secret);
        this.secretKey = Keys.hmacShaKeyFor(keyBytes);
        this.accessTtl = accessTtl;
    }
    
    public String generateToken(String username, UUID userId, long version) {
        return Jwts.builder()
                .subject(username)
                .claim("uid", userId)
                .claim("ver", version)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + accessTtl.toMillis()))
                .signWith(secretKey)
                .compact();
    }

    /**
     * Verifies the signature and the expiry, then returns what the token says about its owner.
     */
    public TokenClaims parse(String token) {
        Claims claims = Jwts.parser()
                .verifyWith(secretKey)
                .build()
                .parseSignedClaims(token)
                .getPayload();
        
        Object userId = claims.get("uid");
        Object version = claims.get("ver");
        if (claims.getSubject() == null || userId == null || version == null)
            throw new MalformedJwtException("Token is missing required claims");
        
        return new TokenClaims(
                claims.getSubject(),
                UUID.fromString(userId.toString()),
                ((Number) version).longValue());
    }
    
    public record TokenClaims(String email, UUID userId, long version) {
    }
}
