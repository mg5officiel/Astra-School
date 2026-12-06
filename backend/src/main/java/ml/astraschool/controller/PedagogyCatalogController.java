package ml.astraschool.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import jakarta.validation.Valid;
import ml.astraschool.dto.pedagogy.PedagogyReferenceData;
import ml.astraschool.dto.pedagogy.SchoolClassCreateRequest;
import ml.astraschool.dto.pedagogy.SubjectCatalogRequest;
import ml.astraschool.dto.pedagogy.SubjectOption;
import ml.astraschool.dto.students.SchoolClassOption;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.PedagogyCatalogService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pedagogy")
public class PedagogyCatalogController {
    private final PedagogyCatalogService catalog;

    public PedagogyCatalogController(PedagogyCatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping("/references")
    @PreAuthorize("hasAnyAuthority('CLASS_MANAGE','SUBJECT_CATALOG_READ')")
    public PedagogyReferenceData references() {
        return catalog.references();
    }

    @GetMapping("/classes")
    @PreAuthorize("hasAnyAuthority('CLASS_MANAGE','ENROLLMENT_READ','TEACHER_ASSIGNMENT_READ')")
    public List<SchoolClassOption> classes(@RequestParam UUID academicYearId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        boolean teacherOnly = actor.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ENSEIGNANT"))
                && actor.getAuthorities().stream().noneMatch(a ->
                a.getAuthority().equals("ROLE_ADMINISTRATEUR")
                        || a.getAuthority().equals("ROLE_PROVISEUR")
                        || a.getAuthority().equals("ROLE_CENSEUR")
                        || a.getAuthority().equals("ROLE_SURVEILLANT_GENERAL"));
        return catalog.listClasses(academicYearId, teacherOnly ? actor.getId() : null);
    }

    @PostMapping("/classes")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('CLASS_MANAGE')")
    public Map<String, UUID> createClass(@Valid @RequestBody SchoolClassCreateRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", catalog.createClass(request, actor.getId()));
    }

    @PostMapping("/classes/{id}/deactivate")
    @PreAuthorize("hasAuthority('CLASS_MANAGE')")
    public Map<String, String> deactivateClass(@PathVariable UUID id,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        catalog.deactivateClass(id, actor.getId());
        return Map.of("message", "Classe désactivée.");
    }

    @GetMapping("/subjects")
    @PreAuthorize("hasAnyAuthority('SUBJECT_CATALOG_READ','SUBJECT_CATALOG_MANAGE')")
    public List<SubjectOption> subjects() {
        return catalog.listSubjects();
    }

    @PostMapping("/subjects")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SUBJECT_CATALOG_MANAGE')")
    public Map<String, UUID> createSubject(@Valid @RequestBody SubjectCatalogRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", catalog.createSubject(request, actor.getId()));
    }

    @PatchMapping("/subjects/{id}")
    @PreAuthorize("hasAuthority('SUBJECT_CATALOG_MANAGE')")
    public Map<String, String> updateSubject(@PathVariable UUID id,
            @Valid @RequestBody SubjectCatalogRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        catalog.updateSubject(id, request, actor.getId());
        return Map.of("message", "Matière modifiée.");
    }

    @PostMapping("/subjects/{id}/deactivate")
    @PreAuthorize("hasAuthority('SUBJECT_CATALOG_MANAGE')")
    public Map<String, String> deactivateSubject(@PathVariable UUID id,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        catalog.deactivateSubject(id, actor.getId());
        return Map.of("message", "Matière désactivée.");
    }
}
