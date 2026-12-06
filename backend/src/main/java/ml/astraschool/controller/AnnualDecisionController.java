package ml.astraschool.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ml.astraschool.dto.pedagogy.AnnualDecisionPolicyRequest;
import ml.astraschool.dto.pedagogy.AnnualDecisionProposalRequest;
import ml.astraschool.dto.pedagogy.AnnualDecisionReviewRequest;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.AnnualDecisionService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pedagogy")
public class AnnualDecisionController {
    private final AnnualDecisionService decisions;

    public AnnualDecisionController(AnnualDecisionService decisions) {
        this.decisions = decisions;
    }

    @GetMapping("/annual-results")
    @PreAuthorize("hasAuthority('ANNUAL_RESULT_READ')")
    public List<Map<String, Object>> ranking(
            @RequestParam UUID academicYearId,
            @RequestParam UUID schoolClassId) {
        return decisions.ranking(academicYearId, schoolClassId);
    }

    @GetMapping("/annual-decision-policy")
    @PreAuthorize("hasAuthority('ANNUAL_RESULT_READ')")
    public Map<String, Object> policy(
            @RequestParam UUID academicYearId,
            @RequestParam UUID classLevelId) {
        return decisions.policy(academicYearId, classLevelId);
    }

    @PutMapping("/annual-decision-policy")
    @PreAuthorize("hasAuthority('ANNUAL_DECISION_POLICY_MANAGE')")
    public Map<String, String> savePolicy(
            @Valid @RequestBody AnnualDecisionPolicyRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        decisions.savePolicy(request, actor.getId());
        return Map.of("message", "Seuils et appréciations annuels enregistrés.");
    }

    @GetMapping("/annual-decisions/preview")
    @PreAuthorize("hasAuthority('ANNUAL_RESULT_READ')")
    public Map<String, Object> preview(@RequestParam UUID enrollmentId) {
        return decisions.decisionPreview(enrollmentId);
    }

    @PostMapping("/annual-decisions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ANNUAL_DECISION_PROPOSE')")
    public Map<String, UUID> propose(
            @RequestParam UUID enrollmentId,
            @Valid @RequestBody AnnualDecisionProposalRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", decisions.propose(enrollmentId, request, actor.getId()));
    }

    @PatchMapping("/annual-decisions/{id}/review")
    @PreAuthorize("hasAuthority('ANNUAL_DECISION_REVIEW')")
    public Map<String, String> review(
            @PathVariable UUID id,
            @Valid @RequestBody AnnualDecisionReviewRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        decisions.review(id, request, actor.getId());
        return Map.of("message", "Décision annuelle mise à jour.");
    }
}
