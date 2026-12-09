package ml.astraschool.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ml.astraschool.dto.pedagogy.TimetableCancellationRequest;
import ml.astraschool.dto.pedagogy.TimetableEntryRequest;
import ml.astraschool.dto.pedagogy.TimetableEntrySummary;
import ml.astraschool.dto.pedagogy.TimetableRoomRequest;
import ml.astraschool.dto.pedagogy.TimetableRoomSummary;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.TimetableService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/pedagogy/timetable")
public class TimetableController {
    private final TimetableService timetable;

    public TimetableController(TimetableService timetable) {
        this.timetable = timetable;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('SCHEDULE_READ')")
    public List<TimetableEntrySummary> list(
            @RequestParam UUID academicYearId,
            @RequestParam(required = false) UUID schoolClassId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return timetable.list(academicYearId, schoolClassId,
                teacherOnly(actor) ? actor.getId() : null);
    }

    @GetMapping("/rooms")
    @PreAuthorize("hasAuthority('SCHEDULE_READ')")
    public List<TimetableRoomSummary> rooms(
            @RequestParam(defaultValue = "true") boolean activeOnly) {
        return timetable.rooms(activeOnly);
    }

    @PostMapping("/rooms")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SCHEDULE_MANAGE')")
    public Map<String, UUID> createRoom(
            @Valid @RequestBody TimetableRoomRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", timetable.createRoom(request, actor.getId()));
    }

    @PostMapping("/rooms/{id}/deactivate")
    @PreAuthorize("hasAuthority('SCHEDULE_MANAGE')")
    public Map<String, String> deactivateRoom(
            @PathVariable UUID id,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        timetable.deactivateRoom(id, actor.getId());
        return Map.of("message", "Salle désactivée.");
    }

    @PostMapping("/entries")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('SCHEDULE_MANAGE')")
    public Map<String, UUID> create(
            @Valid @RequestBody TimetableEntryRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", timetable.create(request, actor.getId()));
    }

    @PatchMapping("/entries/{id}")
    @PreAuthorize("hasAuthority('SCHEDULE_MANAGE')")
    public Map<String, String> update(
            @PathVariable UUID id,
            @Valid @RequestBody TimetableEntryRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        timetable.update(id, request, actor.getId());
        return Map.of("message", "Brouillon d'emploi du temps mis à jour.");
    }

    @PostMapping("/entries/{id}/publish")
    @PreAuthorize("hasAuthority('SCHEDULE_MANAGE')")
    public Map<String, String> publish(
            @PathVariable UUID id,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        timetable.publish(id, actor.getId());
        return Map.of("message", "Créneau publié.");
    }

    @PostMapping("/entries/{id}/cancel")
    @PreAuthorize("hasAuthority('SCHEDULE_MANAGE')")
    public Map<String, String> cancel(
            @PathVariable UUID id,
            @Valid @RequestBody TimetableCancellationRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        timetable.cancel(id, request, actor.getId());
        return Map.of("message", "Créneau annulé.");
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
