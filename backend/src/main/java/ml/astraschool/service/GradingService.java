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
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM academic_year WHERE id = ?)",
                Boolean.class, academicYearId);
        if (!Boolean.TRUE.equals(exists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }
        return jdbc.query("""
                SELECT academic_year_id, grade_scale, rounding_scale, rounding_mode,
                       missing_grade_policy, minimum_subject_count,
                       classwork_weight, composition_weight
                  FROM grading_policy WHERE academic_year_id = ?
                """, rs -> {
            if (!rs.next()) {
                Map<String, Object> defaults = new LinkedHashMap<>();
                defaults.put("academicYearId", academicYearId);
                defaults.put("gradeScale", new BigDecimal("20.00"));
                defaults.put("roundingScale", 2);
                defaults.put("roundingMode", "HALF_UP");
                defaults.put("missingGradePolicy", "BLOCK_PUBLICATION");
                defaults.put("minimumSubjectCount", 1);
                defaults.put("classworkWeight", BigDecimal.ONE);
                defaults.put("compositionWeight", new BigDecimal("2.00"));
                defaults.put("configured", true);
                return defaults;
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("academicYearId", rs.getObject("academic_year_id", UUID.class));
            result.put("gradeScale", rs.getBigDecimal("grade_scale"));
            result.put("roundingScale", rs.getInt("rounding_scale"));
            result.put("roundingMode", rs.getString("rounding_mode"));
            result.put("missingGradePolicy", rs.getString("missing_grade_policy"));
            result.put("minimumSubjectCount", rs.getInt("minimum_subject_count"));
            result.put("classworkWeight", rs.getBigDecimal("classwork_weight"));
            result.put("compositionWeight", rs.getBigDecimal("composition_weight"));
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
                    "Les règles d'une année scolaire clôturée sont immuables.");
        }
        Boolean published = jdbc.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM report_card WHERE academic_year_id = ? AND status = 'PUBLISHED'
                    UNION ALL
                    SELECT 1 FROM annual_report_card WHERE academic_year_id = ? AND status = 'PUBLISHED'
                )
                """, Boolean.class, request.academicYearId(), request.academicYearId());
        if (Boolean.TRUE.equals(published)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Les règles ne peuvent plus être modifiées après la publication d'un bulletin.");
        }

        jdbc.update("""
                INSERT INTO grading_policy (
                    academic_year_id, grade_scale, rounding_scale, rounding_mode,
                    missing_grade_policy, minimum_subject_count, classwork_weight, composition_weight
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (academic_year_id) DO UPDATE SET
                    grade_scale = EXCLUDED.grade_scale,
                    rounding_scale = EXCLUDED.rounding_scale,
                    rounding_mode = EXCLUDED.rounding_mode,
                    missing_grade_policy = EXCLUDED.missing_grade_policy,
                    minimum_subject_count = EXCLUDED.minimum_subject_count,
                    classwork_weight = EXCLUDED.classwork_weight,
                    composition_weight = EXCLUDED.composition_weight,
                    updated_at = now()
                """, request.academicYearId(), request.gradeScale(), request.roundingScale(),
                request.roundingMode(), request.missingGradePolicy(), request.minimumSubjectCount(),
                request.classworkWeight(), request.compositionWeight());

        audit(actorId, "GRADING_POLICY_SAVED", request.academicYearId(),
                "scale=" + request.gradeScale() + ", classworkWeight=" + request.classworkWeight()
                        + ", compositionWeight=" + request.compositionWeight()
                        + ", rounding=" + request.roundingMode());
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
        result.put("periodType", calculation.periodType());
        result.put("gradeScale", calculation.gradeScale());
        result.put("generalAverage", calculation.generalAverage());
        result.put("subjectsCounted", calculation.subjectsCounted());
        result.put("subjectsExpected", calculation.subjectsExpected());
        result.put("pendingGrades", calculation.pendingGrades());
        result.put("subjects", calculation.subjects());
        result.put("publishable", calculation.publishable());
        result.put("publicationBlockers", calculation.blockers());
        result.put("alreadyPublished", hasQuarterlyReportCard(enrollmentId, periodId));
        result.put("establishmentConfigured", establishmentConfigured());
        result.put("formula", formulaDescription(policy(calculation.academicYearId())) + ", puis moyenne générale pondérée par les coefficients des disciplines");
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
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bulletin trimestriel introuvable.");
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
        UUID academicYearId = enrollmentYear(enrollmentId);
        lockAcademicYear(academicYearId);
        Calculation calculation = calculate(enrollmentId, periodId);
        if (!"TRIMESTER".equals(calculation.periodType())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Ce bulletin périodique doit correspondre à un trimestre.");
        }
        if (!calculation.publishable()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    String.join(" ", calculation.blockers()));
        }
        if (!"CLOSED".equals(calculation.periodStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le trimestre doit être clôturé avant la publication du bulletin.");
        }

        Map<String, Object> content = new LinkedHashMap<>();
        content.put("student", calculation.student());
        content.put("className", calculation.className());
        content.put("period", calculation.period());
        content.put("periodType", calculation.periodType());
        content.put("gradeScale", calculation.gradeScale());
        content.put("generalAverage", calculation.generalAverage());
        content.put("subjectsCounted", calculation.subjectsCounted());
        content.put("subjectsExpected", calculation.subjectsExpected());
        content.put("subjects", calculation.subjects());
        Map<String, Object> gradingPolicy = policy(academicYearId);
        content.put("classworkWeight", gradingPolicy.get("classworkWeight"));
        content.put("compositionWeight", gradingPolicy.get("compositionWeight"));
        content.put("calculationMethod", formulaDescription(gradingPolicy));
        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO report_card (
                        enrollment_id, school_period_id, academic_year_id, status,
                        grade_scale, general_average, header_snapshot, content_snapshot, published_by
                    ) VALUES (?, ?, ?, 'PUBLISHED', ?, ?, ?::jsonb, ?::jsonb, ?)
                    RETURNING id
                    """, UUID.class, enrollmentId, periodId, calculation.academicYearId(),
                    calculation.gradeScale(), calculation.generalAverage(),
                    objectMapper.writeValueAsString(establishmentHeader()),
                    objectMapper.writeValueAsString(content), actorId);
            audit(actorId, "REPORT_CARD_PUBLISHED", id,
                    "enrollment=" + enrollmentId + ", trimester=" + periodId);
            return id;
        } catch (JsonProcessingException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Impossible de figer le contenu du bulletin.");
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Un bulletin existe déjà pour cet élève et ce trimestre.");
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Publication refusée : vérifiez la clôture du trimestre et la validation des notes.");
        }
    }

    @Transactional(readOnly = true)
    public Map<String, Object> annualPreview(UUID enrollmentId) {
        AnnualCalculation calculation = calculateAnnual(enrollmentId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("enrollmentId", enrollmentId);
        result.put("academicYearId", calculation.academicYearId());
        result.put("student", calculation.student());
        result.put("className", calculation.className());
        result.put("gradeScale", calculation.gradeScale());
        result.put("generalAverage", calculation.generalAverage());
        result.put("availableTrimesters", calculation.availablePeriods());
        result.put("availableTrimesterCount", calculation.availablePeriods().size());
        result.put("expectedTrimesterCount", 3);
        result.put("yearClosed", "CLOSED".equals(calculation.yearStatus()));
        boolean alreadyPublished = hasAnnualReportCard(enrollmentId, calculation.academicYearId());
        boolean establishmentConfigured = establishmentConfigured();
        List<String> blockers = new ArrayList<>();
        if (!"CLOSED".equals(calculation.yearStatus())) blockers.add("L'année scolaire doit être clôturée.");
        if (calculation.availablePeriods().isEmpty()) blockers.add("Aucun bulletin trimestriel publié n'est disponible.");
        if (alreadyPublished) blockers.add("Un bulletin annuel est déjà publié pour cette inscription.");
        if (!establishmentConfigured) blockers.add("La fiche de l'établissement doit être configurée.");
        result.put("alreadyPublished", alreadyPublished);
        result.put("establishmentConfigured", establishmentConfigured);
        result.put("publicationBlockers", blockers);
        result.put("publishable", blockers.isEmpty());
        result.put("formula", "Somme des moyennes trimestrielles publiées disponibles / nombre de trimestres disponibles");
        return result;
    }

    @Transactional
    public UUID publishAnnual(UUID enrollmentId, UUID actorId) {
        UUID academicYearId = enrollmentYear(enrollmentId);
        lockAcademicYear(academicYearId);
        AnnualCalculation calculation = calculateAnnual(enrollmentId);
        if (!"CLOSED".equals(calculation.yearStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "L'année scolaire doit être clôturée avant la publication du bulletin annuel.");
        }
        if (calculation.availablePeriods().isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Aucun bulletin trimestriel publié n'est disponible pour calculer la moyenne annuelle.");
        }
        if (hasAnnualReportCard(enrollmentId, academicYearId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Un bulletin annuel est déjà publié pour cette inscription.");
        }
        if (!establishmentConfigured()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La fiche de l'établissement doit être configurée avant la publication du bulletin annuel.");
        }

        Map<String, Object> content = new LinkedHashMap<>();
        content.put("student", calculation.student());
        content.put("className", calculation.className());
        content.put("academicYearId", academicYearId);
        content.put("gradeScale", calculation.gradeScale());
        content.put("generalAverage", calculation.generalAverage());
        content.put("availableTrimesters", calculation.availablePeriods());
        content.put("availableTrimesterCount", calculation.availablePeriods().size());
        content.put("expectedTrimesterCount", 3);
        content.put("calculationMethod", "MOYENNE_ARITHMETIQUE_DES_SEULS_TRIMESTRES_DISPONIBLES");
        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO annual_report_card (
                        enrollment_id, academic_year_id, status, grade_scale,
                        general_average, available_trimesters, header_snapshot,
                        content_snapshot, published_by
                    ) VALUES (?, ?, 'PUBLISHED', ?, ?, ?, ?::jsonb, ?::jsonb, ?)
                    RETURNING id
                    """, UUID.class, enrollmentId, academicYearId, calculation.gradeScale(),
                    calculation.generalAverage(), calculation.availablePeriods().size(),
                    objectMapper.writeValueAsString(establishmentHeader()),
                    objectMapper.writeValueAsString(content), actorId);
            audit(actorId, "ANNUAL_REPORT_CARD_PUBLISHED", id,
                    "enrollment=" + enrollmentId + ", availableTrimesters="
                            + calculation.availablePeriods().size());
            return id;
        } catch (JsonProcessingException ex) {
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Impossible de figer le contenu du bulletin annuel.");
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Un bulletin annuel existe déjà pour cet élève et cette année.");
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Publication annuelle refusée : vérifiez la clôture de l'année et les bulletins trimestriels disponibles.");
        }
    }

    @Transactional(readOnly = true)
    public Map<String, Object> getAnnualPublished(UUID reportCardId) {
        return jdbc.query("""
                SELECT id, enrollment_id, academic_year_id, status, grade_scale,
                       general_average, available_trimesters,
                       header_snapshot::text AS header_snapshot,
                       content_snapshot::text AS content_snapshot,
                       published_by, published_at
                  FROM annual_report_card WHERE id = ?
                """, rs -> {
            if (!rs.next()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Bulletin annuel introuvable.");
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("id", rs.getObject("id", UUID.class));
            result.put("enrollmentId", rs.getObject("enrollment_id", UUID.class));
            result.put("academicYearId", rs.getObject("academic_year_id", UUID.class));
            result.put("status", rs.getString("status"));
            result.put("gradeScale", rs.getBigDecimal("grade_scale"));
            result.put("generalAverage", rs.getBigDecimal("general_average"));
            result.put("availableTrimesters", rs.getInt("available_trimesters"));
            result.put("headerSnapshot", rs.getString("header_snapshot"));
            result.put("contentSnapshot", rs.getString("content_snapshot"));
            result.put("publishedBy", rs.getObject("published_by", UUID.class));
            result.put("publishedAt", rs.getObject("published_at", java.time.OffsetDateTime.class));
            return result;
        }, reportCardId);
    }

    private Calculation calculate(UUID enrollmentId, UUID periodId) {
        EnrollmentContext context = jdbc.query("""
                SELECT e.academic_year_id, e.school_class_id, e.status AS enrollment_status,
                       st.student_number, st.first_name, st.last_name, sc.name AS class_name,
                       sp.label AS period_label, sp.status AS period_status,
                       sp.period_type, sp.academic_year_id AS period_year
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
                rs.getString("period_type"), rs.getObject("period_year", UUID.class))
                : null, periodId, enrollmentId);
        if (context == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Inscription ou trimestre scolaire introuvable.");
        }
        if (!context.academicYearId().equals(context.periodYear())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "L'inscription et le trimestre ne correspondent pas à la même année scolaire.");
        }
        if (!"ACTIVE".equals(context.enrollmentStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le bulletin ne peut être calculé que pour une inscription active.");
        }
        if (!"TRIMESTER".equals(context.periodType())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le calcul de bulletin trimestriel exige une période de type TRIMESTER.");
        }

        Map<String, Object> policy = policy(context.academicYearId());
        BigDecimal scale = (BigDecimal) policy.get("gradeScale");
        int digits = (Integer) policy.get("roundingScale");
        RoundingMode rounding = RoundingMode.valueOf((String) policy.get("roundingMode"));
        String missingPolicy = (String) policy.get("missingGradePolicy");
        int minimumSubjects = (Integer) policy.get("minimumSubjectCount");
        BigDecimal classworkWeight = (BigDecimal) policy.get("classworkWeight");
        BigDecimal compositionWeight = (BigDecimal) policy.get("compositionWeight");

        List<Map<String, Object>> subjects = jdbc.query("""
                SELECT s.id AS subject_id, s.code AS subject_code, s.name AS subject_name,
                       csc.coefficient AS subject_coefficient,
                       AVG((g.score / a.max_score) * ?)
                           FILTER (WHERE g.status = 'VALIDATED'
                               AND a.assessment_type IN ('INTERROGATION', 'DEVOIR', 'AUTRE'))
                           AS classwork_average,
                       AVG((g.score / a.max_score) * ?)
                           FILTER (WHERE g.status = 'VALIDATED'
                               AND a.assessment_type = 'COMPOSITION')
                           AS composition_average,
                       COUNT(g.id) FILTER (WHERE g.status = 'VALIDATED') AS validated_count,
                       COUNT(g.id) FILTER (WHERE g.status <> 'VALIDATED') AS pending_count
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
            item.put("classworkAverage", rs.getBigDecimal("classwork_average"));
            item.put("compositionAverage", rs.getBigDecimal("composition_average"));
            item.put("validatedAssessments", rs.getLong("validated_count"));
            item.put("pendingGrades", rs.getLong("pending_count"));
            return item;
        }, scale, scale, periodId, enrollmentId, context.academicYearId(), context.schoolClassId());

        BigDecimal weightedTotal = BigDecimal.ZERO;
        BigDecimal coefficientTotal = BigDecimal.ZERO;
        int counted = 0;
        int pending = 0;
        List<String> blockers = new ArrayList<>();
        for (Map<String, Object> subject : subjects) {
            pending += ((Number) subject.get("pendingGrades")).intValue();
            BigDecimal classAverage = (BigDecimal) subject.get("classworkAverage");
            BigDecimal compositionAverage = (BigDecimal) subject.get("compositionAverage");
            if (classAverage == null || compositionAverage == null) {
                if ("BLOCK_PUBLICATION".equals(missingPolicy)) {
                    blockers.add("Moyenne de classe ou composition manquante pour " + subject.get("subjectName") + ".");
                }
                subject.put("average", null);
                continue;
            }
            BigDecimal average = GradingFormula.quarterlySubjectAverage(
                    classAverage, compositionAverage, classworkWeight, compositionWeight,
                    digits, rounding);
            BigDecimal coefficient = (BigDecimal) subject.get("coefficient");
            subject.put("average", average);
            subject.put("weightedPoints", average.multiply(coefficient).setScale(digits, rounding));
            weightedTotal = weightedTotal.add(average.multiply(coefficient));
            coefficientTotal = coefficientTotal.add(coefficient);
            counted++;
        }
        if (pending > 0) blockers.add("Des notes sont encore en attente de validation.");
        if (counted < minimumSubjects) {
            blockers.add("Le nombre minimal de matières avec moyenne complète n'est pas atteint.");
        }
        if (coefficientTotal.signum() == 0) {
            blockers.add("Aucune matière ne possède une moyenne complète exploitable.");
        }
        if (!"CLOSED".equals(context.periodStatus())) {
            blockers.add("Le trimestre doit être clôturé avant la publication.");
        }
        if (hasQuarterlyReportCard(enrollmentId, periodId)) {
            blockers.add("Un bulletin trimestriel est déjà publié pour cette inscription et ce trimestre.");
        }
        if (!establishmentConfigured()) {
            blockers.add("La fiche de l'établissement doit être configurée avant la publication.");
        }
        BigDecimal general = GradingFormula.weightedGeneralAverage(
                weightedTotal, coefficientTotal, digits, rounding);
        Map<String, Object> student = Map.of(
                "studentNumber", context.studentNumber(),
                "firstName", context.firstName(),
                "lastName", context.lastName());
        return new Calculation(context.academicYearId(), context.schoolClassId(), student,
                context.className(), context.periodLabel(), context.periodStatus(), context.periodType(),
                scale, general, counted, subjects.size(), pending, subjects, blockers.isEmpty(), blockers);
    }

    private AnnualCalculation calculateAnnual(UUID enrollmentId) {
        AnnualContext context = jdbc.query("""
                SELECT e.academic_year_id, e.status AS enrollment_status,
                       st.student_number, st.first_name, st.last_name,
                       sc.name AS class_name, ay.status AS year_status
                  FROM enrollment e
                  JOIN student st ON st.id = e.student_id
                  JOIN school_class sc ON sc.id = e.school_class_id
                  JOIN academic_year ay ON ay.id = e.academic_year_id
                 WHERE e.id = ?
                """, rs -> rs.next() ? new AnnualContext(
                rs.getObject("academic_year_id", UUID.class), rs.getString("enrollment_status"),
                rs.getString("student_number"), rs.getString("first_name"), rs.getString("last_name"),
                rs.getString("class_name"), rs.getString("year_status")) : null, enrollmentId);
        if (context == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Inscription introuvable.");
        }
        if (!"ACTIVE".equals(context.enrollmentStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le bulletin annuel exige une inscription active.");
        }

        Map<String, Object> policy = policy(context.academicYearId());
        int digits = (Integer) policy.get("roundingScale");
        RoundingMode rounding = RoundingMode.valueOf((String) policy.get("roundingMode"));
        BigDecimal scale = (BigDecimal) policy.get("gradeScale");
        List<Map<String, Object>> available = jdbc.query("""
                SELECT rc.id AS report_card_id, sp.code, sp.label, sp.sequence_number,
                       rc.general_average, rc.published_at
                  FROM report_card rc
                  JOIN school_period sp ON sp.id = rc.school_period_id
                 WHERE rc.enrollment_id = ?
                   AND rc.academic_year_id = ?
                   AND rc.status = 'PUBLISHED'
                   AND sp.period_type = 'TRIMESTER'
                 ORDER BY sp.sequence_number
                """, (rs, row) -> {
            Map<String, Object> period = new LinkedHashMap<>();
            period.put("reportCardId", rs.getObject("report_card_id", UUID.class));
            period.put("code", rs.getString("code"));
            period.put("label", rs.getString("label"));
            period.put("sequenceNumber", rs.getInt("sequence_number"));
            period.put("average", rs.getBigDecimal("general_average"));
            period.put("publishedAt", rs.getObject("published_at", java.time.OffsetDateTime.class));
            return period;
        }, enrollmentId, context.academicYearId());
        if (available.size() > 3) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Plus de trois bulletins trimestriels sont publiés pour cette année : vérifiez le calendrier.");
        }
        List<BigDecimal> averages = available.stream()
                .map(p -> (BigDecimal) p.get("average")).toList();
        BigDecimal average = averages.isEmpty() ? null
                : GradingFormula.annualAverage(averages, digits, rounding);
        Map<String, Object> student = Map.of(
                "studentNumber", context.studentNumber(),
                "firstName", context.firstName(),
                "lastName", context.lastName());
        return new AnnualCalculation(context.academicYearId(), context.yearStatus(), student,
                context.className(), scale, average, available);
    }

    private String formulaDescription(Map<String, Object> gradingPolicy) {
        BigDecimal classworkWeight = (BigDecimal) gradingPolicy.get("classworkWeight");
        BigDecimal compositionWeight = (BigDecimal) gradingPolicy.get("compositionWeight");
        String classwork = classworkWeight.stripTrailingZeros().toPlainString();
        String composition = compositionWeight.stripTrailingZeros().toPlainString();
        String total = classworkWeight.add(compositionWeight).stripTrailingZeros().toPlainString();
        return "((MOYENNE_DE_CLASSE × " + classwork + ") + (COMPOSITION × "
                + composition + ")) / " + total;
    }

    private UUID enrollmentYear(UUID enrollmentId) {
        UUID yearId = jdbc.query("""
                SELECT academic_year_id FROM enrollment WHERE id = ?
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null, enrollmentId);
        if (yearId == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Inscription introuvable.");
        }
        return yearId;
    }

    private void lockAcademicYear(UUID academicYearId) {
        jdbc.queryForObject("SELECT id FROM academic_year WHERE id = ? FOR UPDATE",
                UUID.class, academicYearId);
        jdbc.queryForObject("SELECT id FROM grading_policy WHERE academic_year_id = ? FOR UPDATE",
                UUID.class, academicYearId);
    }

    private boolean hasQuarterlyReportCard(UUID enrollmentId, UUID periodId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM report_card
                               WHERE enrollment_id = ? AND school_period_id = ? AND status = 'PUBLISHED')
                """, Boolean.class, enrollmentId, periodId));
    }

    private boolean hasAnnualReportCard(UUID enrollmentId, UUID academicYearId) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM annual_report_card
                               WHERE enrollment_id = ? AND academic_year_id = ? AND status = 'PUBLISHED')
                """, Boolean.class, enrollmentId, academicYearId));
    }

    private boolean establishmentConfigured() {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM establishment_profile WHERE id = 1)", Boolean.class));
    }

    private Map<String, Object> establishmentHeader() {
        return jdbc.query("""
                SELECT name, slogan, logo_path, address, phone, email,
                       academy_name, cap_name, country, additional_information::text AS additional_information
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
            String periodLabel, String periodStatus, String periodType, UUID periodYear) {}
    private record AnnualContext(
            UUID academicYearId, String enrollmentStatus, String studentNumber,
            String firstName, String lastName, String className, String yearStatus) {}
    private record Calculation(
            UUID academicYearId, UUID schoolClassId, Map<String, Object> student,
            String className, String period, String periodStatus, String periodType,
            BigDecimal gradeScale, BigDecimal generalAverage, int subjectsCounted,
            int subjectsExpected, int pendingGrades, List<Map<String, Object>> subjects,
            boolean publishable, List<String> blockers) {}
    private record AnnualCalculation(
            UUID academicYearId, String yearStatus, Map<String, Object> student,
            String className, BigDecimal gradeScale, BigDecimal generalAverage,
            List<Map<String, Object>> availablePeriods) {}
}
