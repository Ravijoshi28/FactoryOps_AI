package practice.services;

import java.util.Map;

import org.springframework.http.ResponseEntity;
import org.springframework.http.ResponseCookie;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.AuthenticationException;
import org.springframework.stereotype.Service;
import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;
import io.jsonwebtoken.JwtException;

import practice.Dto.authRequestDto;
import practice.security.CustomUserDetails;
import practice.security.CustomUserdetailService;
import practice.security.JwtService;

@Service 
public class AuthService {
    
    private final JwtService jwtService;
    private final AuthenticationManager authenticationManager;
    private final CustomUserdetailService userDetailsService;

    public AuthService(JwtService jwtService,
            AuthenticationManager authenticationManager, CustomUserdetailService userDetailsService){
        this.jwtService=jwtService;
        this.authenticationManager=authenticationManager;
        this.userDetailsService=userDetailsService;
    }
    
    public ResponseEntity<?> login(authRequestDto request) { 
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.getEmail(), request.getPassword()));
        } catch (DisabledException exception) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("message", "This account is disabled"));
        } catch (AuthenticationException exception) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                    .body(Map.of("message", "Invalid email or password"));
        }

        CustomUserDetails user = (CustomUserDetails) authentication.getPrincipal();
        String accessToken = jwtService.generateToken(user);
        ResponseCookie accessTokenCookie = accessCookie(accessToken);
        ResponseCookie refreshTokenCookie = refreshCookie(jwtService.generateRefreshToken(user));

        return ResponseEntity.ok()
                .header("Set-Cookie", accessTokenCookie.toString())
                .header("Set-Cookie", refreshTokenCookie.toString())
                .body(Map.of(
                        "accessToken", accessToken,
                        "tokenType", "Bearer",
                        "user", Map.of("id", user.getId(), "email", user.getUsername(), "role", user.getRole(),
                                "organizationId", user.getOrganizationId())));
    }

    public ResponseEntity<?> refresh(HttpServletRequest request) {
        String refreshToken = cookieValue(request, "refresh_token");
        if (refreshToken == null) return unauthorized();
        try {
            String email = jwtService.extractUsername(refreshToken);
            CustomUserDetails user = (CustomUserDetails) userDetailsService.loadUserByUsername(email);
            if (!jwtService.isRefreshTokenValid(refreshToken, user)) return unauthorized();
            String accessToken = jwtService.generateToken(user);
            return ResponseEntity.ok().header("Set-Cookie", accessCookie(accessToken).toString())
                    .header("Set-Cookie", refreshCookie(jwtService.generateRefreshToken(user)).toString())
                    .body(Map.of("accessToken", accessToken, "tokenType", "Bearer",
                            "user", Map.of("id", user.getId(), "email", user.getUsername(), "role", user.getRole(),
                                    "organizationId", user.getOrganizationId())));
        } catch (JwtException | IllegalArgumentException | org.springframework.security.core.userdetails.UsernameNotFoundException ignored) {
            return unauthorized();
        }
    }

    public ResponseEntity<Void> logout() {
        ResponseCookie expiredAccess = ResponseCookie.from("access_token", "").httpOnly(true).sameSite("Lax").path("/").maxAge(0).build();
        ResponseCookie expiredRefresh = ResponseCookie.from("refresh_token", "").httpOnly(true).sameSite("Lax").path("/").maxAge(0).build();
        return ResponseEntity.noContent().header("Set-Cookie", expiredAccess.toString())
                .header("Set-Cookie", expiredRefresh.toString()).build();
    }

    private ResponseCookie accessCookie(String token) {
        return ResponseCookie.from("access_token", token).httpOnly(true).sameSite("Lax").path("/")
                .maxAge(jwtService.getExpirationMs() / 1000).build();
    }

    private ResponseCookie refreshCookie(String token) {
        return ResponseCookie.from("refresh_token", token).httpOnly(true).sameSite("Lax").path("/")
                .maxAge(7L * 24 * 60 * 60).build();
    }

    private String cookieValue(HttpServletRequest request, String name) {
        if (request.getCookies() == null) return null;
        for (Cookie cookie : request.getCookies()) if (name.equals(cookie.getName())) return cookie.getValue();
        return null;
    }

    private ResponseEntity<?> unauthorized() {
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED).body(Map.of("message", "Your session has expired. Please log in again."));
    }
}
