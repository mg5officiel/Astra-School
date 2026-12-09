package ml.astraschool.service;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.pedagogy.ExamAttendanceRequest;
import ml.astraschool.dto.pedagogy.ExamCancellationRequest;
import ml.astraschool.dto.pedagogy.ExamCandidateSummary;
import ml.astraschool.dto.pedagogy.ExamSessionRequest;
import ml.astraschool.dto.pedagogy.ExamSessionSummary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class ExamService {
    private final JdbcTemplate jdbc;

    public ExamService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<ExamSessionSummary> list(UUID academicYearId, UUID schoolClassId, UUID teacherUserId) {
        Boolean yearExists = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM academic_year WHERE id = ?)",
                Boolean.class, academicYearId);
        if (!Boolean.TRUE.equals(yearExists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }
        String sql = """
                SELECT es.id, a.id AS assessment_id, ta.academic_year_id, ta.school_class_id,
                       sc.name AS class_name, ta.subject_id, s.name AS subject_name,
                       ta.teacher_user_id,
                       concat(u.first_name, ' ', u.last_name) AS teacher_name,
                       a.title AS assessment_title, a.assessment_type,
                       es.room_id, tr.code AS room_code, tr.name AS room_name,
                       es.exam_date, es.start_time, es.end_time, es.status, es.instructions,
                       count(ec.id) AS candidate_count,
                       COALESCE((
                           SELECT string_agg(concat(su.first_name, ' ', su.last_name), ', '
                                             ORDER BY su.last_name, su.first_name)
                             FROM exam_session_supervisor ess
                             JOIN app_user su ON su.id = ess.supervisor_user_id
                            WHERE ess.exam_session_id = es.id
                       ), '') AS supervisors
                  FROM exam_session es
                  JOIN assessment a ON a.id = es.assessment_id
                  JOIN teacher_assignment ta ON ta.id = a.teacher_assignment_id
                  JOIN school_class sc ON sc.id = ta.school_class_id
                  JOIN subject s ON s.id = ta.subject_id
                  JOIN app_user u ON u.id = ta.teacher_user_id
                  JOIN timetable_room tr ON tr.id = es.room_id
                  LEFT JOIN exam_candidate ec ON ec.exam_session_id = es.id
                 WHERE ta.academic_year_id = ?
                   AND a.assessment_type IN ('COMPOSITION', 'EXAMEN_BLANC')
                """;
        List<Object> args = new ArrayList<>();
        args.add(academicYearId);
        if (schoolClassId != null) {
            sql += " AND ta.school_class_id = ?";
            args.add(schoolClassId);
        }
        if (teacherUserId != null) {
            sql += """
                    AND es.status IN ('PUBLISHED', 'COMPLETED')
                    AND (ta.teacher_user_id = ? OR EXISTS (
                        SELECT 1 FROM exam_session_supervisor ess
                         WHERE ess.exam_session_id = es.id
                           AND ess.supervisor_user_id = ?
                    ))
                    """;
            args.add(teacherUserId);
            args.add(teacherUserId);
        }
        sql += """
                 GROUP BY es.id, a.id, ta.academic_year_id, ta.school_class_id, sc.name,
                          ta.subject_id, s.name, ta.teacher_user_id, u.first_name, u.last_name,
                          a.title, a.assessment_type, es.room_id, tr.code, tr.name,
                          es.exam_date, es.start_time, es.end_time, es.status, es.instructions
                 ORDER BY es.exam_date, es.start_time, sc.name, s.name
                """;
        return jdbc.query(sql, (rs, row) -> new ExamSessionSummary(
                rs.getObject("id", UUID.class),
                rs.getObject("assessment_id", UUID.class),
                rs.getObject("academic_year_id", UUID.class),
                rs.getObject("school_class_id", UUID.class),
                rs.getString("class_name"),
                rs.getObject("subject_id", UUID.class),
                rs.getString("subject_name"),
                rs.getObject("teacher_user_id", UUID.class),
                rs.getString("teacher_name"),
                rs.getString("assessment_title"),
                rs.getString("assessment_type"),
                rs.getObject("room_id", UUID.class),
                rs.getString("room_code"),
                rs.getString("room_name"),
                rs.getObject("exam_date", LocalDate.class),
                rs.getObject("start_time", LocalTime.class),
                rs.getObject("end_time", LocalTime.class),
                rs.getString("status"),
                rs.getLong("candidate_count"),
                rs.getString("supervisors"),
                rs.getString("instructions")), args.toArray());
    }

    @Transactional(readOnly = true)
    public List<UUID> supervisorIds(UUID sessionId, UUID teacherUserId) {
        ensureSessionScope(sessionId, teacherUserId);
        String status = sessionStatus(sessionId);
        if (status == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Épreuve introuvable.");
        }
        return jdbc.query("""
                SELECT supervisor_user_id
                  FROM exam_session_supervisor
                 WHERE exam_session_id = ?
                 ORDER BY supervisor_user_id
                """, (rs, row) -> rs.getObject(1, UUID.class), sessionId);
    }

    @Transactional(readOnly = true)
    public List<ExamCandidateSummary> candidates(UUID sessionId, UUID teacherUserId) {
        ensureSessionScope(sessionId, teacherUserId);
        return jdbc.query("""
                SELECT ec.enrollment_id, e.enrollment_number, st.student_number,
                       st.first_name, st.last_name, ec.attendance_status, ec.attendance_note
                  FROM exam_candidate ec
                  JOIN enrollment e ON e.id = ec.enrollment_id
                  JOIN student st ON st.id = e.student_id
                 WHERE ec.exam_session_id = ?
                 ORDER BY lower(st.last_name), lower(st.first_name), st.student_number
                """, (rs, row) -> new ExamCandidateSummary(
                rs.getObject("enrollment_id", UUID.class),
                rs.getString("enrollment_number"),
                rs.getString("student_number"),
                rs.getString("first_name"),
                rs.getString("last_name"),
                rs.getString("attendance_status"),
                rs.getString("attendance_note")), sessionId);
    }

    @Transactional
    public UUID create(ExamSessionRequest request, UUID actorId) {
        validateTimeRange(request.startTime(), request.endTime());
        if (request.supervisorIds() == null || request.supervisorIds().isEmpty()
                || request.supervisorIds().stream().distinct().count() != request.supervisorIds().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Désignez au moins un surveillant et évitez les doublons.");
        }
        AssessmentContext assessment = assessment(request.assessmentId());
        if (!ExamRules.isPlanifiableType(assessment.type())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Seules les compositions et les examens blancs peuvent être planifiés.");
        }
        if ("CLOSED".equals(assessment.yearStatus()) || "CLOSED".equals(assessment.periodStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "L'année ou la période scolaire est clôturée.");
        }
        if (!List.of("DRAFT", "OPEN").contains(assessment.assessmentStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "L'évaluation doit être en brouillon ou ouverte pour être planifiée.");
        }
        Long activeCandidates = jdbc.queryForObject("""
                SELECT count(*) FROM enrollment
                 WHERE school_class_id = ? AND academic_year_id = ? AND status = 'ACTIVE'
                """, Long.class, assessment.schoolClassId(), assessment.academicYearId());
        if (activeCandidates == null || activeCandidates == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Aucun élève actif n'est inscrit dans cette classe pour constituer la liste des candidats.");
        }

        try {
            UUID sessionId = jdbc.queryForObject("""
                    INSERT INTO exam_session(
                        assessment_id, room_id, exam_date, start_time, end_time,
                        instructions, created_by
                    ) VALUES (?, ?, ?, ?, ?, ?, ?)
                    RETURNING id
                    """, UUID.class, request.assessmentId(), request.roomId(),
                    assessment.assessmentDate(), request.startTime(), request.endTime(),
                    request.instructions(), actorId);

            jdbc.update("""
                    INSERT INTO exam_candidate(exam_session_id, enrollment_id)
                    SELECT ?, e.id
                      FROM enrollment e
                     WHERE e.school_class_id = ?
                       AND e.academic_year_id = ?
                       AND e.status = 'ACTIVE'
                    """, sessionId, assessment.schoolClassId(), assessment.academicYearId());

            replaceSupervisors(sessionId, request.supervisorIds(), actorId);
            audit(actorId, "EXAM_SESSION_CREATED", sessionId,
                    "assessment=" + request.assessmentId() + ", candidates=" + candidateCount(sessionId));
            return sessionId;
        } catch (DataIntegrityViolationException ex) {
            throw conflict("Épreuve non planifiée : vérifiez la salle, sa capacité, les conflits d'horaire et les surveillants.");
        }
    }

    @Transactional
    public void update(UUID sessionId, ExamSessionRequest request, UUID actorId) {
        validateTimeRange(request.startTime(), request.endTime());
        if (request.supervisorIds() == null || request.supervisorIds().isEmpty()
                || request.supervisorIds().stream().distinct().count() != request.supervisorIds().size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Désignez au moins un surveillant et évitez les doublons.");
        }
        String status = sessionStatus(sessionId);
        if (status == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Épreuve introuvable.");
        if (!"DRAFT".equals(status)) {
            throw conflict("Seule une épreuve en brouillon peut être modifiée.");
        }
        UUID existingAssessmentId = jdbc.query("""
                SELECT assessment_id FROM exam_session WHERE id = ?
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, sessionId);
        if (!request.assessmentId().equals(existingAssessmentId)) {
            throw conflict("Une épreuve ne peut pas être rattachée à une autre évaluation après sa création.");
        }
        AssessmentContext assessment = assessment(request.assessmentId());
        if (!ExamRules.isPlanifiableType(assessment.type())
                || !List.of("DRAFT", "OPEN").contains(assessment.assessmentStatus())
                || "CLOSED".equals(assessment.yearStatus()) || "CLOSED".equals(assessment.periodStatus())) {
            throw conflict("L'évaluation ne peut pas être utilisée pour cette planification.");
        }
        try {
            int changed = jdbc.update("""
                    UPDATE exam_session
                       SET room_id = ?, exam_date = ?,
                           start_time = ?, end_time = ?, instructions = ?, updated_at = now()
                     WHERE id = ? AND status = 'DRAFT'
                    """, request.roomId(), assessment.assessmentDate(),
                    request.startTime(), request.endTime(), request.instructions(), sessionId);
            if (changed == 0) throw conflict("L'épreuve n'est plus modifiable.");
            replaceSupervisors(sessionId, request.supervisorIds(), actorId);
            audit(actorId, "EXAM_SESSION_UPDATED", sessionId, "Brouillon modifié");
        } catch (DataIntegrityViolationException ex) {
            throw conflict("Modification refusée : vérifiez la capacité, les conflits et les surveillants.");
        }
    }

    @Transactional
    public void publish(UUID sessionId, UUID actorId) {
        String status = sessionStatus(sessionId);
        if (status == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Épreuve introuvable.");
        if (!"DRAFT".equals(status)) throw conflict("Seule une épreuve en brouillon peut être publiée.");
        Long activeSupervisors = jdbc.queryForObject("""
                SELECT count(*)
                  FROM exam_session_supervisor ess
                  JOIN app_user u ON u.id = ess.supervisor_user_id
                 WHERE ess.exam_session_id = ? AND u.is_enabled = TRUE
                """, Long.class, sessionId);
        Long assignedSupervisors = jdbc.queryForObject("""
                SELECT count(*) FROM exam_session_supervisor WHERE exam_session_id = ?
                """, Long.class, sessionId);
        if (assignedSupervisors == null || assignedSupervisors == 0
                || !assignedSupervisors.equals(activeSupervisors)) {
            throw conflict("Tous les surveillants désignés doivent disposer d'un compte actif avant publication.");
        }
        try {
            int changed = jdbc.update("""
                    UPDATE exam_session
                       SET status = 'PUBLISHED', published_by = ?, published_at = now(), updated_at = now()
                     WHERE id = ? AND status = 'DRAFT'
                    """, actorId, sessionId);
            if (changed == 0) throw conflict("L'épreuve n'est plus publiable.");
            audit(actorId, "EXAM_SESSION_PUBLISHED", sessionId, "Épreuve publiée");
        } catch (DataIntegrityViolationException ex) {
            throw conflict("Publication impossible : vérifiez la capacité et les conflits d'horaire.");
        }
    }

    @Transactional
    public void complete(UUID sessionId, UUID actorId) {
        String status = sessionStatus(sessionId);
        if (status == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Épreuve introuvable.");
        if (!"PUBLISHED".equals(status)) throw conflict("Seule une épreuve publiée peut être clôturée.");
        Long pending = jdbc.queryForObject("""
                SELECT count(*) FROM exam_candidate
                 WHERE exam_session_id = ? AND attendance_status = 'REGISTERED'
                """, Long.class, sessionId);
        if (pending != null && pending > 0) {
            throw conflict("Impossible de clôturer : tous les candidats doivent avoir un statut d'émargement.");
        }
        int changed = jdbc.update("""
                UPDATE exam_session
                   SET status = 'COMPLETED', completed_by = ?, completed_at = now(), updated_at = now()
                 WHERE id = ? AND status = 'PUBLISHED'
                """, actorId, sessionId);
        if (changed == 0) throw conflict("L'épreuve n'est plus clôturable.");
        audit(actorId, "EXAM_SESSION_COMPLETED", sessionId, "Épreuve clôturée");
    }

    @Transactional
    public void cancel(UUID sessionId, ExamCancellationRequest request, UUID actorId) {
        int changed = jdbc.update("""
                UPDATE exam_session
                   SET status = 'CANCELLED', cancelled_by = ?, cancelled_at = now(),
                       cancellation_reason = ?, updated_at = now()
                 WHERE id = ? AND status IN ('DRAFT', 'PUBLISHED')
                """, actorId, request.reason().trim(), sessionId);
        if (changed == 0) {
            String status = sessionStatus(sessionId);
            if (status == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Épreuve introuvable.");
            throw conflict("Une épreuve terminée ou déjà annulée ne peut pas être annulée.");
        }
        audit(actorId, "EXAM_SESSION_CANCELLED", sessionId, request.reason().trim());
    }

    @Transactional
    public void markAttendance(UUID sessionId, UUID enrollmentId,
                               ExamAttendanceRequest request, UUID actorId,
                               boolean supervisorOnly) {
        if (supervisorOnly) {
            Boolean assigned = jdbc.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM exam_session_supervisor
                                   WHERE exam_session_id = ? AND supervisor_user_id = ?)
                    """, Boolean.class, sessionId, actorId);
            if (!Boolean.TRUE.equals(assigned)) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                        "Vous devez être désigné surveillant de cette épreuve pour faire l'émargement.");
            }
        }
        String status = request.status().trim().toUpperCase(java.util.Locale.ROOT);
        if (!ExamRules.isAttendanceStatus(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Statut admis : PRESENT, ABSENT, LATE ou EXCUSED.");
        }
        if ("EXCUSED".equals(status) && (request.note() == null || request.note().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Un motif est obligatoire pour une absence excusée.");
        }
        try {
            int changed = jdbc.update("""
                    UPDATE exam_candidate ec
                       SET attendance_status = ?, attendance_note = ?, marked_by = ?,
                           marked_at = now(), updated_at = now()
                      FROM exam_session es
                     WHERE ec.exam_session_id = es.id
                       AND ec.exam_session_id = ? AND ec.enrollment_id = ?
                       AND es.status = 'PUBLISHED'
                    """, status, request.note() == null ? null : request.note().trim(),
                    actorId, sessionId, enrollmentId);
            if (changed == 0) {
                String session = sessionStatus(sessionId);
                if (session == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Épreuve introuvable.");
                if (!"PUBLISHED".equals(session)) throw conflict("L'émargement est possible uniquement pour une épreuve publiée.");
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Candidat introuvable dans cette épreuve.");
            }
            audit(actorId, "EXAM_CANDIDATE_ATTENDANCE_MARKED", sessionId,
                    "enrollment=" + enrollmentId + ", status=" + status);
        } catch (DataIntegrityViolationException ex) {
            throw conflict("Émargement refusé : vérifiez le candidat et le statut de l'épreuve.");
        }
    }

    private AssessmentContext assessment(UUID assessmentId) {
        AssessmentContext context = jdbc.query("""
                SELECT a.assessment_type, a.assessment_date, a.status AS assessment_status,
                       ta.academic_year_id, ta.school_class_id,
                       sp.status AS period_status, ay.status AS year_status
                  FROM assessment a
                  JOIN teacher_assignment ta ON ta.id = a.teacher_assignment_id
                  JOIN school_period sp ON sp.id = a.school_period_id
                  JOIN academic_year ay ON ay.id = ta.academic_year_id
                 WHERE a.id = ?
                 FOR UPDATE OF a, ta, sp, ay
                """, rs -> rs.next() ? new AssessmentContext(
                rs.getString("assessment_type"),
                rs.getObject("assessment_date", LocalDate.class),
                rs.getString("assessment_status"),
                rs.getObject("academic_year_id", UUID.class),
                rs.getObject("school_class_id", UUID.class),
                rs.getString("period_status"),
                rs.getString("year_status")) : null, assessmentId);
        if (context == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Évaluation introuvable.");
        }
        return context;
    }

    private void replaceSupervisors(UUID sessionId, List<UUID> supervisorIds, UUID actorId) {
        jdbc.update("DELETE FROM exam_session_supervisor WHERE exam_session_id = ?", sessionId);
        for (UUID supervisorId : supervisorIds.stream().distinct().toList()) {
            jdbc.update("""
                    INSERT INTO exam_session_supervisor(exam_session_id, supervisor_user_id, assigned_by)
                    VALUES (?, ?, ?)
                    """, sessionId, supervisorId, actorId);
        }
    }

    private void ensureSessionScope(UUID sessionId, UUID teacherUserId) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM exam_session es
                    JOIN assessment a ON a.id = es.assessment_id
                    JOIN teacher_assignment ta ON ta.id = a.teacher_assignment_id
                    WHERE es.id = ? AND (? IS NULL OR
                        (es.status IN ('PUBLISHED', 'COMPLETED') AND
                         (ta.teacher_user_id = ? OR EXISTS (
                             SELECT 1 FROM exam_session_supervisor ess
                              WHERE ess.exam_session_id = es.id
                                AND ess.supervisor_user_id = ?
                         ))))
                )
                """, Boolean.class, sessionId, teacherUserId, teacherUserId, teacherUserId);
        if (!Boolean.TRUE.equals(exists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Épreuve introuvable dans votre périmètre.");
        }
    }

    private String sessionStatus(UUID sessionId) {
        return jdbc.query("""
                SELECT status FROM exam_session WHERE id = ?
                """, rs -> rs.next() ? rs.getString(1) : null, sessionId);
    }

    private long candidateCount(UUID sessionId) {
        Long count = jdbc.queryForObject(
                "SELECT count(*) FROM exam_candidate WHERE exam_session_id = ?", Long.class, sessionId);
        return count == null ? 0 : count;
    }

    private void validateTimeRange(LocalTime start, LocalTime end) {
        if (!ExamRules.hasValidTimeRange(start, end)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "L'heure de fin doit être postérieure à l'heure de début.");
        }
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }

    private void audit(UUID actorId, String action, UUID sessionId, String detail) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'EXAM_SESSION', ?, jsonb_build_object('detail', ?))
                """, actorId, action, sessionId.toString(), detail);
    }

    private record AssessmentContext(String type, LocalDate assessmentDate, String assessmentStatus,
                                     UUID academicYearId, UUID schoolClassId,
                                     String periodStatus, String yearStatus) {}
}
