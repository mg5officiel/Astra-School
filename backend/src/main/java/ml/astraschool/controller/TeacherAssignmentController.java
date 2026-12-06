package ml.astraschool.controller;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import jakarta.validation.Valid;
import ml.astraschool.dto.pedagogy.TeacherAssignmentRequest;
import ml.astraschool.dto.pedagogy.TeacherAssignmentSummary;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.TeacherAssignmentService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pedagogy/teacher-assignments")
public class TeacherAssignmentController {
    private final TeacherAssignmentService assignments;

    public TeacherAssignmentController(TeacherAssignmentService assignments) {
        this.assignments = assignments;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('TEACHER_ASSIGNMENT_READ')")
    public List<TeacherAssignmentSummary> list(
            @RequestParam UUID academicYearId,
            @RequestParam(required = false) UUID schoolClassId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        boolean teacherOnly = actor.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ENSEIGNANT"))
                && actor.getAuthorities().stream().noneMatch(a ->
                a.getAuthority().equals("ROLE_ADMINISTRATEUR")
                        || a.getAuthority().equals("ROLE_PROVISEUR")
                        || a.getAuthority().equals("ROLE_CENSEUR"));
        return assignments.list(academicYearId, schoolClassId,
                teacherOnly ? actor.getId() : null);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('TEACHER_ASSIGNMENT_MANAGE')")
    public Map<String, UUID> create(
            @Valid @RequestBody TeacherAssignmentRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", assignments.create(request, actor.getId()));
    }

    @PostMapping("/{id}/deactivate")
    @PreAuthorize("hasAuthority('TEACHER_ASSIGNMENT_MANAGE')")
    public Map<String, String> deactivate(
            @PathVariable UUID id,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        assignments.deactivate(id, actor.getId());
        return Map.of("message", "Affectation désactivée.");
    }
}
