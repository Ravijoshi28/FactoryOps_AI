package practice.controller;

import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import practice.Dto.authRequestDto;
import practice.services.AuthService;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import jakarta.validation.Valid;
import jakarta.servlet.http.HttpServletRequest;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;


@RequestMapping("/api/v1/auth")
@RestController ()
@SecurityRequirements
public class Auth {

    private final AuthService authService;

    public Auth (AuthService authService){
        this.authService=authService;
    }
    
    @PostMapping("/login")
    public ResponseEntity<?> login(@Valid @RequestBody authRequestDto user) {
        return authService.login(user);
    }
    @PostMapping("/refresh")
    public ResponseEntity<?> refresh(HttpServletRequest request) {
        return authService.refresh(request);
    }
    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        return authService.logout();
    }
    
}
