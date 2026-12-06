package ml.astraschool.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ml.astraschool.dto.pedagogy.GradingPolicyRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GradingService {
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public GradingService(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> policy(UUID academicYearId) {
        Boolean yearExists = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM academic_year WHERE id = ?)",
                Boolean.class, academicYearId);
        if (!Boolean.TRUE.equals(yearExists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }
        return jdbc.query("""
                SELECT academic_year_id, grade_scale, rounding_scale, rounding_mode,
                       missing_grade_policy, minimum_subject_count
                  FROM grading_policy WHERE academic_year_id = ?
                """, rs -> {
            if (!rs.next()) {
                Map<String, Object> defaults = new LinkedHashMap<>();
                defaults.put("academicYearId", academicYearId);
                defaults.put("gradeScale", new BigDecimal("20.00"));
                defaults.put("roundingScale", 2);
                defaults.put("roundingMode", "HALF_UP");
                defaults.put("missingGradePolicy", "EXCLUDE");
                defaults.put("minimumSubjectCount", 1);
                defaults.put("configured", false);
                return defaults;
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("academicYearId", rs.getObject("academic_year_id", UUID.class));
            result.put("gradeScale", rs.getBigDecimal("grade_scale"));
            result.put("roundingScale", rs.getInt("rounding_scale"));
            result.put("roundingMode", rs.getString("rounding_mode"));
            result.put("missingGradePolicy", rs.getString("missing_grade_policy"));
            result.put("minimumSubjectCount", rs.getInt("minimum_subject_count"));
            result.put("configured", true);
            return result;
        }, academicYearId);
    }

    @Transactional
    public void savePolicy(GradingPolicyRequest request, UUID actorId) {
        String yearStatus = jdbc.query("""
                SELECT status FROM academic_year WHERE id = ? FOR UPDATE
                """, rs -> rs.next() ? rs.getString(1) : null, request.academicYearId());
        if (yearStatus == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }
        if ("CLOSED".equals(yearStatus)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Les règles de calcul d'une année clôturée sont immuables.");
        }
        Boolean published = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM report_card
                               WHERE academic_year_id = ? AND status = 'PUBLISHED')
                """, Boolean.class, request.academicYearId());
        if (Boolean.TRUE.equals(published)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Les règles ne peuvent plus être modifiées après la publication d'un bulletin de cette année.");
        }

        jdbc.update("""
                INSERT INTO grading_policy (
                    academic_year_id, grade_scale, rounding_scale, rounding_mode,
                    missing_grade_policy, minimum_subject_count
                ) VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (academic_year_id) DO UPDATE SET
                    grade_scale = EXCLUDED.grade_scale,
                    rounding_scale = EXCLUDED.rounding_scale,
                    rounding_mode = EXCLUDED.rounding_mode,
                    missing_grade_policy = EXCLUDED.missing_grade_policy,
                    minimum_subject_count = EXCLUDED.minimum_subject_count,
                    updated_at = now()
                """, request.academicYearId(), request.gradeScale(), request.roundingScale(),
                request.roundingMode(), request.missingGradePolicy(), request.minimumSubjectCount());

        audit(actorId, "GRADING_POLICY_SAVED", request.academicYearId(),
                "scale=" + request.gradeScale() + ", rounding=" + request.roundingMode()
                        + ", missing=" + request.missingGradePolicy());
    }

    @Transactional(readOnly = true)
    public Map<String, Object> preview(UUID enrollmentId, UUID periodId) {
        Calculation calculation = calculate(enrollmentId, periodId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("enrollmentId", enrollmentId);
        result.put("academicYearId", calculation.academicYearId());
        result.put("schoolClassId", calculation.schoolClassId());
        result.put("student", calculation.student());
        result.put("className", calculation.className());
        result.put("period", calculation.period());
        result.put("gradeScale", calculation.gradeScale());
        result.put("generalAverage", calculation.generalAverage());
        result.put("subjectsCounted", calculation.subjectsCounted());
        result.put("subjectsExpected", calculation.subjectsExpected());
        result.put("pendingGrades", calculation.pendingGrades());
        result.put("subjects", calculation.subjects());
        result.put("publishable", calculation.publishable());
        result.put("publicationBlockers", calculation.blockers());
        return result;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getPublished(UUID reportCardId) {
        return jdbc.query("""
                SELECT id, enrollment_id, school_period_id, academic_year_id, status,
                       grade_scale, general_average, header_snapshot::text AS header_snapshot,
                       content_snapshot::text AS content_snapshot, published_by, published_at
                  FROM report_card WHERE id = ?
                """, rs -> {
            if (!rs.next()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bulletin introuvable.");
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("id", rs.getObject("id", UUID.class));
            result.put("enrollmentId", rs.getObject("enrollment_id", UUID.class));
            result.put("schoolPeriodId", rs.getObject("school_period_id", UUID.class));
            result.put("academicYearId", rs.getObject("academic_year_id", UUID.class));
            result.put("status", rs.getString("status"));
            result.put("gradeScale", rs.getBigDecimal("grade_scale"));
            result.put("generalAverage", rs.getBigDecimal("general_average"));
            result.put("headerSnapshot", rs.getString("header_snapshot"));
            result.put("contentSnapshot", rs.getString("content_snapshot"));
            result.put("publishedBy", rs.getObject("published_by", UUID.class));
            result.put("publishedAt", rs.getObject("published_at", java.time.OffsetDateTime.class));
            return result;
        }, reportCardId);
    }

    @Transactional
    public UUID publish(UUID enrollmentId, UUID periodId, UUID actorId) {
        UUID academicYearId = jdbc.query("""
                SELECT academic_year_id FROM enrollment WHERE id = ?
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, enrollmentId);
        if (academicYearId == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Inscription introuvable.");
        }
        jdbc.query("SELECT id FROM academic_year WHERE id = ? FOR UPDATE",
                rs -> rs.next(), academicYearId);
        jdbc.query("SELECT id FROM grading_policy WHERE academic_year_id = ? FOR UPDATE",
                rs -> rs.next(), academicYearId);
        Calculation calculation = calculate(enrollmentId, periodId);
        if (!calculation.publishable()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    String.join(" ", calculation.blockers()));
        }
        if (!"CLOSED".equals(calculation.periodStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La période doit être clôturée avant la publication du bulletin.");
        }

        Map<String, Object> header = jdbc.query("""
                SELECT name, slogan, logo_path, address, phone, email,
                       academy_name, cap_name, country, additional_information
                  FROM establishment_profile WHERE id = 1
                """, rs -> {
            if (!rs.next()) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La fiche de l'établissement doit être configurée avant de publier un bulletin.");
            }
            Map<String, Object> values = new LinkedHashMap<>();
            values.put("name", rs.getString("name"));
            values.put("slogan", rs.getString("slogan"));
            values.put("logoPath", rs.getString("logo_path"));
            values.put("address", rs.getString("address"));
            values.put("phone", rs.getString("phone"));
            values.put("email", rs.getString("email"));
            values.put("academyName", rs.getString("academy_name"));
            values.put("capName", rs.getString("cap_name"));
            values.put("country", rs.getString("country"));
            values.put("additionalInformation", rs.getString("additional_information"));
            return values;
        });

        Map<String, Object> content = new LinkedHashMap<>();
        content.put("student", calculation.student());
        content.put("className", calculation.className());
        content.put("period", calculation.period());
        content.put("gradeScale", calculation.gradeScale());
        content.put("generalAverage", calculation.generalAverage());
        content.put("subjectsCounted", calculation.subjectsCounted());
        content.put("subjectsExpected", calculation.subjectsExpected());
        content.put("subjects", calculation.subjects());
        content.put("calculationMethod", "MOYENNE_PONDEREE_PAR_COEFFICIENTS_DES_EVALUATIONS_ET_MATIERES");
        try {
            UUID reportCardId = jdbc.queryForObject("""
                    INSERT INTO report_card (
                        enrollment_id, school_period_id, academic_year_id, status,
                        grade_scale, general_average, header_snapshot, content_snapshot, published_by
                    ) VALUES (?, ?, ?, 'PUBLISHED', ?, ?, ?::jsonb, ?::jsonb, ?)
                    RETURNING id
                    """, UUID.class, enrollmentId, periodId, calculation.academicYearId(),
                    calculation.gradeScale(), calculation.generalAverage(),
                    objectMapper.writeValueAsString(header),
                    objectMapper.writeValueAsString(content), actorId);
            audit(actorId, "REPORT_CARD_PUBLISHED", reportCardId,
                    "enrollment=" + enrollmentId + ", period=" + periodId);
            return reportCardId;
        } catch (JsonProcessingException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Impossible de figer le contenu du bulletin.");
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Un bulletin a déjà été publié pour cet élève et cette période.");
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Publication refusée : vérifiez la clôture de la période et la validation de toutes les notes.");
        }
    }

    private Calculation calculate(UUID enrollmentId, UUID periodId) {
        EnrollmentContext context = jdbc.query("""
                SELECT e.academic_year_id, e.school_class_id, e.status AS enrollment_status,
                       st.student_number, st.first_name, st.last_name, sc.name AS class_name,
                       sp.label AS period_label, sp.status AS period_status,
                       sp.academic_year_id AS period_year
                  FROM enrollment e
                  JOIN student st ON st.id = e.student_id
                  JOIN school_class sc ON sc.id = e.school_class_id
                  JOIN school_period sp ON sp.id = ?
                 WHERE e.id = ?
                """, rs -> rs.next() ? new EnrollmentContext(
                rs.getObject("academic_year_id", UUID.class),
                rs.getObject("school_class_id", UUID.class),
                rs.getString("enrollment_status"),
                rs.getString("student_number"), rs.getString("first_name"),
                rs.getString("last_name"), rs.getString("class_name"),
                rs.getString("period_label"), rs.getString("period_status"),
                rs.getObject("period_year", UUID.class)) : null, periodId, enrollmentId);
        if (context == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Inscription ou période scolaire introuvable.");
        }
        if (!context.academicYearId().equals(context.periodYear())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "L'inscription et la période ne correspondent pas à la même année scolaire.");
        }
        if (!"ACTIVE".equals(context.enrollmentStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le bulletin ne peut être calculé que pour une inscription active.");
        }

        Map<String, Object> policy = policy(context.academicYearId());
        BigDecimal scale = (BigDecimal) policy.get("gradeScale");
        int scaleDigits = (Integer) policy.get("roundingScale");
        RoundingMode rounding = RoundingMode.valueOf((String) policy.get("roundingMode"));
        String missingPolicy = (String) policy.get("missingGradePolicy");
        boolean configured = Boolean.TRUE.equals(policy.get("configured"));
        int minSubjects = (Integer) policy.get("minimumSubjectCount");

        List<Map<String, Object>> subjects = jdbc.query("""
                SELECT s.id AS subject_id, s.code AS subject_code, s.name AS subject_name,
                       csc.coefficient AS subject_coefficient,
                       COUNT(g.id) FILTER (WHERE g.status = 'VALIDATED') AS validated_count,
                       COUNT(g.id) FILTER (WHERE g.status <> 'VALIDATED') AS pending_count,
                       CASE WHEN SUM(a.coefficient) FILTER (WHERE g.status = 'VALIDATED') > 0
                            THEN SUM((g.score / a.max_score) * ? * a.coefficient)
                                 FILTER (WHERE g.status = 'VALIDATED')
                                 / SUM(a.coefficient) FILTER (WHERE g.status = 'VALIDATED')
                            ELSE NULL END AS subject_average
                  FROM class_subject_coefficient csc
                  JOIN subject s ON s.id = csc.subject_id
                  LEFT JOIN teacher_assignment ta
                    ON ta.academic_year_id = csc.academic_year_id
                   AND ta.school_class_id = csc.school_class_id
                   AND ta.subject_id = csc.subject_id
                  LEFT JOIN assessment a
                    ON a.teacher_assignment_id = ta.id
                   AND a.school_period_id = ?
                  LEFT JOIN student_grade g
                    ON g.assessment_id = a.id AND g.enrollment_id = ?
                 WHERE csc.academic_year_id = ?
                   AND csc.school_class_id = ?
                   AND csc.is_active = TRUE
                 GROUP BY s.id, s.code, s.name, csc.coefficient
                 ORDER BY s.name
                """, (rs, row) -> {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("subjectId", rs.getObject("subject_id", UUID.class));
            item.put("subjectCode", rs.getString("subject_code"));
            item.put("subjectName", rs.getString("subject_name"));
            item.put("coefficient", rs.getBigDecimal("subject_coefficient"));
            item.put("validatedAssessments", rs.getLong("validated_count"));
            item.put("pendingGrades", rs.getLong("pending_count"));
            item.put("average", rs.getBigDecimal("subject_average"));
            return item;
        }, scale, periodId, enrollmentId, context.academicYearId(), context.schoolClassId());

        BigDecimal weightedTotal = BigDecimal.ZERO;
        BigDecimal coefficientTotal = BigDecimal.ZERO;
        int counted = 0;
        int pending = 0;
        List<String> blockers = new ArrayList<>();
        if (!configured) blockers.add("Configurez les règles de calcul de cette année avant de publier un bulletin.");
        for (Map<String, Object> subject : subjects) {
            BigDecimal average = (BigDecimal) subject.get("average");
            pending += ((Number) subject.get("pendingGrades")).intValue();
            if (average == null) {
                if ("BLOCK_PUBLICATION".equals(missingPolicy)) {
                    blockers.add("Aucune note validée pour la matière " + subject.get("subjectName") + ".");
                }
                continue;
            }
            BigDecimal coefficient = (BigDecimal) subject.get("coefficient");
            average = average.setScale(scaleDigits, rounding);
            subject.put("average", average);
            subject.put("weightedPoints", average.multiply(coefficient).setScale(scaleDigits, rounding));
            weightedTotal = weightedTotal.add(average.multiply(coefficient));
            coefficientTotal = coefficientTotal.add(coefficient);
            counted++;
        }
        if (pending > 0) blockers.add("Des notes sont encore en attente de validation.");
        if (counted < minSubjects) blockers.add("Le nombre minimal de matières calculables n'est pas atteint.");
        if (coefficientTotal.signum() == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Aucun coefficient de matière actif ne permet de calculer une moyenne.");
        }
        BigDecimal general = weightedTotal.divide(coefficientTotal, scaleDigits, rounding);

        Map<String, Object> student = Map.of(
                "studentNumber", context.studentNumber(),
                "firstName", context.firstName(),
                "lastName", context.lastName());
        return new Calculation(context.academicYearId(), context.schoolClassId(), student,
                context.className(), context.periodLabel(), context.periodStatus(), scale,
                general, counted, subjects.size(), pending, subjects, blockers.isEmpty(), blockers);
    }

    private void audit(UUID actorId, String action, UUID entityId, String detail) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'REPORTING', ?, jsonb_build_object('detail', ?))
                """, actorId, action, entityId.toString(), detail);
    }

    private record EnrollmentContext(
            UUID academicYearId, UUID schoolClassId, String enrollmentStatus,
            String studentNumber, String firstName, String lastName, String className,
            String periodLabel, String periodStatus, UUID periodYear) {}
    private record Calculation(
            UUID academicYearId, UUID schoolClassId, Map<String, Object> student,
            String className, String period, String periodStatus, BigDecimal gradeScale,
            BigDecimal generalAverage, int subjectsCounted, int subjectsExpected,
            int pendingGrades, List<Map<String, Object>> subjects,
            boolean publishable, List<String> blockers) {}
}
