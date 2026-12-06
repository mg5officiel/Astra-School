package ml.astraschool.service;

import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.pedagogy.GradeEntryRequest;
import ml.astraschool.dto.pedagogy.GradeSummary;
import ml.astraschool.dto.pedagogy.GradeReviewRequest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GradeService {
    private final JdbcTemplate jdbc;

    public GradeService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<GradeSummary> listForAssessment(UUID assessmentId, UUID actorId, boolean teacherOnly) {
        AssessmentGradeContext context = loadContext(assessmentId, false);
        enforceTeacherScope(context, actorId, teacherOnly);

        return jdbc.query("""
                SELECT e.id AS enrollment_id, st.student_number, st.first_name, st.last_name,
                       g.id AS grade_id, g.score, g.status, g.comment,
                       g.entered_at, g.reviewed_at
                  FROM enrollment e
                  JOIN student st ON st.id = e.student_id
                  LEFT JOIN student_grade g
                    ON g.enrollment_id = e.id AND g.assessment_id = ?
                 WHERE e.school_class_id = ?
                   AND e.academic_year_id = ?
                   AND e.status = 'ACTIVE'
                 ORDER BY lower(st.last_name), lower(st.first_name), st.student_number
                """, (rs, row) -> new GradeSummary(
                rs.getObject("enrollment_id", UUID.class),
                rs.getString("student_number"),
                rs.getString("first_name"),
                rs.getString("last_name"),
                rs.getObject("grade_id", UUID.class),
                rs.getBigDecimal("score"),
                rs.getString("status"),
                rs.getString("comment"),
                rs.getObject("entered_at", java.time.OffsetDateTime.class),
                rs.getObject("reviewed_at", java.time.OffsetDateTime.class)),
                assessmentId, context.schoolClassId(), context.academicYearId());
    }

    @Transactional
    public UUID save(UUID assessmentId, UUID enrollmentId, GradeEntryRequest request,
                     UUID actorId, boolean teacherOnly) {
        AssessmentGradeContext context = loadContext(assessmentId, true);
        enforceTeacherScope(context, actorId, teacherOnly);

        if (!context.assignmentActive() || !"OPEN".equals(context.assessmentStatus())
                || !"OPEN".equals(context.periodStatus()) || !"OPEN".equals(context.yearStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La saisie est possible uniquement pour une évaluation ouverte, dans une période et une année ouvertes, avec une affectation active.");
        }

        Boolean enrollmentMatches = jdbc.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM enrollment
                     WHERE id = ? AND school_class_id = ?
                       AND academic_year_id = ? AND status = 'ACTIVE'
                )
                """, Boolean.class, enrollmentId, context.schoolClassId(), context.academicYearId());
        if (!Boolean.TRUE.equals(enrollmentMatches)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Cet élève n'est pas inscrit dans la classe concernée pour cette année scolaire.");
        }
        if (request.score().compareTo(context.maxScore()) > 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La note ne peut pas dépasser le barème de " + context.maxScore() + ".");
        }

        try {
            UUID gradeId = jdbc.query("""
                    INSERT INTO student_grade (
                        assessment_id, enrollment_id, score, status, comment, entered_by
                    ) VALUES (?, ?, ?, 'ENTERED', ?, ?)
                    ON CONFLICT (assessment_id, enrollment_id)
                    DO UPDATE SET
                        score = EXCLUDED.score,
                        status = 'ENTERED',
                        comment = EXCLUDED.comment,
                        entered_by = EXCLUDED.entered_by,
                        entered_at = now(),
                        reviewed_by = NULL,
                        reviewed_at = NULL,
                        updated_at = now()
                    WHERE student_grade.status IN ('ENTERED', 'REJECTED')
                    RETURNING id
                    """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null,
                    assessmentId, enrollmentId, request.score(), request.comment(), actorId);
            if (gradeId == null) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Cette note a déjà été soumise ou validée. Une note soumise doit être renvoyée par le Censeur avant correction.");
            }
            audit(actorId, "GRADE_ENTERED", gradeId,
                    "assessment=" + assessmentId + ", enrollment=" + enrollmentId
                            + ", score=" + request.score());
            return gradeId;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La note n'a pas été enregistrée : vérifiez l'état de l'évaluation et l'inscription de l'élève.");
        }
    }

    @Transactional
    public int submit(UUID assessmentId, UUID actorId, boolean teacherOnly) {
        AssessmentGradeContext context = loadContext(assessmentId, true);
        enforceTeacherScope(context, actorId, teacherOnly);
        if (!context.assignmentActive() || !"OPEN".equals(context.assessmentStatus())
                || !"OPEN".equals(context.periodStatus()) || !"OPEN".equals(context.yearStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Les notes ne peuvent être soumises que pour une évaluation ouverte.");
        }

        int submitted = jdbc.update("""
                UPDATE student_grade
                   SET status = 'SUBMITTED', updated_at = now()
                 WHERE assessment_id = ? AND status = 'ENTERED'
                """, assessmentId);
        if (submitted > 0) {
            audit(actorId, "GRADES_SUBMITTED", assessmentId, "count=" + submitted);
        }
        return submitted;
    }

    @Transactional
    public void review(UUID gradeId, GradeReviewRequest request, UUID reviewerId) {
        if ("REJECTED".equals(request.status())
                && (request.comment() == null || request.comment().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Un motif est obligatoire pour rejeter une note.");
        }

        try {
            int changed = jdbc.update("""
                    UPDATE student_grade
                       SET status = ?, reviewed_by = ?, reviewed_at = now(),
                           comment = COALESCE(?, comment), updated_at = now()
                     WHERE id = ? AND status = 'SUBMITTED'
                    """, request.status(), reviewerId, request.comment(), gradeId);
            if (changed == 0) {
                Boolean exists = jdbc.queryForObject(
                        "SELECT EXISTS(SELECT 1 FROM student_grade WHERE id = ?)",
                        Boolean.class, gradeId);
                if (!Boolean.TRUE.equals(exists)) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Note introuvable.");
                }
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Seule une note soumise peut être validée ou rejetée.");
            }
            audit(reviewerId, "GRADE_" + request.status(), gradeId,
                    request.comment() == null ? "Revue pédagogique" : request.comment());
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La note ne peut pas être revue : l'évaluation doit rester ouverte.");
        }
    }

    private AssessmentGradeContext loadContext(UUID assessmentId, boolean lock) {
        String sql = """
                SELECT a.id, a.teacher_assignment_id, ta.teacher_user_id,
                       ta.school_class_id, ta.academic_year_id, ta.is_active AS assignment_active,
                       a.max_score, a.status AS assessment_status,
                       sp.status AS period_status, ay.status AS year_status
                  FROM assessment a
                  JOIN teacher_assignment ta ON ta.id = a.teacher_assignment_id
                  JOIN school_period sp ON sp.id = a.school_period_id
                  JOIN academic_year ay ON ay.id = ta.academic_year_id
                 WHERE a.id = ?
                """ + (lock ? " FOR UPDATE OF a, ta, sp, ay" : "");
        AssessmentGradeContext context = jdbc.query(sql, rs -> rs.next()
                ? new AssessmentGradeContext(
                rs.getObject("teacher_user_id", UUID.class),
                rs.getObject("school_class_id", UUID.class),
                rs.getObject("academic_year_id", UUID.class),
                rs.getBoolean("assignment_active"),
                rs.getBigDecimal("max_score"),
                rs.getString("assessment_status"),
                rs.getString("period_status"),
                rs.getString("year_status")) : null, assessmentId);
        if (context == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Évaluation introuvable.");
        }
        return context;
    }

    private void enforceTeacherScope(AssessmentGradeContext context, UUID actorId, boolean teacherOnly) {
        if (teacherOnly && !actorId.equals(context.teacherUserId())) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "Vous ne pouvez accéder qu'aux évaluations de vos propres affectations.");
        }
    }

    private void audit(UUID actorId, String action, UUID entityId, String detail) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'STUDENT_GRADE', ?, jsonb_build_object('detail', ?))
                """, actorId, action, entityId.toString(), detail);
    }

    private record AssessmentGradeContext(
            UUID teacherUserId, UUID schoolClassId, UUID academicYearId,
            boolean assignmentActive, java.math.BigDecimal maxScore,
            String assessmentStatus, String periodStatus, String yearStatus) {}
}
