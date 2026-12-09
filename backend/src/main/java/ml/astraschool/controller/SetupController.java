package ml.astraschool.controller;

import java.util.Map;
import ml.astraschool.dto.admin.BootstrapAdminRequest;
import ml.astraschool.service.BootstrapAdminService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/setup")
public class SetupController {
    private final BootstrapAdminService bootstrap;

    public SetupController(BootstrapAdminService bootstrap) {
        this.bootstrap = bootstrap;
    }

    @PostMapping("/first-admin")
    public Map<String, Object> createFirstAdmin(
            @RequestHeader(value = "X-Setup-Token", required = false) String token,
            @Valid @RequestBody BootstrapAdminRequest request) {
        return Map.of("id", bootstrap.createFirstAdministrator(token, request),
                "message", "Compte administrateur initial créé. Conservez vos identifiants en lieu sûr.");
    }
}
