package ml.astraschool.controller;

import jakarta.validation.Valid;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ml.astraschool.dto.attendance.AttendanceRequest;
import ml.astraschool.dto.attendance.AttendanceSummary;
import ml.astraschool.dto.attendance.DisciplineIncidentRequest;
import ml.astraschool.dto.attendance.DisciplineIncidentSummary;
import ml.astraschool.dto.attendance.DisciplineReviewRequest;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.AttendanceService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/school-life")
public class AttendanceController {
    private final AttendanceService attendance;

    public AttendanceController(AttendanceService attendance) {
        this.attendance = attendance;
    }

    @GetMapping("/classes/{schoolClassId}/attendance")
    @PreAuthorize("hasAuthority('ATTENDANCE_READ')")
    public List<AttendanceSummary> classAttendance(
            @PathVariable UUID schoolClassId,
            @RequestParam UUID academicYearId,
            @RequestParam LocalDate date,
            @RequestParam String session,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return attendance.listClass(academicYearId, schoolClassId, date, session,
                actor.getId(), teacherOnly(actor));
    }

    @GetMapping("/students/{enrollmentId}/attendance")
    @PreAuthorize("hasAuthority('ATTENDANCE_READ')")
    public List<AttendanceSummary> studentHistory(
            @PathVariable UUID enrollmentId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return attendance.history(enrollmentId, actor.getId(), teacherOnly(actor));
    }

    @PutMapping("/attendance")
    @PreAuthorize("hasAuthority('ATTENDANCE_MANAGE')")
    public Map<String, UUID> record(
            @Valid @RequestBody AttendanceRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", attendance.record(request, actor.getId(), teacherOnly(actor)));
    }

    @GetMapping("/classes/{schoolClassId}/discipline-incidents")
    @PreAuthorize("hasAuthority('DISCIPLINE_READ')")
    public List<DisciplineIncidentSummary> incidents(
            @PathVariable UUID schoolClassId,
            @RequestParam UUID academicYearId) {
        return attendance.listIncidents(academicYearId, schoolClassId);
    }

    @PostMapping("/discipline-incidents")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('DISCIPLINE_MANAGE')")
    public Map<String, UUID> createIncident(
            @Valid @RequestBody DisciplineIncidentRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", attendance.createIncident(request, actor.getId()));
    }

    @PatchMapping("/discipline-incidents/{id}/review")
    @PreAuthorize("hasAuthority('DISCIPLINE_REVIEW')")
    public Map<String, String> reviewIncident(
            @PathVariable UUID id,
            @Valid @RequestBody DisciplineReviewRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        attendance.reviewIncident(id, request, actor.getId());
        return Map.of("message", "Suivi disciplinaire mis à jour.");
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
