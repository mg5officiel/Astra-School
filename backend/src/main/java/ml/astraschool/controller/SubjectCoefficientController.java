package ml.astraschool.controller;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import jakarta.validation.Valid;
import ml.astraschool.dto.pedagogy.SubjectCoefficientRequest;
import ml.astraschool.dto.pedagogy.SubjectCoefficientSummary;
import ml.astraschool.dto.pedagogy.SubjectCoefficientValueRequest;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.SubjectCoefficientService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pedagogy/subject-coefficients")
public class SubjectCoefficientController {
    private final SubjectCoefficientService coefficients;

    public SubjectCoefficientController(SubjectCoefficientService coefficients) {
        this.coefficients = coefficients;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('SUBJECT_COEFFICIENT_READ')")
    public List<SubjectCoefficientSummary> list(
            @RequestParam UUID academicYearId,
            @RequestParam(required = false) UUID schoolClassId,
            @RequestParam(required = false) UUID subjectId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        boolean teacherOnly = actor.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ENSEIGNANT"))
                && actor.getAuthorities().stream().noneMatch(a ->
                a.getAuthority().equals("ROLE_ADMINISTRATEUR")
                        || a.getAuthority().equals("ROLE_PROVISEUR")
                        || a.getAuthority().equals("ROLE_CENSEUR"));
        return coefficients.list(academicYearId, schoolClassId, subjectId,
                teacherOnly ? actor.getId() : null);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SUBJECT_COEFFICIENT_MANAGE')")
    public Map<String, UUID> create(
            @Valid @RequestBody SubjectCoefficientRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", coefficients.create(request, actor.getId()));
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('SUBJECT_COEFFICIENT_MANAGE')")
    public Map<String, String> update(
            @PathVariable UUID id,
            @Valid @RequestBody SubjectCoefficientValueRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        coefficients.update(id, request.coefficient(), actor.getId());
        return Map.of("message", "Coefficient mis à jour.");
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize("hasAuthority('SUBJECT_COEFFICIENT_MANAGE')")
    public Map<String, String> deactivate(
            @PathVariable UUID id,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        coefficients.deactivate(id, actor.getId());
        return Map.of("message", "Coefficient désactivé.");
    }
}
