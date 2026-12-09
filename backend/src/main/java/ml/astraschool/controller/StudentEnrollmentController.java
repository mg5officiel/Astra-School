package ml.astraschool.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ml.astraschool.dto.students.ExternalRepeatHistoryRequest;
import ml.astraschool.dto.students.RepeatHistoryReviewRequest;
import ml.astraschool.dto.students.RepeatHistoryVoidRequest;
import ml.astraschool.dto.students.StudentRepeatHistoryOverview;
import ml.astraschool.dto.students.EnrollmentRequest;
import ml.astraschool.dto.students.EnrollmentSummary;
import ml.astraschool.dto.students.EnrollmentTransferRequest;
import ml.astraschool.dto.students.EnrollmentProgressionRequest;
import ml.astraschool.dto.students.StudentRequest;
import ml.astraschool.dto.students.StudentUpdateRequest;
import ml.astraschool.dto.students.StudentAcademicHistory;
import ml.astraschool.dto.students.EnrollmentCancellationRequest;
import ml.astraschool.dto.students.StudentSummary;
import ml.astraschool.dto.students.StudentDepartureRequest;
import ml.astraschool.dto.students.StudentDepartureSummary;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.StudentEnrollmentService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api")
public class StudentEnrollmentController {
    private final StudentEnrollmentService service;

    public StudentEnrollmentController(StudentEnrollmentService service) {
        this.service = service;
    }

    @GetMapping("/students")
    @PreAuthorize("hasAuthority('STUDENT_READ')")
    public List<StudentSummary> students(@RequestParam(required = false) String search) {
        return service.listStudents(search);
    }

    @PostMapping("/students")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('STUDENT_CREATE')")
    public Map<String, UUID> createStudent(@Valid @RequestBody StudentRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", service.createStudent(request, actor.getId()));
    }

    @PutMapping("/students/{id}")
    @PreAuthorize("hasAuthority('STUDENT_UPDATE')")
    public Map<String, String> updateStudent(@PathVariable UUID id,
            @Valid @RequestBody StudentUpdateRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        service.updateStudent(id, request, actor.getId());
        return Map.of("message", "Dossier élève mis à jour.");
    }

    @GetMapping("/students/{id}/repeat-history")
    @PreAuthorize("hasAuthority('STUDENT_READ')")
    public StudentRepeatHistoryOverview repeatHistory(@PathVariable UUID id) {
        return service.repeatHistory(id);
    }

    @PostMapping("/students/{id}/repeat-history")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('STUDENT_REPEAT_HISTORY_MANAGE')")
    public Map<String, UUID> addExternalRepeatHistory(@PathVariable UUID id,
            @Valid @RequestBody ExternalRepeatHistoryRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", service.addExternalRepeatHistory(id, request, actor.getId()));
    }

    @PutMapping("/students/{id}/repeat-history/review")
    @PreAuthorize("hasAuthority('STUDENT_REPEAT_HISTORY_MANAGE')")
    public Map<String, String> reviewRepeatHistory(@PathVariable UUID id,
            @Valid @RequestBody RepeatHistoryReviewRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        service.reviewRepeatHistory(id, request, actor.getId());
        return Map.of("message", "Vérification de l'historique des redoublements enregistrée.");
    }

    @PostMapping("/students/{id}/repeat-history/{historyId}/void")
    @PreAuthorize("hasAuthority('STUDENT_REPEAT_HISTORY_MANAGE')")
    public Map<String, String> voidExternalRepeatHistory(@PathVariable UUID id,
            @PathVariable UUID historyId,
            @Valid @RequestBody RepeatHistoryVoidRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        service.voidExternalRepeatHistory(id, historyId, request, actor.getId());
        return Map.of("message", "Entrée d'historique annulée avec traçabilité.");
    }

    @GetMapping("/students/{id}/academic-history")
    @PreAuthorize("hasAuthority('STUDENT_READ')")
    public StudentAcademicHistory academicHistory(@PathVariable UUID id) {
        return service.academicHistory(id);
    }

    @PostMapping("/students/{id}/departure")
    @PreAuthorize("hasAuthority('ENROLLMENT_MANAGE')")
    public Map<String, String> recordDeparture(@PathVariable UUID id,
            @Valid @RequestBody StudentDepartureRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        service.recordDeparture(id, request, actor.getId());
        return Map.of("message", "Départ de l'élève enregistré avec traçabilité.");
    }

    @PostMapping("/students/{id}/archive")
    @PreAuthorize("hasAuthority('STUDENT_ARCHIVE')")
    public Map<String, String> archiveStudent(@PathVariable UUID id,
            @Valid @RequestBody EnrollmentCancellationRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        service.archiveStudent(id, request.reason(), actor.getId());
        return Map.of("message", "Dossier élève archivé.");
    }

    @GetMapping("/students/{id}/lifecycle-events")
    @PreAuthorize("hasAuthority('STUDENT_READ')")
    public List<StudentDepartureSummary> lifecycleEvents(@PathVariable UUID id) {
        return service.lifecycleEvents(id);
    }

    @GetMapping("/enrollments")
    @PreAuthorize("hasAuthority('ENROLLMENT_READ')")
    public List<EnrollmentSummary> enrollments(
            @RequestParam(required = false) UUID academicYearId,
            @RequestParam(required = false) UUID schoolClassId) {
        return service.listEnrollments(academicYearId, schoolClassId);
    }

    @PostMapping("/enrollments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ENROLLMENT_MANAGE')")
    public Map<String, UUID> createEnrollment(@Valid @RequestBody EnrollmentRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", service.createEnrollment(request, actor.getId()));
    }

    @PostMapping("/enrollments/{id}/progression")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('ENROLLMENT_MANAGE')")
    public Map<String, UUID> progressToNextYear(@PathVariable UUID id,
            @Valid @RequestBody EnrollmentProgressionRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", service.progressToNextYear(id, request, actor.getId()));
    }

    @PostMapping("/enrollments/{id}/cancel")
    @PreAuthorize("hasAuthority('ENROLLMENT_MANAGE')")
    public Map<String, String> cancelEnrollment(@PathVariable UUID id,
            @Valid @RequestBody EnrollmentCancellationRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        service.cancelEnrollment(id, request, actor.getId());
        return Map.of("message", "Inscription annulée avec motif et traçabilité.");
    }

    @PostMapping("/enrollments/{id}/transfer")
    @PreAuthorize("hasAuthority('ENROLLMENT_MANAGE')")
    public Map<String, String> transfer(@PathVariable UUID id,
            @Valid @RequestBody EnrollmentTransferRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        service.transfer(id, request, actor.getId());
        return Map.of("message", "Transfert enregistré. L'historique de classe est conservé.");
    }

    @GetMapping("/enrollments/{id}/class-history")
    @PreAuthorize("hasAuthority('ENROLLMENT_READ')")
    public List<?> classHistory(@PathVariable UUID id) {
        return service.classHistory(id);
    }
}
