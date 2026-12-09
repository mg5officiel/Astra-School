package ml.astraschool.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import jakarta.validation.Valid;
import ml.astraschool.dto.pedagogy.AcademicYearRequest;
import ml.astraschool.dto.pedagogy.AcademicYearStatusRequest;
import ml.astraschool.dto.pedagogy.AcademicYearSummary;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.AcademicYearService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/academic-years")
public class AcademicYearController {
    private final AcademicYearService academicYears;

    public AcademicYearController(AcademicYearService academicYears) {
        this.academicYears = academicYears;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ACADEMIC_YEAR_READ')")
    public List<AcademicYearSummary> list() {
        return academicYears.list();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ACADEMIC_YEAR_MANAGE')")
    public Map<String, UUID> create(
            @Valid @RequestBody AcademicYearRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", academicYears.create(request, actor.getId()));
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasAuthority('ACADEMIC_YEAR_MANAGE')")
    public Map<String, String> changeStatus(
            @PathVariable UUID id,
            @Valid @RequestBody AcademicYearStatusRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        academicYears.changeStatus(id, request.status(), actor.getId());
        return Map.of("message", "Statut de l'année scolaire mis à jour.");
    }
}
