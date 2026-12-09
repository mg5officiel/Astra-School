package ml.astraschool.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import ml.astraschool.dto.admin.AssignRolesRequest;
import ml.astraschool.dto.admin.CreateUserRequest;
import ml.astraschool.dto.admin.UpdateUserRequest;
import ml.astraschool.dto.admin.UserSummary;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.UserAdministrationService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/admin")
public class UserAdministrationController {
    private final UserAdministrationService users;

    public UserAdministrationController(UserAdministrationService users) {
        this.users = users;
    }

    @GetMapping("/users")
    @PreAuthorize("hasAuthority('USER_READ')")
    public List<UserSummary> listUsers() {
        return users.listUsers();
    }

    @PostMapping("/users")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('USER_CREATE')")
    public Map<String, UUID> createUser(@Valid @RequestBody CreateUserRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", users.createUser(request, actor.getId()));
    }

    @PatchMapping("/users/{id}")
    @PreAuthorize("hasAuthority('USER_UPDATE')")
    public Map<String, String> updateUser(@PathVariable UUID id,
            @Valid @RequestBody UpdateUserRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        users.updateUser(id, request, actor.getId());
        return Map.of("message", "Utilisateur mis à jour.");
    }

    @PostMapping("/users/{id}/disable")
    @PreAuthorize("hasAuthority('USER_DISABLE')")
    public Map<String, String> disableUser(@PathVariable UUID id,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        users.disableUser(id, actor.getId());
        return Map.of("message", "Utilisateur désactivé.");
    }

    @PostMapping("/users/{id}/enable")
    @PreAuthorize("hasAuthority('USER_UPDATE')")
    public Map<String, String> enableUser(@PathVariable UUID id,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        users.enableUser(id, actor.getId());
        return Map.of("message", "Utilisateur réactivé.");
    }

    @PutMapping("/users/{id}/roles")
    @PreAuthorize("hasAuthority('ROLE_ASSIGN')")
    public Map<String, String> assignRoles(@PathVariable UUID id,
            @Valid @RequestBody AssignRolesRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        users.assignRoles(id, request, actor.getId());
        return Map.of("message", "Rôles mis à jour.");
    }

    @GetMapping("/roles")
    @PreAuthorize("hasAuthority('USER_READ')")
    public List<UserAdministrationService.RoleSummary> listRoles() {
        return users.listRoles();
    }
}
