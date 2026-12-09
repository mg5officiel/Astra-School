package ml.astraschool.service;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.pedagogy.SubjectCoefficientRequest;
import ml.astraschool.dto.pedagogy.SubjectCoefficientSummary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SubjectCoefficientService {
    private final JdbcTemplate jdbc;

    public SubjectCoefficientService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<SubjectCoefficientSummary> list(
            UUID academicYearId, UUID schoolClassId, UUID subjectId, UUID teacherUserId) {
        Boolean yearExists = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM academic_year WHERE id = ?)",
                Boolean.class, academicYearId);
        if (!Boolean.TRUE.equals(yearExists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }

        String sql = """
                SELECT csc.id, csc.academic_year_id, csc.school_class_id,
                       sc.name AS class_name, csc.subject_id, s.code AS subject_code,
                       s.name AS subject_name, csc.coefficient, csc.is_active
                  FROM class_subject_coefficient csc
                  JOIN school_class sc ON sc.id = csc.school_class_id
                  JOIN subject s ON s.id = csc.subject_id
                 WHERE csc.academic_year_id = ?
                """;
        List<Object> args = new ArrayList<>();
        args.add(academicYearId);
        if (schoolClassId != null) {
            sql += " AND csc.school_class_id = ?";
            args.add(schoolClassId);
        }
        if (subjectId != null) {
            sql += " AND csc.subject_id = ?";
            args.add(subjectId);
        }
        if (teacherUserId != null) {
            sql += """
                     AND EXISTS (
                         SELECT 1 FROM teacher_assignment ta
                          WHERE ta.academic_year_id = csc.academic_year_id
                            AND ta.school_class_id = csc.school_class_id
                            AND ta.subject_id = csc.subject_id
                            AND ta.teacher_user_id = ?
                            AND ta.is_active = TRUE
                     )
                    """;
            args.add(teacherUserId);
        }
        sql += " ORDER BY sc.name, s.name";

        return jdbc.query(sql, (rs, row) -> new SubjectCoefficientSummary(
                rs.getObject("id", UUID.class),
                rs.getObject("academic_year_id", UUID.class),
                rs.getObject("school_class_id", UUID.class),
                rs.getString("class_name"),
                rs.getObject("subject_id", UUID.class),
                rs.getString("subject_code"),
                rs.getString("subject_name"),
                rs.getBigDecimal("coefficient"),
                rs.getBoolean("is_active")), args.toArray());
    }

    @Transactional
    public UUID create(SubjectCoefficientRequest request, UUID actorId) {
        String yearStatus = jdbc.query(
                "SELECT status FROM academic_year WHERE id = ? FOR UPDATE",
                rs -> rs.next() ? rs.getString(1) : null,
                request.academicYearId());
        if (yearStatus == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }
        if ("CLOSED".equals(yearStatus)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible d'ajouter un coefficient dans une année clôturée.");
        }

        Boolean classMatchesYear = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM school_class
                              WHERE id = ? AND academic_year_id = ? AND is_active = TRUE)
                """, Boolean.class, request.schoolClassId(), request.academicYearId());
        if (!Boolean.TRUE.equals(classMatchesYear)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La classe doit être active et appartenir à l'année scolaire sélectionnée.");
        }

        Boolean subjectActive = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM subject WHERE id = ? AND is_active = TRUE)",
                Boolean.class, request.subjectId());
        if (!Boolean.TRUE.equals(subjectActive)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Matière introuvable ou inactive.");
        }

        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO class_subject_coefficient (
                        academic_year_id, school_class_id, subject_id, coefficient
                    ) VALUES (?, ?, ?, ?)
                    RETURNING id
                    """, UUID.class, request.academicYearId(), request.schoolClassId(),
                    request.subjectId(), request.coefficient());
            audit(actorId, "SUBJECT_COEFFICIENT_CREATED", id, request.coefficient().toPlainString());
            return id;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Un coefficient existe déjà pour cette matière, cette classe et cette année, ou les données sont incohérentes.");
        }
    }

    @Transactional
    public void update(UUID coefficientId, java.math.BigDecimal coefficient, UUID actorId) {
        try {
            int changed = jdbc.update("""
                    UPDATE class_subject_coefficient
                       SET coefficient = ?, updated_at = now()
                     WHERE id = ?
                    """, coefficient, coefficientId);
            if (changed == 0) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Coefficient introuvable.");
            }
            audit(actorId, "SUBJECT_COEFFICIENT_UPDATED", coefficientId, coefficient.toPlainString());
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce coefficient est déjà utilisé par des notes ou appartient à une année clôturée.");
        }
    }

    @Transactional
    public void deactivate(UUID coefficientId, UUID actorId) {
        try {
            int changed = jdbc.update("""
                    UPDATE class_subject_coefficient
                       SET is_active = FALSE, updated_at = now()
                     WHERE id = ? AND is_active = TRUE
                    """, coefficientId);
            if (changed == 0) {
                Boolean exists = jdbc.queryForObject(
                        "SELECT EXISTS(SELECT 1 FROM class_subject_coefficient WHERE id = ?)",
                        Boolean.class, coefficientId);
                if (!Boolean.TRUE.equals(exists)) {
                    throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Coefficient introuvable.");
                }
                return;
            }
            audit(actorId, "SUBJECT_COEFFICIENT_DEACTIVATED", coefficientId, "Coefficient désactivé");
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce coefficient est déjà utilisé par des notes ou appartient à une année clôturée.");
        }
    }

    private void audit(UUID actorId, String action, UUID entityId, String detail) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'CLASS_SUBJECT_COEFFICIENT', ?, jsonb_build_object('detail', ?))
                """, actorId, action, entityId.toString(), detail);
    }
}
