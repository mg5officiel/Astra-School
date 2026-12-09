package ml.astraschool.controller;

import java.util.List;
import ml.astraschool.dto.auth.LoginRequest;
import ml.astraschool.dto.auth.ChangePasswordRequest;
import ml.astraschool.service.PasswordChangeService;
import ml.astraschool.service.LoginAttemptService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import ml.astraschool.dto.auth.LoginResponse;
import ml.astraschool.security.JwtService;
import ml.astraschool.security.SchoolUserDetails;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.authentication.BadCredentialsException;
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
    private final PasswordChangeService passwordChangeService;
    private final LoginAttemptService loginAttempts;

    public AuthController(AuthenticationManager authenticationManager, JwtService jwtService, PasswordChangeService passwordChangeService, LoginAttemptService loginAttempts) {
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.passwordChangeService = passwordChangeService;
        this.loginAttempts = loginAttempts;
    }

    @PostMapping("/change-password")
    public java.util.Map<String, String> changePassword(
            @Valid @RequestBody ChangePasswordRequest request,
            @AuthenticationPrincipal SchoolUserDetails user) {
        passwordChangeService.changePassword(user, request);
        return java.util.Map.of("message", "Mot de passe modifié. Reconnectez-vous avec votre nouveau mot de passe.");
    }

    @PostMapping("/login")
    public LoginResponse login(@Valid @RequestBody LoginRequest request) {
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    new UsernamePasswordAuthenticationToken(request.username(), request.password()));
        } catch (BadCredentialsException ex) {
            loginAttempts.recordFailure(request.username());
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Identifiants invalides ou compte temporairement verrouillé.");
        } catch (AuthenticationException ex) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED,
                    "Identifiants invalides ou compte temporairement verrouillé.");
        }
        if (!(authentication.getPrincipal() instanceof SchoolUserDetails user)) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentification impossible");
        }

        loginAttempts.recordSuccess(user.getId());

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
