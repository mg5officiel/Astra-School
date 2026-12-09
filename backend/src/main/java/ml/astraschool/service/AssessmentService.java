package ml.astraschool.service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.pedagogy.AssessmentRequest;
import ml.astraschool.dto.pedagogy.AssessmentSummary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AssessmentService {
    private final JdbcTemplate jdbc;

    public AssessmentService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<AssessmentSummary> list(
            UUID academicYearId, UUID schoolClassId, UUID teacherUserId) {
        Boolean yearExists = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM academic_year WHERE id = ?)",
                Boolean.class, academicYearId);
        if (!Boolean.TRUE.equals(yearExists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }

        String sql = """
                SELECT a.id, a.teacher_assignment_id, ta.academic_year_id,
                       ta.school_class_id, sc.name AS class_name,
                       ta.subject_id, s.name AS subject_name, ta.teacher_user_id,
                       a.school_period_id, sp.label AS period_label, a.title,
                       a.assessment_type, a.assessment_date, a.max_score,
                       a.coefficient, a.status
                  FROM assessment a
                  JOIN teacher_assignment ta ON ta.id = a.teacher_assignment_id
                  JOIN school_class sc ON sc.id = ta.school_class_id
                  JOIN subject s ON s.id = ta.subject_id
                  JOIN school_period sp ON sp.id = a.school_period_id
                 WHERE ta.academic_year_id = ?
                """;
        List<Object> args = new ArrayList<>();
        args.add(academicYearId);
        if (schoolClassId != null) {
            sql += " AND ta.school_class_id = ?";
            args.add(schoolClassId);
        }
        if (teacherUserId != null) {
            sql += " AND ta.teacher_user_id = ?";
            args.add(teacherUserId);
        }
        sql += " ORDER BY a.assessment_date DESC, sc.name, s.name, a.title";

        return jdbc.query(sql, (rs, row) -> new AssessmentSummary(
                rs.getObject("id", UUID.class),
                rs.getObject("teacher_assignment_id", UUID.class),
                rs.getObject("academic_year_id", UUID.class),
                rs.getObject("school_class_id", UUID.class),
                rs.getString("class_name"),
                rs.getObject("subject_id", UUID.class),
                rs.getString("subject_name"),
                rs.getObject("teacher_user_id", UUID.class),
                rs.getObject("school_period_id", UUID.class),
                rs.getString("period_label"),
                rs.getString("title"),
                rs.getString("assessment_type"),
                rs.getObject("assessment_date", LocalDate.class),
                rs.getBigDecimal("max_score"),
                rs.getBigDecimal("coefficient"),
                rs.getString("status")), args.toArray());
    }

    @Transactional
    public UUID create(AssessmentRequest request, UUID actorId) {
        AssignmentState assignment = jdbc.query("""
                SELECT ta.academic_year_id, ta.is_active, ay.status AS year_status
                  FROM teacher_assignment ta
                  JOIN academic_year ay ON ay.id = ta.academic_year_id
                 WHERE ta.id = ?
                 FOR UPDATE OF ta, ay
                """, rs -> rs.next() ? new AssignmentState(
                rs.getObject("academic_year_id", UUID.class),
                rs.getBoolean("is_active"),
                rs.getString("year_status")) : null, request.teacherAssignmentId());

        if (assignment == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Affectation pédagogique introuvable.");
        }
        if (!assignment.active()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Cette affectation est désactivée.");
        }
        if ("CLOSED".equals(assignment.yearStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible de créer une évaluation dans une année clôturée.");
        }

        PeriodState period = jdbc.query("""
                SELECT academic_year_id, start_date, end_date, status
                  FROM school_period WHERE id = ? FOR UPDATE
                """, rs -> rs.next() ? new PeriodState(
                rs.getObject("academic_year_id", UUID.class),
                rs.getObject("start_date", LocalDate.class),
                rs.getObject("end_date", LocalDate.class),
                rs.getString("status")) : null, request.schoolPeriodId());

        if (period == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Période scolaire introuvable.");
        }
        if (!assignment.academicYearId().equals(period.academicYearId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "L'affectation et la période doivent appartenir à la même année scolaire.");
        }
        if ("CLOSED".equals(period.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible de créer une évaluation dans une période clôturée.");
        }
        if (request.assessmentDate().isBefore(period.startDate())
                || request.assessmentDate().isAfter(period.endDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La date de l'évaluation doit être comprise dans la période sélectionnée.");
        }

        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO assessment (
                        teacher_assignment_id, school_period_id, title, assessment_type,
                        assessment_date, max_score, coefficient, created_by
                    ) VALUES (?, ?, trim(?), ?, ?, ?, ?, ?)
                    RETURNING id
                    """, UUID.class, request.teacherAssignmentId(), request.schoolPeriodId(),
                    request.title(), request.assessmentType(), request.assessmentDate(),
                    request.maxScore(), request.coefficient(), actorId);
            audit(actorId, "ASSESSMENT_CREATED", id, request.title());
            return id;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Évaluation non créée : vérifiez l'affectation, la période, la date et le barème.");
        }
    }

    @Transactional
    public void changeStatus(UUID assessmentId, String requestedStatus, UUID actorId) {
        AssessmentState current;
        try {
            current = jdbc.queryForObject("""
                    SELECT a.status, ta.is_active AS assignment_active,
                           sp.status AS period_status, ay.status AS year_status
                      FROM assessment a
                      JOIN teacher_assignment ta ON ta.id = a.teacher_assignment_id
                      JOIN school_period sp ON sp.id = a.school_period_id
                      JOIN academic_year ay ON ay.id = ta.academic_year_id
                     WHERE a.id = ?
                     FOR UPDATE OF a, ta, sp, ay
                    """, (rs, row) -> new AssessmentState(
                    rs.getString("status"), rs.getBoolean("assignment_active"),
                    rs.getString("period_status"), rs.getString("year_status")), assessmentId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Évaluation introuvable.");
        }

        if (current.status().equals(requestedStatus)) return;
        boolean opening = "DRAFT".equals(current.status()) && "OPEN".equals(requestedStatus);
        boolean closing = "OPEN".equals(current.status()) && "CLOSED".equals(requestedStatus);
        if (!opening && !closing) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Transition impossible. Une évaluation suit le cycle BROUILLON → OUVERTE → CLÔTURÉE.");
        }
        if (opening && (!current.assignmentActive()
                || !"OPEN".equals(current.periodStatus())
                || !"OPEN".equals(current.yearStatus()))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Pour ouvrir l'évaluation, l'affectation doit être active et la période ainsi que l'année doivent être ouvertes.");
        }

        try {
            jdbc.update("UPDATE assessment SET status = ?, updated_at = now() WHERE id = ?",
                    requestedStatus, assessmentId);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le changement de statut ne respecte pas les règles pédagogiques.");
        }
        audit(actorId, "ASSESSMENT_STATUS_CHANGED", assessmentId,
                current.status() + " -> " + requestedStatus);
    }

    private void audit(UUID actorId, String action, UUID entityId, String detail) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'ASSESSMENT', ?, jsonb_build_object('detail', ?))
                """, actorId, action, entityId.toString(), detail);
    }

    private record AssignmentState(UUID academicYearId, boolean active, String yearStatus) {}
    private record PeriodState(UUID academicYearId, LocalDate startDate, LocalDate endDate, String status) {}
    private record AssessmentState(String status, boolean assignmentActive,
                                   String periodStatus, String yearStatus) {}
}
