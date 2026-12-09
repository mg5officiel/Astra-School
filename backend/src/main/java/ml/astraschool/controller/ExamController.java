package ml.astraschool.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ml.astraschool.dto.pedagogy.ExamAttendanceRequest;
import ml.astraschool.dto.pedagogy.ExamCancellationRequest;
import ml.astraschool.dto.pedagogy.ExamCandidateSummary;
import ml.astraschool.dto.pedagogy.ExamSessionRequest;
import ml.astraschool.dto.pedagogy.ExamSessionSummary;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.ExamService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pedagogy/exams")
public class ExamController {
    private final ExamService exams;

    public ExamController(ExamService exams) {
        this.exams = exams;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('EXAM_READ')")
    public List<ExamSessionSummary> list(
            @RequestParam UUID academicYearId,
            @RequestParam(required = false) UUID schoolClassId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return exams.list(academicYearId, schoolClassId, teacherOnly(actor) ? actor.getId() : null);
    }

    @GetMapping("/sessions/{sessionId}/supervisors")
    @PreAuthorize("hasAuthority('EXAM_READ')")
    public List<UUID> supervisors(@PathVariable UUID sessionId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return exams.supervisorIds(sessionId, teacherOnly(actor) ? actor.getId() : null);
    }

    @GetMapping("/sessions/{sessionId}/candidates")
    @PreAuthorize("hasAuthority('EXAM_READ')")
    public List<ExamCandidateSummary> candidates(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return exams.candidates(sessionId, teacherOnly(actor) ? actor.getId() : null);
    }

    @PostMapping("/sessions")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('EXAM_MANAGE')")
    public Map<String, UUID> create(
            @Valid @RequestBody ExamSessionRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", exams.create(request, actor.getId()));
    }

    @PatchMapping("/sessions/{sessionId}")
    @PreAuthorize("hasAuthority('EXAM_MANAGE')")
    public Map<String, String> update(
            @PathVariable UUID sessionId,
            @Valid @RequestBody ExamSessionRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        exams.update(sessionId, request, actor.getId());
        return Map.of("message", "Brouillon d'épreuve mis à jour.");
    }

    @PostMapping("/sessions/{sessionId}/publish")
    @PreAuthorize("hasAuthority('EXAM_MANAGE')")
    public Map<String, String> publish(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        exams.publish(sessionId, actor.getId());
        return Map.of("message", "Épreuve publiée.");
    }

    @PostMapping("/sessions/{sessionId}/complete")
    @PreAuthorize("hasAuthority('EXAM_MANAGE')")
    public Map<String, String> complete(
            @PathVariable UUID sessionId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        exams.complete(sessionId, actor.getId());
        return Map.of("message", "Épreuve clôturée.");
    }

    @PostMapping("/sessions/{sessionId}/cancel")
    @PreAuthorize("hasAuthority('EXAM_MANAGE')")
    public Map<String, String> cancel(
            @PathVariable UUID sessionId,
            @Valid @RequestBody ExamCancellationRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        exams.cancel(sessionId, request, actor.getId());
        return Map.of("message", "Épreuve annulée.");
    }

    @PutMapping("/sessions/{sessionId}/candidates/{enrollmentId}/attendance")
    @PreAuthorize("hasAuthority('EXAM_ATTENDANCE_MANAGE')")
    public Map<String, String> markAttendance(
            @PathVariable UUID sessionId,
            @PathVariable UUID enrollmentId,
            @Valid @RequestBody ExamAttendanceRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        exams.markAttendance(sessionId, enrollmentId, request, actor.getId(), supervisorOnly(actor));
        return Map.of("message", "Émargement enregistré.");
    }

    private boolean supervisorOnly(SchoolUserDetails actor) {
        return actor.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_SURVEILLANT_GENERAL"))
                && actor.getAuthorities().stream().noneMatch(a ->
                a.getAuthority().equals("ROLE_ADMINISTRATEUR")
                        || a.getAuthority().equals("ROLE_CENSEUR"));
    }

    private boolean teacherOnly(SchoolUserDetails actor) {
        return actor.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_ENSEIGNANT"))
                && actor.getAuthorities().stream().noneMatch(a ->
                a.getAuthority().equals("ROLE_ADMINISTRATEUR")
                        || a.getAuthority().equals("ROLE_PROVISEUR")
                        || a.getAuthority().equals("ROLE_CENSEUR")
                        || a.getAuthority().equals("ROLE_SURVEILLANT_GENERAL"));
    }
}
