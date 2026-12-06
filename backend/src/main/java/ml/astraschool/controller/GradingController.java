package ml.astraschool.controller;

import java.util.Map;
import java.util.UUID;
import jakarta.validation.Valid;
import ml.astraschool.dto.pedagogy.GradingPolicyRequest;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.GradingService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pedagogy")
public class GradingController {
    private final GradingService grading;

    public GradingController(GradingService grading) {
        this.grading = grading;
    }

    @GetMapping("/grading-policy")
    @PreAuthorize("hasAuthority('GRADING_POLICY_READ')")
    public Map<String, Object> policy(@RequestParam UUID academicYearId) {
        return grading.policy(academicYearId);
    }

    @PutMapping("/grading-policy")
    @PreAuthorize("hasAuthority('GRADING_POLICY_MANAGE')")
    public Map<String, String> savePolicy(
            @Valid @RequestBody GradingPolicyRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        grading.savePolicy(request, actor.getId());
        return Map.of("message", "Règles de calcul enregistrées.");
    }

    @GetMapping("/report-cards/preview")
    @PreAuthorize("hasAuthority('REPORT_CARD_READ') and !hasRole('ENSEIGNANT')")
    public Map<String, Object> preview(
            @RequestParam UUID enrollmentId,
            @RequestParam UUID schoolPeriodId) {
        return grading.preview(enrollmentId, schoolPeriodId);
    }

    @GetMapping("/report-cards/{id}")
    @PreAuthorize("hasAuthority('REPORT_CARD_READ') and !hasRole('ENSEIGNANT')")
    public Map<String, Object> published(@PathVariable UUID id) {
        return grading.getPublished(id);
    }

    @GetMapping("/report-cards/annual/preview")
    @PreAuthorize("hasAuthority('REPORT_CARD_READ') and !hasRole('ENSEIGNANT')")
    public Map<String, Object> annualPreview(@RequestParam UUID enrollmentId) {
        return grading.annualPreview(enrollmentId);
    }

    @PostMapping("/report-cards/annual/publish")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('REPORT_CARD_PUBLISH')")
    public Map<String, UUID> publishAnnual(
            @RequestParam UUID enrollmentId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", grading.publishAnnual(enrollmentId, actor.getId()));
    }

    @GetMapping("/report-cards/annual/{id}")
    @PreAuthorize("hasAuthority('REPORT_CARD_READ') and !hasRole('ENSEIGNANT')")
    public Map<String, Object> annualPublished(@PathVariable UUID id) {
        return grading.getAnnualPublished(id);
    }

    @PostMapping("/report-cards/publish")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('REPORT_CARD_PUBLISH')")
    public Map<String, UUID> publish(
            @RequestParam UUID enrollmentId,
            @RequestParam UUID schoolPeriodId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", grading.publish(enrollmentId, schoolPeriodId, actor.getId()));
    }
}
