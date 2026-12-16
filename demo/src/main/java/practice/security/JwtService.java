package practice.security;

import java.util.Date;

import javax.crypto.SecretKey;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Service;

import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.io.Decoders;
import io.jsonwebtoken.security.Keys;

@Service
public class JwtService {

    private final SecretKey signingKey;
    private final long expirationMs;

    public JwtService(@Value("${jwt.secret}") String base64Secret,
            @Value("${jwt.expiration-ms:3600000}") long expirationMs) {
        this.signingKey = Keys.hmacShaKeyFor(Decoders.BASE64.decode(base64Secret));
        this.expirationMs = expirationMs;
    }

    public String generateToken(CustomUserDetails userDetails) {
        Date now = new Date();
        return Jwts.builder().subject(userDetails.getUsername())
        .claim("id", userDetails.getId())
            .claim("organizationId", userDetails.getOrganizationId())
            .claim("role", userDetails.getRole())
            .claim("isVerified", userDetails.isEnabled()).issuedAt(now)
                .expiration(new Date(now.getTime() + expirationMs)).signWith(signingKey).compact();
    }

    public String generateRefreshToken(CustomUserDetails userDetails) {
    Date now = new Date();

    return Jwts.builder()
            .subject(userDetails.getUsername())
            .claim("id", userDetails.getId())
            .claim("organizationId", userDetails.getOrganizationId())
            .claim("type", "refresh")
            .issuedAt(now)
            .expiration(new Date(now.getTime() + 7L * 24 * 60 * 60 * 1000))
            .signWith(signingKey)
            .compact();
}

    public boolean isRefreshTokenValid(String token, UserDetails userDetails) {
        Claims claims = extractAllClaims(token);
        return "refresh".equals(claims.get("type", String.class))
                && claims.getSubject().equals(userDetails.getUsername())
                && claims.getExpiration().after(new Date()) && userDetails.isEnabled();
    }

    public String extractUsername(String token) {
        return extractAllClaims(token).getSubject();
    }

    public boolean isTokenValid(String token, UserDetails userDetails) {
        Claims claims = extractAllClaims(token);
        return claims.getSubject().equals(userDetails.getUsername())
                && claims.getExpiration().after(new Date()) && userDetails.isEnabled();
    }

    public long getExpirationMs() {
        return expirationMs;
    }

    private Claims extractAllClaims(String token) {
        return Jwts.parser().verifyWith(signingKey).build().parseSignedClaims(token).getPayload();
    }
}
