package ml.astraschool.service;

import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.pedagogy.*;
import ml.astraschool.dto.students.SchoolClassOption;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PedagogyCatalogService {
    private final JdbcTemplate jdbc;

    public PedagogyCatalogService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public PedagogyReferenceData references() {
        List<ClassLevelOption> levels = jdbc.query("""
                SELECT id, code, label, display_order FROM class_level ORDER BY display_order, code
                """, (rs, n) -> new ClassLevelOption(rs.getObject("id", UUID.class),
                rs.getString("code"), rs.getString("label"), rs.getInt("display_order")));
        List<SeriesOption> series = jdbc.query("""
                SELECT id, code, label FROM series WHERE is_active = TRUE ORDER BY code
                """, (rs, n) -> new SeriesOption(rs.getObject("id", UUID.class),
                rs.getString("code"), rs.getString("label")));
        List<SubjectOption> subjects = listSubjects();
        return new PedagogyReferenceData(levels, series, subjects);
    }

    @Transactional(readOnly = true)
    public List<TeacherOption> listTeachers() {
        return jdbc.query("""
                SELECT u.id, u.username, u.first_name, u.last_name
                  FROM app_user u
                  JOIN user_role ur ON ur.user_id = u.id
                  JOIN app_role r ON r.id = ur.role_id
                 WHERE u.is_enabled = TRUE AND r.code = 'ENSEIGNANT'
                 ORDER BY u.last_name, u.first_name, u.username
                """, (rs, n) -> new TeacherOption(rs.getObject("id", UUID.class),
                rs.getString("username"), rs.getString("first_name"), rs.getString("last_name")));
    }

    @Transactional(readOnly = true)
    public List<TeacherOption> listExamSupervisors() {
        return jdbc.query("""
                SELECT DISTINCT u.id, u.username, u.first_name, u.last_name
                  FROM app_user u
                  JOIN user_role ur ON ur.user_id = u.id
                  JOIN app_role r ON r.id = ur.role_id
                 WHERE u.is_enabled = TRUE AND r.code IN ('ENSEIGNANT', 'SURVEILLANT_GENERAL')
                 ORDER BY u.last_name, u.first_name, u.username
                """, (rs, n) -> new TeacherOption(rs.getObject("id", UUID.class),
                rs.getString("username"), rs.getString("first_name"), rs.getString("last_name")));
    }

    @Transactional(readOnly = true)
    public List<SubjectOption> listSubjects() {
        return jdbc.query("""
                SELECT id, code, name FROM subject WHERE is_active = TRUE ORDER BY name, code
                """, (rs, n) -> new SubjectOption(rs.getObject("id", UUID.class),
                rs.getString("code"), rs.getString("name")));
    }

    @Transactional(readOnly = true)
    public List<SchoolClassOption> listClasses(UUID academicYearId) {
        return listClasses(academicYearId, null);
    }

    @Transactional(readOnly = true)
    public List<SchoolClassOption> listClasses(UUID academicYearId, UUID teacherUserId) {
        String sql = """
                SELECT sc.id, sc.academic_year_id, sc.name,
                       cl.code AS class_level_code, cl.label AS class_level_label,
                       cl.display_order, ser.code AS series_code, ser.label AS series_label,
                       sc.capacity,
                       (SELECT count(*) FROM enrollment e
                         WHERE e.school_class_id = sc.id AND e.status = 'ACTIVE') AS active_count
                  FROM school_class sc
                  JOIN class_level cl ON cl.id = sc.class_level_id
                  LEFT JOIN series ser ON ser.id = sc.series_id
                 WHERE sc.academic_year_id = ? AND sc.is_active = TRUE
                """;
        if (teacherUserId != null) {
            sql += """
                 AND EXISTS (
                     SELECT 1 FROM teacher_assignment ta
                      WHERE ta.academic_year_id = sc.academic_year_id
                        AND ta.school_class_id = sc.id
                        AND ta.teacher_user_id = ?
                        AND ta.is_active = TRUE
                 )
                """;
            return jdbc.query(sql + " ORDER BY cl.display_order, ser.code NULLS FIRST, sc.name",
                    (rs, row) -> new SchoolClassOption(
                            rs.getObject("id", UUID.class), rs.getObject("academic_year_id", UUID.class),
                            rs.getString("name"), rs.getString("class_level_code"), rs.getString("class_level_label"),
                            rs.getInt("display_order"), rs.getString("series_code"), rs.getString("series_label"),
                            rs.getObject("capacity", Integer.class), rs.getInt("active_count")),
                    academicYearId, teacherUserId);
        }
        return jdbc.query(sql + " ORDER BY cl.display_order, ser.code NULLS FIRST, sc.name",
                (rs, row) -> new SchoolClassOption(
                        rs.getObject("id", UUID.class), rs.getObject("academic_year_id", UUID.class),
                        rs.getString("name"), rs.getString("class_level_code"), rs.getString("class_level_label"),
                        rs.getInt("display_order"), rs.getString("series_code"), rs.getString("series_label"),
                        rs.getObject("capacity", Integer.class), rs.getInt("active_count")), academicYearId);
    }

    @Transactional
    public UUID createClass(SchoolClassCreateRequest request, UUID actorId) {
        String status = jdbc.query("SELECT status FROM academic_year WHERE id = ?",
                rs -> rs.next() ? rs.getString(1) : null, request.academicYearId());
        if (status == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        if (!"OPEN".equals(status)) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Une classe ne peut être créée que dans une année scolaire ouverte.");
        Boolean levelExists = jdbc.queryForObject("SELECT EXISTS(SELECT 1 FROM class_level WHERE id = ?)",
                Boolean.class, request.classLevelId());
        if (!Boolean.TRUE.equals(levelExists)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                "Niveau de classe inconnu.");
        if (request.seriesId() != null) {
            Boolean seriesExists = jdbc.queryForObject(
                    "SELECT EXISTS(SELECT 1 FROM series WHERE id = ? AND is_active = TRUE)",
                    Boolean.class, request.seriesId());
            if (!Boolean.TRUE.equals(seriesExists)) throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Série inconnue ou inactive.");
        }
        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO school_class(academic_year_id, class_level_id, series_id, name, capacity)
                    VALUES (?, ?, ?, trim(?), ?) RETURNING id
                    """, UUID.class, request.academicYearId(), request.classLevelId(),
                    request.seriesId(), request.name(), request.capacity());
            audit(actorId, "SCHOOL_CLASS_CREATED", id, request.name());
            return id;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Une classe portant cette identité existe déjà pour cette année.");
        }
    }

    @Transactional
    public void deactivateClass(UUID id, UUID actorId) {
        Boolean hasActiveEnrollments = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM enrollment WHERE school_class_id = ? AND status = 'ACTIVE')
                """, Boolean.class, id);
        Boolean hasActiveAssignments = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM teacher_assignment WHERE school_class_id = ? AND is_active = TRUE)
                """, Boolean.class, id);
        if (Boolean.TRUE.equals(hasActiveEnrollments) || Boolean.TRUE.equals(hasActiveAssignments))
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cette classe possède encore des inscriptions ou des affectations actives et ne peut pas être désactivée.");
        int changed = jdbc.update("""
                UPDATE school_class SET is_active = FALSE, updated_at = now()
                 WHERE id = ? AND is_active = TRUE
                """, id);
        if (changed == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Classe introuvable ou déjà inactive.");
        audit(actorId, "SCHOOL_CLASS_DEACTIVATED", id, "Classe désactivée");
    }

    @Transactional
    public UUID createSubject(SubjectCatalogRequest request, UUID actorId) {
        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO subject(code, name) VALUES (upper(trim(?)), trim(?)) RETURNING id
                    """, UUID.class, request.code(), request.name());
            audit(actorId, "SUBJECT_CREATED", id, request.code());
            return id;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce code matière existe déjà.");
        }
    }

    @Transactional
    public void updateSubject(UUID id, SubjectCatalogRequest request, UUID actorId) {
        try {
            int changed = jdbc.update("""
                    UPDATE subject SET code = upper(trim(?)), name = trim(?)
                     WHERE id = ? AND is_active = TRUE
                    """, request.code(), request.name(), id);
            if (changed == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Matière introuvable ou inactive.");
            audit(actorId, "SUBJECT_UPDATED", id, request.code());
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce code matière existe déjà.");
        }
    }

    @Transactional
    public void deactivateSubject(UUID id, UUID actorId) {
        Boolean inUse = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM teacher_assignment WHERE subject_id = ? AND is_active = TRUE)
                    OR EXISTS(SELECT 1 FROM class_subject_coefficient WHERE subject_id = ? AND is_active = TRUE)
                """, Boolean.class, id, id);
        if (Boolean.TRUE.equals(inUse)) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Cette matière est encore utilisée dans des affectations ou des coefficients actifs.");
        int changed = jdbc.update("""
                UPDATE subject SET is_active = FALSE WHERE id = ? AND is_active = TRUE
                """, id);
        if (changed == 0) throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                "Matière introuvable ou déjà inactive.");
        audit(actorId, "SUBJECT_DEACTIVATED", id, "Matière désactivée");
    }

    private void audit(UUID actorId, String action, UUID id, String detail) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'PEDAGOGY_CATALOG', ?, jsonb_build_object('detail', ?))
                """, actorId, action, id.toString(), detail);
    }
}
