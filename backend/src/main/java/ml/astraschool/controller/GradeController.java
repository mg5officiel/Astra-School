package ml.astraschool.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import jakarta.validation.Valid;
import ml.astraschool.dto.pedagogy.GradeEntryRequest;
import ml.astraschool.dto.pedagogy.GradeReviewRequest;
import ml.astraschool.dto.pedagogy.GradeSummary;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.GradeService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pedagogy")
public class GradeController {
    private final GradeService grades;

    public GradeController(GradeService grades) {
        this.grades = grades;
    }

    @GetMapping("/assessments/{assessmentId}/grades")
    @PreAuthorize("hasAuthority('GRADE_READ')")
    public List<GradeSummary> list(
            @PathVariable UUID assessmentId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return grades.listForAssessment(assessmentId, actor.getId(), teacherOnly(actor));
    }

    @PutMapping("/assessments/{assessmentId}/grades/{enrollmentId}")
    @ResponseStatus(HttpStatus.OK)
    @PreAuthorize("hasAuthority('GRADE_ENTRY')")
    public Map<String, UUID> save(
            @PathVariable UUID assessmentId,
            @PathVariable UUID enrollmentId,
            @Valid @RequestBody GradeEntryRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        UUID gradeId = grades.save(assessmentId, enrollmentId, request,
                actor.getId(), teacherOnly(actor));
        return Map.of("id", gradeId);
    }

    @PostMapping("/assessments/{assessmentId}/grades/submit")
    @PreAuthorize("hasAuthority('GRADE_ENTRY')")
    public Map<String, Integer> submit(
            @PathVariable UUID assessmentId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        int count = grades.submit(assessmentId, actor.getId(), teacherOnly(actor));
        return Map.of("submittedCount", count);
    }

    @PatchMapping("/grades/{gradeId}/review")
    @PreAuthorize("hasAuthority('GRADE_REVIEW')")
    public Map<String, String> review(
            @PathVariable UUID gradeId,
            @Valid @RequestBody GradeReviewRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        grades.review(gradeId, request, actor.getId());
        return Map.of("message", "Décision pédagogique enregistrée.");
    }

    private boolean teacherOnly(SchoolUserDetails actor) {
        return actor.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ENSEIGNANT"))
                && actor.getAuthorities().stream().noneMatch(a ->
                a.getAuthority().equals("ROLE_ADMINISTRATEUR")
                        || a.getAuthority().equals("ROLE_PROVISEUR")
                        || a.getAuthority().equals("ROLE_CENSEUR")
                        || a.getAuthority().equals("ROLE_SECRETAIRE"));
    }
}
