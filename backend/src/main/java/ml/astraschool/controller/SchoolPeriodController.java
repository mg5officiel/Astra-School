package ml.astraschool.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import jakarta.validation.Valid;
import ml.astraschool.dto.pedagogy.SchoolPeriodRequest;
import ml.astraschool.dto.pedagogy.SchoolPeriodStatusRequest;
import ml.astraschool.dto.pedagogy.SchoolPeriodSummary;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.SchoolPeriodService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pedagogy/periods")
public class SchoolPeriodController {
    private final SchoolPeriodService periods;

    public SchoolPeriodController(SchoolPeriodService periods) {
        this.periods = periods;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ACADEMIC_PERIOD_READ')")
    public List<SchoolPeriodSummary> list(@RequestParam UUID academicYearId) {
        return periods.list(academicYearId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ACADEMIC_PERIOD_MANAGE')")
    public Map<String, UUID> create(
            @Valid @RequestBody SchoolPeriodRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", periods.create(request, actor.getId()));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('ACADEMIC_PERIOD_MANAGE')")
    public Map<String, String> changeStatus(
            @PathVariable UUID id,
            @Valid @RequestBody SchoolPeriodStatusRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        periods.changeStatus(id, request.status(), actor.getId());
        return Map.of("message", "Statut de la période mis à jour.");
    }
}
