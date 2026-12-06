package ml.astraschool.service;

import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.students.SchoolClassOption;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class SchoolClassQueryService {
    private final JdbcTemplate jdbc;

    public SchoolClassQueryService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<SchoolClassOption> list(UUID academicYearId) {
        return jdbc.query("""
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
                 ORDER BY cl.display_order, ser.code NULLS FIRST, sc.name
                """, (rs, row) -> new SchoolClassOption(
                rs.getObject("id", UUID.class),
                rs.getObject("academic_year_id", UUID.class),
                rs.getString("name"),
                rs.getString("class_level_code"),
                rs.getString("class_level_label"),
                rs.getInt("display_order"),
                rs.getString("series_code"),
                rs.getString("series_label"),
                rs.getObject("capacity", Integer.class),
                rs.getInt("active_count")
        ), academicYearId);
    }
}
