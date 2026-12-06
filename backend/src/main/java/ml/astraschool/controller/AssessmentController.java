package ml.astraschool.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import jakarta.validation.Valid;
import ml.astraschool.dto.pedagogy.AssessmentRequest;
import ml.astraschool.dto.pedagogy.AssessmentStatusRequest;
import ml.astraschool.dto.pedagogy.AssessmentSummary;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.AssessmentService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pedagogy/assessments")
public class AssessmentController {
    private final AssessmentService assessments;

    public AssessmentController(AssessmentService assessments) {
        this.assessments = assessments;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ASSESSMENT_READ')")
    public List<AssessmentSummary> list(
            @RequestParam UUID academicYearId,
            @RequestParam(required = false) UUID schoolClassId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        boolean teacherOnly = actor.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ENSEIGNANT"))
                && actor.getAuthorities().stream().noneMatch(a ->
                a.getAuthority().equals("ROLE_ADMINISTRATEUR")
                        || a.getAuthority().equals("ROLE_PROVISEUR")
                        || a.getAuthority().equals("ROLE_CENSEUR"));
        return assessments.list(academicYearId, schoolClassId,
                teacherOnly ? actor.getId() : null);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ASSESSMENT_MANAGE')")
    public Map<String, UUID> create(
            @Valid @RequestBody AssessmentRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", assessments.create(request, actor.getId()));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('ASSESSMENT_MANAGE')")
    public Map<String, String> changeStatus(
            @PathVariable UUID id,
            @Valid @RequestBody AssessmentStatusRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        assessments.changeStatus(id, request.status(), actor.getId());
        return Map.of("message", "Statut de l'évaluation mis à jour.");
    }
}
