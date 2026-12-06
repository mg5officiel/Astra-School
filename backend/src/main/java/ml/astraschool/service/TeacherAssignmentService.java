package ml.astraschool.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.pedagogy.TeacherAssignmentRequest;
import ml.astraschool.dto.pedagogy.TeacherAssignmentSummary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class TeacherAssignmentService {
    private final JdbcTemplate jdbc;

    public TeacherAssignmentService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<TeacherAssignmentSummary> list(UUID academicYearId, UUID schoolClassId, UUID teacherUserId) {
        Boolean yearExists = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM academic_year WHERE id = ?)",
                Boolean.class, academicYearId);
        if (!Boolean.TRUE.equals(yearExists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }

        String sql = """
                SELECT ta.id, ta.academic_year_id, ta.school_class_id, sc.name AS class_name,
                       ta.subject_id, s.name AS subject_name, ta.teacher_user_id,
                       concat(u.first_name, ' ', u.last_name) AS teacher_name,
                       ta.weekly_hours, ta.is_active
                  FROM teacher_assignment ta
                  JOIN school_class sc ON sc.id = ta.school_class_id
                  JOIN subject s ON s.id = ta.subject_id
                  JOIN app_user u ON u.id = ta.teacher_user_id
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
        sql += " ORDER BY sc.name, s.name, teacher_name";

        return jdbc.query(sql, (rs, row) -> new TeacherAssignmentSummary(
                rs.getObject("id", UUID.class),
                rs.getObject("academic_year_id", UUID.class),
                rs.getObject("school_class_id", UUID.class),
                rs.getString("class_name"),
                rs.getObject("subject_id", UUID.class),
                rs.getString("subject_name"),
                rs.getObject("teacher_user_id", UUID.class),
                rs.getString("teacher_name"),
                rs.getBigDecimal("weekly_hours"),
                rs.getBoolean("is_active")), args.toArray());
    }

    @Transactional
    public UUID create(TeacherAssignmentRequest request, UUID actorId) {
        String yearStatus = jdbc.query(
                "SELECT status FROM academic_year WHERE id = ?",
                rs -> rs.next() ? rs.getString(1) : null,
                request.academicYearId());
        if (yearStatus == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }
        if ("CLOSED".equals(yearStatus)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible de créer une affectation dans une année clôturée.");
        }

        Boolean classMatchesYear = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM school_class
                              WHERE id = ? AND academic_year_id = ? AND is_active = TRUE)
                """, Boolean.class, request.schoolClassId(), request.academicYearId());
        if (!Boolean.TRUE.equals(classMatchesYear)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La classe est introuvable, inactive ou ne correspond pas à l'année scolaire.");
        }

        Boolean subjectActive = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM subject WHERE id = ? AND is_active = TRUE)",
                Boolean.class, request.subjectId());
        if (!Boolean.TRUE.equals(subjectActive)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Matière introuvable ou inactive.");
        }

        Boolean eligibleTeacher = jdbc.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM app_user u
                    JOIN user_role ur ON ur.user_id = u.id
                    JOIN app_role r ON r.id = ur.role_id
                    WHERE u.id = ? AND u.is_enabled = TRUE AND r.code = 'ENSEIGNANT'
                )
                """, Boolean.class, request.teacherUserId());
        if (!Boolean.TRUE.equals(eligibleTeacher)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le compte doit être actif et posséder le rôle ENSEIGNANT.");
        }

        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO teacher_assignment (
                        academic_year_id, school_class_id, subject_id, teacher_user_id, weekly_hours
                    ) VALUES (?, ?, ?, ?, ?)
                    RETURNING id
                    """, UUID.class, request.academicYearId(), request.schoolClassId(),
                    request.subjectId(), request.teacherUserId(), request.weeklyHours());
            audit(actorId, "TEACHER_ASSIGNMENT_CREATED", id,
                    request.schoolClassId() + ":" + request.subjectId() + ":" + request.teacherUserId());
            return id;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cette affectation existe déjà ou ne respecte pas les règles de cohérence.");
        }
    }

    @Transactional
    public void deactivate(UUID assignmentId, UUID actorId) {
        int changed = jdbc.update("""
                UPDATE teacher_assignment
                   SET is_active = FALSE, updated_at = now()
                 WHERE id = ? AND is_active = TRUE
                """, assignmentId);
        if (changed == 0) {
            Boolean exists = jdbc.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM teacher_assignment WHERE id = ?)",
                    Boolean.class, assignmentId);
            if (!Boolean.TRUE.equals(exists)) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Affectation introuvable.");
            }
            return;
        }
        audit(actorId, "TEACHER_ASSIGNMENT_DEACTIVATED", assignmentId, "Affectation désactivée");
    }

    private void audit(UUID actorId, String action, UUID entityId, String detail) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'TEACHER_ASSIGNMENT', ?, jsonb_build_object('detail', ?))
                """, actorId, action, entityId.toString(), detail);
    }
}
