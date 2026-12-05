package ml.astraschool.controller;

import java.util.List;
import ml.astraschool.dto.auth.LoginRequest;
import ml.astraschool.dto.auth.LoginResponse;
import ml.astraschool.security.JwtService;
import ml.astraschool.security.SchoolUserDetails;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;

    public AuthController(AuthenticationManager authenticationManager, JwtService jwtService) {
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        Authentication authentication = authenticationManager.authenticate(
                new UsernamePasswordAuthenticationToken(request.username(), request.password()));
        if (!(authentication.getPrincipal() instanceof SchoolUserDetails user)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentification impossible");
        }

        List<String> authorities = user.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority).toList();
        List<String> roles = authorities.stream()
                .filter(value -> value.startsWith("ROLE_"))
                .map(value -> value.substring(5)).toList();
        List<String> permissions = authorities.stream()
                .filter(value -> !value.startsWith("ROLE_")).toList();

        return new LoginResponse(jwtService.generateAccessToken(user), "Bearer",
                jwtService.getLifetimeSeconds(), user.getUsername(),
                user.mustChangePassword(), roles, permissions);
    }
}
