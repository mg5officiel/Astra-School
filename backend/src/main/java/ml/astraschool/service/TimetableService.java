package ml.astraschool.service;

import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.pedagogy.TimetableCancellationRequest;
import ml.astraschool.dto.pedagogy.TimetableEntryRequest;
import ml.astraschool.dto.pedagogy.TimetableEntrySummary;
import ml.astraschool.dto.pedagogy.TimetableRoomRequest;
import ml.astraschool.dto.pedagogy.TimetableRoomSummary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TimetableService {
    private final JdbcTemplate jdbc;

    public TimetableService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<TimetableEntrySummary> list(UUID academicYearId, UUID schoolClassId,
                                             UUID teacherUserId) {
        Boolean yearExists = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM academic_year WHERE id = ?)",
                Boolean.class, academicYearId);
        if (!Boolean.TRUE.equals(yearExists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }
        String sql = """
                SELECT te.id, te.academic_year_id, te.school_class_id, sc.name AS class_name,
                       te.teacher_assignment_id, ta.subject_id, s.name AS subject_name,
                       ta.teacher_user_id,
                       concat(u.first_name, ' ', u.last_name) AS teacher_name,
                       te.room_id, tr.code AS room_code, tr.name AS room_name,
                       te.weekday, te.start_time, te.end_time, te.status, te.published_at
                  FROM timetable_entry te
                  JOIN teacher_assignment ta ON ta.id = te.teacher_assignment_id
                  JOIN school_class sc ON sc.id = te.school_class_id
                  JOIN subject s ON s.id = ta.subject_id
                  JOIN app_user u ON u.id = ta.teacher_user_id
                  LEFT JOIN timetable_room tr ON tr.id = te.room_id
                 WHERE te.academic_year_id = ?
                   AND te.status <> 'CANCELLED'
                """;
        List<Object> args = new ArrayList<>();
        args.add(academicYearId);
        if (schoolClassId != null) {
            sql += " AND te.school_class_id = ?";
            args.add(schoolClassId);
        }
        if (teacherUserId != null) {
            sql += " AND ta.teacher_user_id = ? AND te.status = 'PUBLISHED'";
            args.add(teacherUserId);
        }
        sql += " ORDER BY te.weekday, te.start_time, sc.name, subject_name";
        return jdbc.query(sql, (rs, row) -> new TimetableEntrySummary(
                rs.getObject("id", UUID.class),
                rs.getObject("academic_year_id", UUID.class),
                rs.getObject("school_class_id", UUID.class),
                rs.getString("class_name"),
                rs.getObject("teacher_assignment_id", UUID.class),
                rs.getObject("subject_id", UUID.class),
                rs.getString("subject_name"),
                rs.getObject("teacher_user_id", UUID.class),
                rs.getString("teacher_name"),
                rs.getObject("room_id", UUID.class),
                rs.getString("room_code"),
                rs.getString("room_name"),
                rs.getInt("weekday"),
                rs.getObject("start_time", LocalTime.class),
                rs.getObject("end_time", LocalTime.class),
                rs.getString("status"),
                rs.getObject("published_at", java.time.OffsetDateTime.class)), args.toArray());
    }

    @Transactional(readOnly = true)
    public List<TimetableRoomSummary> rooms(boolean activeOnly) {
        return jdbc.query("""
                SELECT id, code, name, capacity, is_active
                  FROM timetable_room
                 WHERE (? = FALSE OR is_active = TRUE)
                 ORDER BY lower(name), code
                """, (rs, row) -> new TimetableRoomSummary(
                rs.getObject("id", UUID.class), rs.getString("code"), rs.getString("name"),
                rs.getObject("capacity", Integer.class), rs.getBoolean("is_active")), activeOnly);
    }

    @Transactional
    public UUID createRoom(TimetableRoomRequest request, UUID actorId) {
        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO timetable_room(code, name, capacity)
                    VALUES (?, ?, ?)
                    RETURNING id
                    """, UUID.class, request.code().trim().toUpperCase(java.util.Locale.ROOT),
                    request.name().trim(), request.capacity());
            audit(actorId, "TIMETABLE_ROOM_CREATED", id,
                    request.code().trim() + ":" + request.name().trim());
            return id;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le code de salle existe déjà ou les informations sont invalides.");
        }
    }

    @Transactional
    public void deactivateRoom(UUID roomId, UUID actorId) {
        int changed = jdbc.update("""
                UPDATE timetable_room tr
                   SET is_active = FALSE, updated_at = now()
                 WHERE tr.id = ? AND tr.is_active = TRUE
                   AND NOT EXISTS (
                       SELECT 1 FROM timetable_entry te
                        WHERE te.room_id = tr.id AND te.status IN ('DRAFT', 'PUBLISHED')
                   )
                """, roomId);
        if (changed == 0) {
            Boolean exists = jdbc.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM timetable_room WHERE id = ?)",
                    Boolean.class, roomId);
            if (!Boolean.TRUE.equals(exists)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Salle introuvable.");
            }
            Boolean occupied = jdbc.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM timetable_entry
                                   WHERE room_id = ? AND status IN ('DRAFT', 'PUBLISHED'))
                    """, Boolean.class, roomId);
            if (Boolean.TRUE.equals(occupied)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Cette salle est encore utilisée dans un emploi du temps actif.");
            }
            return;
        }
        audit(actorId, "TIMETABLE_ROOM_DEACTIVATED", roomId, "Salle désactivée");
    }

    @Transactional
    public UUID create(TimetableEntryRequest request, UUID actorId) {
        validateWeekday(request.weekday());
        validateTimeRange(request.startTime(), request.endTime());
        AssignmentContext assignment = assignment(request.teacherAssignmentId());
        ensureYearEditable(assignment.academicYearId());
        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO timetable_entry (
                        teacher_assignment_id, academic_year_id, school_class_id, room_id,
                        weekday, start_time, end_time, created_by
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    RETURNING id
                    """, UUID.class, request.teacherAssignmentId(), assignment.academicYearId(),
                    assignment.schoolClassId(), request.roomId(), request.weekday(),
                    request.startTime(), request.endTime(), actorId);
            audit(actorId, "TIMETABLE_ENTRY_CREATED", id,
                    "assignment=" + request.teacherAssignmentId() + ", weekday=" + request.weekday());
            return id;
        } catch (DataIntegrityViolationException ex) {
            throw conflict("Créneau non enregistré : vérifiez les conflits de classe, d'enseignant ou de salle.");
        }
    }

    @Transactional
    public void update(UUID entryId, TimetableEntryRequest request, UUID actorId) {
        validateWeekday(request.weekday());
        validateTimeRange(request.startTime(), request.endTime());
        String currentStatus = jdbc.query("""
                SELECT status FROM timetable_entry WHERE id = ?
                """, rs -> rs.next() ? rs.getString(1) : null, entryId);
        if (currentStatus == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Créneau introuvable.");
        }
        if (!"DRAFT".equals(currentStatus)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Seul un créneau en brouillon peut être modifié. Annulez un créneau publié pour le remplacer.");
        }
        AssignmentContext assignment = assignment(request.teacherAssignmentId());
        ensureYearEditable(assignment.academicYearId());
        try {
            int changed = jdbc.update("""
                    UPDATE timetable_entry
                       SET teacher_assignment_id = ?, academic_year_id = ?, school_class_id = ?,
                           room_id = ?, weekday = ?, start_time = ?, end_time = ?, updated_at = now()
                     WHERE id = ? AND status = 'DRAFT'
                    """, request.teacherAssignmentId(), assignment.academicYearId(),
                    assignment.schoolClassId(), request.roomId(), request.weekday(),
                    request.startTime(), request.endTime(), entryId);
            if (changed == 0) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Le créneau n'est plus modifiable.");
            }
            audit(actorId, "TIMETABLE_ENTRY_UPDATED", entryId, "Brouillon modifié");
        } catch (DataIntegrityViolationException ex) {
            throw conflict("Modification refusée : conflit de classe, d'enseignant ou de salle.");
        }
    }

    @Transactional
    public void publish(UUID entryId, UUID actorId) {
        String yearStatus = jdbc.query("""
                SELECT ay.status
                  FROM timetable_entry te
                  JOIN academic_year ay ON ay.id = te.academic_year_id
                 WHERE te.id = ?
                """, rs -> rs.next() ? rs.getString(1) : null, entryId);
        if (yearStatus == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Créneau introuvable.");
        }
        if ("CLOSED".equals(yearStatus)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible de publier un emploi du temps dans une année clôturée.");
        }
        int changed;
        try {
            changed = jdbc.update("""
                    UPDATE timetable_entry
                       SET status = 'PUBLISHED', published_by = ?, published_at = now(),
                           updated_at = now()
                     WHERE id = ? AND status = 'DRAFT'
                    """, actorId, entryId);
        } catch (DataIntegrityViolationException ex) {
            throw conflict("Publication impossible : un conflit d'horaire a été détecté.");
        }
        if (changed == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce créneau n'est plus en brouillon ou a déjà été publié.");
        }
        audit(actorId, "TIMETABLE_ENTRY_PUBLISHED", entryId, "Créneau publié");
    }

    @Transactional
    public void cancel(UUID entryId, TimetableCancellationRequest request, UUID actorId) {
        int changed = jdbc.update("""
                UPDATE timetable_entry
                   SET status = 'CANCELLED', cancelled_by = ?, cancelled_at = now(),
                       cancellation_reason = ?, updated_at = now()
                 WHERE id = ? AND status IN ('DRAFT', 'PUBLISHED')
                """, actorId, request.reason().trim(), entryId);
        if (changed == 0) {
            Boolean exists = jdbc.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM timetable_entry WHERE id = ?)",
                    Boolean.class, entryId);
            if (!Boolean.TRUE.equals(exists)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Créneau introuvable.");
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce créneau est déjà annulé.");
        }
        audit(actorId, "TIMETABLE_ENTRY_CANCELLED", entryId, request.reason().trim());
    }

    private AssignmentContext assignment(UUID assignmentId) {
        AssignmentContext context = jdbc.query("""
                SELECT academic_year_id, school_class_id
                  FROM teacher_assignment
                 WHERE id = ? AND is_active = TRUE
                """, rs -> rs.next() ? new AssignmentContext(
                rs.getObject("academic_year_id", UUID.class),
                rs.getObject("school_class_id", UUID.class)) : null, assignmentId);
        if (context == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "L'affectation pédagogique est inactive ou introuvable.");
        }
        return context;
    }

    private void ensureYearEditable(UUID academicYearId) {
        String status = jdbc.query("""
                SELECT status FROM academic_year WHERE id = ?
                """, rs -> rs.next() ? rs.getString(1) : null, academicYearId);
        if (status == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }
        if ("CLOSED".equals(status)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "L'année scolaire est clôturée.");
        }
    }

    private void validateWeekday(Integer weekday) {
        if (weekday == null || !TimetableRules.isValidWeekday(weekday)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le jour doit être compris entre lundi (1) et samedi (6).");
        }
    }

    private void validateTimeRange(LocalTime start, LocalTime end) {
        if (!TimetableRules.hasValidTimeRange(start, end)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "L'heure de fin doit être postérieure à l'heure de début.");
        }
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private void audit(UUID actorId, String action, UUID entityId, String detail) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'TIMETABLE', ?, jsonb_build_object('detail', ?))
                """, actorId, action, entityId.toString(), detail);
    }

    private record AssignmentContext(UUID academicYearId, UUID schoolClassId) {}
}
