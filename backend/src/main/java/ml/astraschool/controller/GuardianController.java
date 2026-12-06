package ml.astraschool.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ml.astraschool.dto.students.GuardianLinkUpdateRequest;
import ml.astraschool.dto.students.GuardianRequest;
import ml.astraschool.dto.students.GuardianSummary;
import ml.astraschool.dto.students.GuardianUpdateRequest;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.GuardianService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/students/{studentId}/guardians")
public class GuardianController {
    private final GuardianService service;

    public GuardianController(GuardianService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('STUDENT_READ')")
    public List<GuardianSummary> list(@PathVariable UUID studentId) {
        return service.list(studentId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('STUDENT_UPDATE')")
    public Map<String, UUID> createAndLink(@PathVariable UUID studentId,
            @Valid @RequestBody GuardianRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", service.createAndLink(studentId, request, actor.getId()));
    }

    @PatchMapping("/{guardianId}")
    @PreAuthorize("hasAuthority('STUDENT_UPDATE')")
    public Map<String, String> updateLink(@PathVariable UUID studentId,
            @PathVariable UUID guardianId,
            @Valid @RequestBody GuardianLinkUpdateRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        service.updateLink(studentId, guardianId, request, actor.getId());
        return Map.of("message", "Lien avec le responsable mis à jour.");
    }

    @PutMapping("/{guardianId}/profile")
    @PreAuthorize("hasAuthority('STUDENT_UPDATE')")
    public Map<String, String> updateGuardian(@PathVariable UUID studentId, @PathVariable UUID guardianId,
            @Valid @RequestBody GuardianUpdateRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        service.updateGuardian(studentId, guardianId, request, actor.getId());
        return Map.of("message", "Coordonnées du responsable légal mises à jour.");
    }

    @DeleteMapping("/{guardianId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @PreAuthorize("hasAuthority('STUDENT_UPDATE')")
    public void unlink(@PathVariable UUID studentId, @PathVariable UUID guardianId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        service.unlink(studentId, guardianId, actor.getId());
    }
}
