package ml.astraschool.service;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ml.astraschool.dto.attendance.AttendanceRequest;
import ml.astraschool.dto.attendance.AttendanceSummary;
import ml.astraschool.dto.attendance.DisciplineIncidentRequest;
import ml.astraschool.dto.attendance.DisciplineIncidentSummary;
import ml.astraschool.dto.attendance.DisciplineReviewRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AttendanceService {
    private final JdbcTemplate jdbc;

    public AttendanceService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<AttendanceSummary> listClass(UUID academicYearId, UUID schoolClassId,
                                              LocalDate date, String session,
                                              UUID actorId, boolean teacherOnly) {
        validateSession(session);
        session = session.trim().toUpperCase(java.util.Locale.ROOT);
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM school_class
                               WHERE id = ? AND academic_year_id = ?)
                """, Boolean.class, schoolClassId, academicYearId);
        if (!Boolean.TRUE.equals(exists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Classe introuvable dans l'année scolaire demandée.");
        }
        enforceTeacherClassScope(schoolClassId, academicYearId, actorId, teacherOnly);
        return jdbc.query("""
                SELECT ar.id, e.id AS enrollment_id, st.student_number, st.first_name, st.last_name,
                       ar.attendance_date, ar.session, ar.status, ar.late_minutes,
                       COALESCE(ar.is_justified, FALSE) AS is_justified,
                       ar.justification, ar.recorded_at
                  FROM enrollment e
                  JOIN student st ON st.id = e.student_id
                  LEFT JOIN attendance_record ar
                    ON ar.enrollment_id = e.id
                   AND ar.attendance_date = ?
                   AND ar.session = ?
                 WHERE e.academic_year_id = ?
                   AND e.school_class_id = ?
                   AND e.status = 'ACTIVE'
                 ORDER BY lower(st.last_name), lower(st.first_name), st.student_number
                """, (rs, row) -> new AttendanceSummary(
                rs.getObject("id", UUID.class),
                rs.getObject("enrollment_id", UUID.class),
                rs.getString("student_number"),
                rs.getString("first_name"),
                rs.getString("last_name"),
                rs.getObject("attendance_date", LocalDate.class),
                rs.getString("session"),
                rs.getString("status"),
                rs.getObject("late_minutes", Integer.class),
                rs.getBoolean("is_justified"),
                rs.getString("justification"),
                rs.getObject("recorded_at", java.time.OffsetDateTime.class)),
                date, session, academicYearId, schoolClassId);
    }

    @Transactional(readOnly = true)
    public List<AttendanceSummary> history(UUID enrollmentId, UUID actorId, boolean teacherOnly) {
        EnrollmentContext context = enrollmentContext(enrollmentId);
        enforceTeacherScope(context, actorId, teacherOnly);
        return jdbc.query("""
                SELECT ar.id, e.id AS enrollment_id, st.student_number, st.first_name, st.last_name,
                       ar.attendance_date, ar.session, ar.status, ar.late_minutes,
                       ar.is_justified, ar.justification, ar.recorded_at
                  FROM attendance_record ar
                  JOIN enrollment e ON e.id = ar.enrollment_id
                  JOIN student st ON st.id = e.student_id
                 WHERE e.id = ?
                 ORDER BY ar.attendance_date DESC,
                          CASE ar.session WHEN 'AFTERNOON' THEN 2 ELSE 1 END
                """, (rs, row) -> new AttendanceSummary(
                rs.getObject("id", UUID.class),
                rs.getObject("enrollment_id", UUID.class),
                rs.getString("student_number"),
                rs.getString("first_name"),
                rs.getString("last_name"),
                rs.getObject("attendance_date", LocalDate.class),
                rs.getString("session"),
                rs.getString("status"),
                rs.getObject("late_minutes", Integer.class),
                rs.getBoolean("is_justified"),
                rs.getString("justification"),
                rs.getObject("recorded_at", java.time.OffsetDateTime.class)), enrollmentId);
    }

    @Transactional
    public UUID record(AttendanceRequest request, UUID actorId, boolean teacherOnly) {
        validateSession(request.session());
        String status = request.status().trim().toUpperCase();
        if (!List.of("PRESENT", "ABSENT", "LATE").contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Statut de présence non reconnu.");
        }
        if ("LATE".equals(status) && (request.lateMinutes() == null || request.lateMinutes() <= 0)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La durée du retard doit être supérieure à zéro minute.");
        }
        if (!"LATE".equals(status) && request.lateMinutes() != null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La durée du retard ne s'applique qu'au statut LATE.");
        }
        if (request.justified() && (!List.of("ABSENT", "LATE").contains(status)
                || request.justification() == null || request.justification().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Une justification renseignée est obligatoire pour justifier une absence ou un retard.");
        }
        EnrollmentContext context = enrollmentContext(request.enrollmentId());
        enforceTeacherScope(context, actorId, teacherOnly);
        try {
            UUID id = jdbc.query("""
                    INSERT INTO attendance_record (
                        enrollment_id, attendance_date, session, status, late_minutes,
                        is_justified, justification, recorded_by
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    ON CONFLICT (enrollment_id, attendance_date, session)
                    DO UPDATE SET
                        status = EXCLUDED.status,
                        late_minutes = EXCLUDED.late_minutes,
                        is_justified = EXCLUDED.is_justified,
                        justification = EXCLUDED.justification,
                        recorded_by = EXCLUDED.recorded_by,
                        updated_at = now()
                    RETURNING id
                    """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null,
                    request.enrollmentId(), request.attendanceDate(), request.session().trim().toUpperCase(),
                    status, request.lateMinutes(), request.justified(),
                    request.justification() == null ? null : request.justification().trim(), actorId);
            audit(actorId, "ATTENDANCE_RECORDED", id,
                    "enrollment=" + request.enrollmentId() + ", date=" + request.attendanceDate()
                            + ", session=" + request.session() + ", status=" + status);
            return id;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Présence non enregistrée : vérifiez l'inscription, la date et l'état de l'année scolaire.");
        }
    }

    @Transactional(readOnly = true)
    public List<DisciplineIncidentSummary> listIncidents(UUID academicYearId, UUID schoolClassId) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM school_class
                               WHERE id = ? AND academic_year_id = ?)
                """, Boolean.class, schoolClassId, academicYearId);
        if (!Boolean.TRUE.equals(exists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Classe introuvable dans l'année scolaire demandée.");
        }
        return jdbc.query("""
                SELECT di.id, e.id AS enrollment_id, st.student_number, st.first_name, st.last_name,
                       di.incident_date, di.incident_type, di.description, di.measure_taken,
                       di.start_date, di.end_date, di.guardian_notified, di.status,
                       di.recorded_at, di.review_comment
                  FROM discipline_incident di
                  JOIN enrollment e ON e.id = di.enrollment_id
                  JOIN student st ON st.id = e.student_id
                 WHERE e.academic_year_id = ? AND e.school_class_id = ?
                 ORDER BY di.incident_date DESC, lower(st.last_name), lower(st.first_name)
                """, (rs, row) -> new DisciplineIncidentSummary(
                rs.getObject("id", UUID.class),
                rs.getObject("enrollment_id", UUID.class),
                rs.getString("student_number"),
                rs.getString("first_name"),
                rs.getString("last_name"),
                rs.getObject("incident_date", LocalDate.class),
                rs.getString("incident_type"),
                rs.getString("description"),
                rs.getString("measure_taken"),
                rs.getObject("start_date", LocalDate.class),
                rs.getObject("end_date", LocalDate.class),
                rs.getBoolean("guardian_notified"),
                rs.getString("status"),
                rs.getObject("recorded_at", java.time.OffsetDateTime.class),
                rs.getString("review_comment")), academicYearId, schoolClassId);
    }

    @Transactional
    public UUID createIncident(DisciplineIncidentRequest request, UUID actorId) {
        String type = request.incidentType().trim().toUpperCase();
        if (!List.of("OBSERVATION", "WARNING", "TEMPORARY_EXCLUSION", "OTHER").contains(type)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Type d'incident non reconnu.");
        }
        if ("TEMPORARY_EXCLUSION".equals(type)
                && (request.startDate() == null || request.endDate() == null)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Une mesure d'exclusion temporaire doit comporter une date de début et une date de fin.");
        }
        if (request.startDate() != null && request.endDate() != null
                && request.endDate().isBefore(request.startDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La date de fin ne peut pas précéder la date de début.");
        }
        if (request.guardianNotified()
                && (request.guardianNotificationNote() == null
                    || request.guardianNotificationNote().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Précisez le mode ou le contenu de l'information transmise au responsable légal.");
        }
        EnrollmentContext enrollment = enrollmentContext(request.enrollmentId());
        if (!"ACTIVE".equals(enrollment.enrollmentStatus()) || !"OPEN".equals(enrollment.yearStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Un incident ne peut être enregistré que pour une inscription active pendant une année scolaire ouverte.");
        }
        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO discipline_incident (
                        enrollment_id, incident_date, incident_type, description, measure_taken,
                        start_date, end_date, guardian_notified, guardian_notification_note,
                        recorded_by
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                    RETURNING id
                    """, UUID.class, request.enrollmentId(), request.incidentDate(), type,
                    request.description().trim(),
                    request.measureTaken() == null ? null : request.measureTaken().trim(),
                    request.startDate(), request.endDate(), request.guardianNotified(),
                    request.guardianNotificationNote() == null ? null
                            : request.guardianNotificationNote().trim(), actorId);
            audit(actorId, "DISCIPLINE_INCIDENT_RECORDED", id,
                    "enrollment=" + request.enrollmentId() + ", type=" + type);
            return id;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Incident non enregistré : vérifiez l'inscription et les dates de la mesure.");
        }
    }

    @Transactional
    public void reviewIncident(UUID incidentId, DisciplineReviewRequest request, UUID reviewerId) {
        String status = request.status().trim().toUpperCase();
        if (!List.of("REVIEWED", "CANCELLED").contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le statut doit être REVIEWED ou CANCELLED.");
        }
        int changed = jdbc.update("""
                UPDATE discipline_incident
                   SET status = ?, reviewed_by = ?, reviewed_at = now(), review_comment = ?
                 WHERE id = ? AND status = 'RECORDED'
                """, status, reviewerId, request.comment().trim(), incidentId);
        if (changed == 0) {
            Boolean exists = jdbc.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM discipline_incident WHERE id = ?)",
                    Boolean.class, incidentId);
            if (!Boolean.TRUE.equals(exists)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Incident disciplinaire introuvable.");
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cet incident a déjà été examiné ou annulé.");
        }
        audit(reviewerId, "DISCIPLINE_INCIDENT_" + status, incidentId, request.comment().trim());
    }

    private EnrollmentContext enrollmentContext(UUID enrollmentId) {
        EnrollmentContext context = jdbc.query("""
                SELECT e.school_class_id, e.academic_year_id, e.status,
                       ay.status AS year_status
                  FROM enrollment e
                  JOIN academic_year ay ON ay.id = e.academic_year_id
                 WHERE e.id = ?
                """, rs -> rs.next() ? new EnrollmentContext(
                rs.getObject("school_class_id", UUID.class),
                rs.getObject("academic_year_id", UUID.class),
                rs.getString("status"), rs.getString("year_status")) : null, enrollmentId);
        if (context == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Inscription introuvable.");
        }
        return context;
    }

    private void enforceTeacherClassScope(UUID schoolClassId, UUID academicYearId,
                                           UUID actorId, boolean teacherOnly) {
        if (!teacherOnly) return;
        Boolean assigned = jdbc.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM teacher_assignment
                     WHERE teacher_user_id = ? AND school_class_id = ?
                       AND academic_year_id = ? AND is_active = TRUE
                )
                """, Boolean.class, actorId, schoolClassId, academicYearId);
        if (!Boolean.TRUE.equals(assigned)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Vous ne pouvez consulter que les classes auxquelles vous êtes affecté.");
        }
    }

    private void enforceTeacherScope(EnrollmentContext context, UUID actorId, boolean teacherOnly) {
        if (!teacherOnly) return;
        Boolean assigned = jdbc.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM teacher_assignment
                     WHERE teacher_user_id = ? AND school_class_id = ?
                       AND academic_year_id = ? AND is_active = TRUE
                )
                """, Boolean.class, actorId, context.schoolClassId(), context.academicYearId());
        if (!Boolean.TRUE.equals(assigned)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Vous ne pouvez consulter que les classes auxquelles vous êtes affecté.");
        }
    }

    private void validateSession(String session) {
        if (session == null || !List.of("MORNING", "AFTERNOON").contains(session.trim().toUpperCase())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La séance doit être MORNING ou AFTERNOON.");
        }
    }

    private void audit(UUID actorId, String action, UUID entityId, String detail) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'SCHOOL_LIFE', ?, jsonb_build_object('detail', ?))
                """, actorId, action, entityId.toString(), detail);
    }

    private record EnrollmentContext(UUID schoolClassId, UUID academicYearId,
                                     String enrollmentStatus, String yearStatus) {}
}
