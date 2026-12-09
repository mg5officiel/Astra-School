package ml.astraschool.service;

import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ml.astraschool.dto.pedagogy.AnnualDecisionPolicyRequest;
import ml.astraschool.dto.pedagogy.AnnualDecisionProposalRequest;
import ml.astraschool.dto.pedagogy.AnnualDecisionReviewRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AnnualDecisionService {
    private final JdbcTemplate jdbc;

    public AnnualDecisionService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public Map<String, Object> policy(UUID academicYearId, UUID classLevelId) {
        return jdbc.query("""
                SELECT p.academic_year_id, p.class_level_id, cl.code AS class_level_code,
                       cl.label AS class_level_label, p.pass_threshold, p.repeat_minimum,
                       p.appreciation_very_good, p.appreciation_good,
                       p.appreciation_fairly_good, p.appreciation_passable,
                       p.appreciation_weak, p.max_total_repeats,
                       p.max_repeats_same_level, p.updated_at
                  FROM annual_decision_policy p
                  JOIN class_level cl ON cl.id = p.class_level_id
                 WHERE p.academic_year_id = ? AND p.class_level_id = ?
                """, rs -> {
            if (!rs.next()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Paramétrage annuel introuvable pour cette année et ce niveau.");
            }
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("academicYearId", rs.getObject("academic_year_id", UUID.class));
            result.put("classLevelId", rs.getObject("class_level_id", UUID.class));
            result.put("classLevelCode", rs.getString("class_level_code"));
            result.put("classLevelLabel", rs.getString("class_level_label"));
            result.put("passThreshold", rs.getBigDecimal("pass_threshold"));
            result.put("repeatMinimum", rs.getBigDecimal("repeat_minimum"));
            result.put("appreciationVeryGood", rs.getBigDecimal("appreciation_very_good"));
            result.put("appreciationGood", rs.getBigDecimal("appreciation_good"));
            result.put("appreciationFairlyGood", rs.getBigDecimal("appreciation_fairly_good"));
            result.put("appreciationPassable", rs.getBigDecimal("appreciation_passable"));
            result.put("appreciationWeak", rs.getBigDecimal("appreciation_weak"));
            result.put("maxTotalRepeats", rs.getInt("max_total_repeats"));
            result.put("maxRepeatsSameLevel", rs.getInt("max_repeats_same_level"));
            result.put("updatedAt", rs.getObject("updated_at", java.time.OffsetDateTime.class));
            return result;
        }, academicYearId, classLevelId);
    }

    @Transactional
    public void savePolicy(AnnualDecisionPolicyRequest request, UUID actorId) {
        if (request.passThreshold().compareTo(new BigDecimal("20")) > 0
                || request.repeatMinimum().compareTo(request.passThreshold()) >= 0
                || request.appreciationVeryGood().compareTo(new BigDecimal("20")) > 0
                || request.appreciationGood().compareTo(request.appreciationVeryGood()) >= 0
                || request.appreciationFairlyGood().compareTo(request.appreciationGood()) >= 0
                || request.appreciationPassable().compareTo(request.appreciationFairlyGood()) >= 0
                || request.appreciationWeak().compareTo(request.appreciationPassable()) >= 0
                || request.maxTotalRepeats() < 0 || request.maxTotalRepeats() > 10
                || request.maxRepeatsSameLevel() < 0
                || request.maxRepeatsSameLevel() > request.maxTotalRepeats()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Les seuils doivent être cohérents, les appréciations strictement décroissantes sur 20 et les limites de redoublement comprises entre 0 et 10.");
        }

        String yearStatus = jdbc.query("""
                SELECT status FROM academic_year WHERE id = ? FOR UPDATE
                """, rs -> rs.next() ? rs.getString(1) : null, request.academicYearId());
        if (yearStatus == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }
        if ("CLOSED".equals(yearStatus)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le paramétrage des décisions est verrouillé après clôture de l'année.");
        }
        Boolean levelExists = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM class_level WHERE id = ?)",
                Boolean.class, request.classLevelId());
        if (!Boolean.TRUE.equals(levelExists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Niveau de classe introuvable.");
        }
        Boolean published = jdbc.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM annual_report_card arc
                    JOIN enrollment e ON e.id = arc.enrollment_id
                    JOIN school_class sc ON sc.id = e.school_class_id
                    WHERE arc.academic_year_id = ? AND sc.class_level_id = ?
                      AND arc.status = 'PUBLISHED'
                )
                """, Boolean.class, request.academicYearId(), request.classLevelId());
        if (Boolean.TRUE.equals(published)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Les seuils ne peuvent plus être modifiés après la publication d'un bulletin annuel du niveau.");
        }

        jdbc.update("""
                INSERT INTO annual_decision_policy (
                    academic_year_id, class_level_id, pass_threshold, repeat_minimum,
                    appreciation_very_good, appreciation_good, appreciation_fairly_good,
                    appreciation_passable, appreciation_weak, max_total_repeats,
                    max_repeats_same_level, updated_by, updated_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, now())
                ON CONFLICT (academic_year_id, class_level_id) DO UPDATE SET
                    pass_threshold = EXCLUDED.pass_threshold,
                    repeat_minimum = EXCLUDED.repeat_minimum,
                    appreciation_very_good = EXCLUDED.appreciation_very_good,
                    appreciation_good = EXCLUDED.appreciation_good,
                    appreciation_fairly_good = EXCLUDED.appreciation_fairly_good,
                    appreciation_passable = EXCLUDED.appreciation_passable,
                    appreciation_weak = EXCLUDED.appreciation_weak,
                    max_total_repeats = EXCLUDED.max_total_repeats,
                    max_repeats_same_level = EXCLUDED.max_repeats_same_level,
                    updated_by = EXCLUDED.updated_by,
                    updated_at = now()
                """, request.academicYearId(), request.classLevelId(), request.passThreshold(),
                request.repeatMinimum(), request.appreciationVeryGood(), request.appreciationGood(),
                request.appreciationFairlyGood(), request.appreciationPassable(),
                request.appreciationWeak(), request.maxTotalRepeats(),
                request.maxRepeatsSameLevel(), actorId);
        audit(actorId, "ANNUAL_DECISION_POLICY_UPDATED", request.academicYearId(),
                "classLevel=" + request.classLevelId()
                        + ", maxTotalRepeats=" + request.maxTotalRepeats()
                        + ", maxRepeatsSameLevel=" + request.maxRepeatsSameLevel());
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> ranking(UUID academicYearId, UUID schoolClassId) {
        Boolean classExists = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM school_class
                               WHERE id = ? AND academic_year_id = ?)
                """, Boolean.class, schoolClassId, academicYearId);
        if (!Boolean.TRUE.equals(classExists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Classe introuvable dans l'année scolaire demandée.");
        }
        return jdbc.query("""
                WITH ranked AS (
                    SELECT arc.id AS annual_report_card_id, arc.enrollment_id,
                           arc.general_average, arc.grade_scale, arc.published_at,
                           e.school_class_id, st.student_number, st.first_name, st.last_name,
                           RANK() OVER (ORDER BY arc.general_average DESC) AS class_rank
                      FROM annual_report_card arc
                      JOIN enrollment e ON e.id = arc.enrollment_id
                      JOIN student st ON st.id = e.student_id
                     WHERE arc.academic_year_id = ? AND e.school_class_id = ?
                       AND arc.status = 'PUBLISHED'
                )
                SELECT r.*, dp.appreciation_very_good, dp.appreciation_good,
                       dp.appreciation_fairly_good, dp.appreciation_passable,
                       dp.appreciation_weak, d.id AS decision_id,
                       d.proposed_outcome, d.workflow_status AS decision_status
                  FROM ranked r
                  JOIN school_class sc ON sc.id = r.school_class_id
                  JOIN annual_decision_policy dp
                    ON dp.academic_year_id = ? AND dp.class_level_id = sc.class_level_id
                  LEFT JOIN annual_student_decision d ON d.enrollment_id = r.enrollment_id
                 ORDER BY r.class_rank, lower(r.last_name), lower(r.first_name)
                """, (rs, row) -> {
            BigDecimal average = rs.getBigDecimal("general_average");
            BigDecimal scale = rs.getBigDecimal("grade_scale");
            BigDecimal onTwenty = average.multiply(new BigDecimal("20"))
                    .divide(scale, 4, java.math.RoundingMode.HALF_UP);
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("rank", rs.getLong("class_rank"));
            result.put("enrollmentId", rs.getObject("enrollment_id", UUID.class));
            result.put("annualReportCardId", rs.getObject("annual_report_card_id", UUID.class));
            result.put("studentNumber", rs.getString("student_number"));
            result.put("firstName", rs.getString("first_name"));
            result.put("lastName", rs.getString("last_name"));
            result.put("generalAverage", average);
            result.put("gradeScale", scale);
            result.put("averageOnTwenty", onTwenty);
            result.put("appreciation", AnnualDecisionRules.appreciation(onTwenty,
                    rs.getBigDecimal("appreciation_very_good"),
                    rs.getBigDecimal("appreciation_good"),
                    rs.getBigDecimal("appreciation_fairly_good"),
                    rs.getBigDecimal("appreciation_passable"),
                    rs.getBigDecimal("appreciation_weak")));
            result.put("decisionId", rs.getObject("decision_id", UUID.class));
            result.put("proposedOutcome", rs.getString("proposed_outcome"));
            result.put("decisionStatus", rs.getString("decision_status"));
            result.put("publishedAt", rs.getObject("published_at", java.time.OffsetDateTime.class));
            return result;
        }, academicYearId, schoolClassId, academicYearId);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> decisionPreview(UUID enrollmentId) {
        DecisionContext context = decisionContext(enrollmentId);
        BigDecimal onTwenty = context.average().multiply(new BigDecimal("20"))
                .divide(context.gradeScale(), 4, java.math.RoundingMode.HALF_UP);
        String recommendation = AnnualDecisionRules.recommendation(
                context.classLevelCode(), onTwenty, context.passThreshold(), context.repeatMinimum());

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("enrollmentId", enrollmentId);
        result.put("student", context.student());
        result.put("className", context.className());
        result.put("classLevelCode", context.classLevelCode());
        result.put("annualReportCardId", context.annualReportCardId());
        result.put("generalAverage", context.average());
        result.put("averageOnTwenty", onTwenty);
        result.put("recommendation", recommendation);
        result.put("passThreshold", context.passThreshold());
        result.put("repeatMinimum", context.repeatMinimum());
        result.put("ruleAppliedAutomatically", "10E".equals(context.classLevelCode())
                || "11E".equals(context.classLevelCode()));
        Integer priorTotal = jdbc.queryForObject("""
                SELECT (
                    SELECT count(*) FROM annual_student_decision d
                    JOIN enrollment e ON e.id = d.enrollment_id
                    WHERE e.student_id = ? AND d.proposed_outcome = 'REPEAT'
                      AND d.workflow_status = 'APPROVED'
                ) + (
                    SELECT count(*) FROM student_external_repeat_history h
                    WHERE h.student_id = ? AND h.is_voided = FALSE
                ) AS total
                """, Integer.class, context.studentId(), context.studentId());
        Integer priorSameLevel = jdbc.queryForObject("""
                SELECT (
                    SELECT count(*) FROM annual_student_decision d
                    JOIN enrollment e ON e.id = d.enrollment_id
                    JOIN school_class sc ON sc.id = e.school_class_id
                    WHERE e.student_id = ? AND sc.class_level_id = ?
                      AND d.proposed_outcome = 'REPEAT' AND d.workflow_status = 'APPROVED'
                ) + (
                    SELECT count(*) FROM student_external_repeat_history h
                    WHERE h.student_id = ? AND h.class_level_id = ? AND h.is_voided = FALSE
                ) AS total
                """, Integer.class, context.studentId(), context.classLevelId(),
                context.studentId(), context.classLevelId());
        Map<String, Object> limits = jdbc.query("""
                SELECT max_total_repeats, max_repeats_same_level
                  FROM annual_decision_policy
                 WHERE academic_year_id = ? AND class_level_id = ?
                """, rs -> rs.next() ? Map.of(
                    "maxTotal", rs.getInt("max_total_repeats"),
                    "maxSameLevel", rs.getInt("max_repeats_same_level")) : Map.of(),
                context.academicYearId(), context.classLevelId());
        int maxTotal = (Integer) limits.getOrDefault("maxTotal", 2);
        int maxSameLevel = (Integer) limits.getOrDefault("maxSameLevel", 1);
        result.put("repeatHistoryReviewed", context.repeatHistoryReviewed());
        result.put("previousApprovedRepeats", priorTotal);
        result.put("previousApprovedRepeatsSameLevel", priorSameLevel);
        result.put("maxTotalRepeats", maxTotal);
        result.put("maxRepeatsSameLevel", maxSameLevel);
        result.put("repeatAllowedByHistory", context.repeatHistoryReviewed()
                && priorTotal < maxTotal && priorSameLevel < maxSameLevel);
        result.put("note", "La recommandation ne remplace pas la délibération du conseil de classe. Une exclusion définitive ne peut pas être prononcée par l'établissement.");
        return result;
    }

    @Transactional
    public UUID propose(UUID enrollmentId, AnnualDecisionProposalRequest request, UUID actorId) {
        DecisionContext context = decisionContext(enrollmentId);
        BigDecimal onTwenty = context.average().multiply(new BigDecimal("20"))
                .divide(context.gradeScale(), 4, java.math.RoundingMode.HALF_UP);
        String outcome = request.outcome().trim().toUpperCase();
        boolean intermediate = "10E".equals(context.classLevelCode()) || "11E".equals(context.classLevelCode());
        boolean terminal = "12E".equals(context.classLevelCode());
        if (!List.of("PASS", "REPEAT", "EXCLUSION_PROPOSED", "PENDING_COUNCIL").contains(outcome)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Décision proposée non reconnue.");
        }
        if (!intermediate && !terminal && !"PENDING_COUNCIL".equals(outcome)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Pour ce niveau, la décision doit être examinée par le conseil de classe.");
        }
        if (terminal && "PASS".equals(outcome)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La 12e année est une classe de fin de cycle : aucune décision de passage en classe supérieure n'est générée.");
        }
        if ((intermediate || terminal) && "PASS".equals(outcome)
                && onTwenty.compareTo(context.passThreshold()) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le seuil réglementaire de passage n'est pas atteint.");
        }
        if ((intermediate || terminal) && "REPEAT".equals(outcome)
                && (onTwenty.compareTo(context.repeatMinimum()) < 0
                    || onTwenty.compareTo(context.passThreshold()) >= 0)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le redoublement proposé doit correspondre à la tranche prévue par le paramétrage.");
        }
        if ((intermediate || terminal) && "EXCLUSION_PROPOSED".equals(outcome)
                && onTwenty.compareTo(context.repeatMinimum()) >= 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La moyenne ne correspond pas au seuil de proposition d'exclusion.");
        }
        if (terminal && "PENDING_COUNCIL".equals(outcome)
                && onTwenty.compareTo(context.passThreshold()) < 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Pour une moyenne inférieure au seuil de passage, le conseil doit proposer un redoublement ou transmettre une proposition d'exclusion.");
        }

        UUID decisionId;
        try {
            decisionId = jdbc.queryForObject("""
                    INSERT INTO annual_student_decision (
                        enrollment_id, annual_report_card_id, proposed_outcome,
                        workflow_status, council_comment, proposed_by
                    ) VALUES (?, ?, ?, 'PROPOSED', ?, ?)
                    ON CONFLICT (enrollment_id) DO UPDATE SET
                        annual_report_card_id = EXCLUDED.annual_report_card_id,
                        proposed_outcome = EXCLUDED.proposed_outcome,
                        workflow_status = 'PROPOSED',
                        council_comment = EXCLUDED.council_comment,
                        decision_comment = NULL,
                        proposed_by = EXCLUDED.proposed_by,
                        proposed_at = now(),
                        reviewed_by = NULL,
                        reviewed_at = NULL
                    WHERE annual_student_decision.workflow_status IN ('PROPOSED', 'REJECTED')
                    RETURNING id
                    """, UUID.class, enrollmentId, context.annualReportCardId(), outcome,
                    request.councilComment().trim(), actorId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Une décision déjà approuvée ou transmise ne peut pas être remplacée.");
        }
        audit(actorId, "ANNUAL_DECISION_PROPOSED", decisionId, "outcome=" + outcome);
        return decisionId;
    }

    @Transactional
    public void review(UUID decisionId, AnnualDecisionReviewRequest request, UUID actorId) {
        ReviewContext reviewContext = jdbc.query("""
                SELECT d.proposed_outcome, d.workflow_status, e.student_id,
                       e.academic_year_id, sc.class_level_id
                  FROM annual_student_decision d
                  JOIN enrollment e ON e.id = d.enrollment_id
                  JOIN school_class sc ON sc.id = e.school_class_id
                 WHERE d.id = ? FOR UPDATE OF d
                """, rs -> rs.next() ? new ReviewContext(
                    rs.getString("proposed_outcome"), rs.getString("workflow_status"),
                    rs.getObject("student_id", UUID.class),
                    rs.getObject("academic_year_id", UUID.class),
                    rs.getObject("class_level_id", UUID.class)) : null, decisionId);
        if (reviewContext == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Proposition de décision introuvable.");
        }
        String outcome = reviewContext.outcome();
        String status = request.status().trim().toUpperCase();
        if (!List.of("APPROVED", "REJECTED", "SUBMITTED_TO_AUTHORITY").contains(status)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Statut de validation non reconnu.");
        }
        if ("EXCLUSION_PROPOSED".equals(outcome) && "APPROVED".equals(status)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN,
                    "L'établissement ne peut pas prononcer une exclusion définitive ; il peut uniquement transmettre la proposition à l'autorité compétente.");
        }
        if ("EXCLUSION_PROPOSED".equals(outcome) && !"SUBMITTED_TO_AUTHORITY".equals(status)
                && !"REJECTED".equals(status)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Une proposition d'exclusion doit être transmise à l'autorité compétente ou rejetée.");
        }
        if (!"EXCLUSION_PROPOSED".equals(outcome) && "SUBMITTED_TO_AUTHORITY".equals(status)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Seule une proposition d'exclusion peut être transmise à l'autorité compétente.");
        }
        if ("PENDING_COUNCIL".equals(outcome) && !"REJECTED".equals(status)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le conseil doit d'abord enregistrer une décision explicite avant toute approbation ou transmission.");
        }

        if ("REPEAT".equals(outcome) && "APPROVED".equals(status)) {
            // Serialize repeat approvals for a student to prevent concurrent decisions
            // from bypassing the configured historical limits.
            Boolean historyReviewed = jdbc.query("""
                    SELECT repeat_history_reviewed FROM student WHERE id = ? FOR UPDATE
                    """, rs -> rs.next() && rs.getBoolean(1), reviewContext.studentId());
            if (!Boolean.TRUE.equals(historyReviewed)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Le secrétariat doit d'abord vérifier et confirmer l'historique des redoublements de cet élève, y compris ses éventuels établissements précédents.");
            }
            Map<String, Object> policy = jdbc.query("""
                    SELECT max_total_repeats, max_repeats_same_level
                      FROM annual_decision_policy
                     WHERE academic_year_id = ? AND class_level_id = ?
                    """, rs -> {
                if (!rs.next()) {
                    throw new ResponseStatusException(HttpStatus.CONFLICT,
                            "Le paramétrage des limites de redoublement est introuvable.");
                }
                return Map.of("maxTotal", rs.getInt("max_total_repeats"),
                        "maxSameLevel", rs.getInt("max_repeats_same_level"));
            }, reviewContext.academicYearId(), reviewContext.classLevelId());

            Integer previousTotal = jdbc.queryForObject("""
                    SELECT (
                        SELECT count(*) FROM annual_student_decision d
                        JOIN enrollment e ON e.id = d.enrollment_id
                        WHERE e.student_id = ? AND d.proposed_outcome = 'REPEAT'
                          AND d.workflow_status = 'APPROVED' AND d.id <> ?
                    ) + (
                        SELECT count(*) FROM student_external_repeat_history h
                        WHERE h.student_id = ? AND h.is_voided = FALSE
                    ) AS total
                    """, Integer.class, reviewContext.studentId(), decisionId,
                    reviewContext.studentId());
            Integer previousSameLevel = jdbc.queryForObject("""
                    SELECT (
                        SELECT count(*) FROM annual_student_decision d
                        JOIN enrollment e ON e.id = d.enrollment_id
                        JOIN school_class sc ON sc.id = e.school_class_id
                        WHERE e.student_id = ? AND sc.class_level_id = ?
                          AND d.proposed_outcome = 'REPEAT'
                          AND d.workflow_status = 'APPROVED' AND d.id <> ?
                    ) + (
                        SELECT count(*) FROM student_external_repeat_history h
                        WHERE h.student_id = ? AND h.class_level_id = ? AND h.is_voided = FALSE
                    ) AS total
                    """, Integer.class, reviewContext.studentId(),
                    reviewContext.classLevelId(), decisionId, reviewContext.studentId(),
                    reviewContext.classLevelId());

            if (previousTotal >= (Integer) policy.get("maxTotal")) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La limite de redoublements autorisée pour cet élève est déjà atteinte. Vérifiez son dossier et le paramétrage de l'année.");
            }
            if (previousSameLevel >= (Integer) policy.get("maxSameLevel")) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "Un redoublement supplémentaire dans ce même niveau dépasserait la limite configurée (risque de triplement).");
            }
        }

        int updated = jdbc.update("""
                UPDATE annual_student_decision
                   SET workflow_status = ?, decision_comment = ?,
                       reviewed_by = ?, reviewed_at = now()
                 WHERE id = ? AND workflow_status IN ('PROPOSED', 'REJECTED')
                """, status, request.comment().trim(), actorId, decisionId);
        if (updated == 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cette décision a déjà été approuvée ou transmise et est verrouillée.");
        }
        audit(actorId, "ANNUAL_DECISION_REVIEWED", decisionId,
                "status=" + status + ", comment=" + request.comment().trim());
    }

    private DecisionContext decisionContext(UUID enrollmentId) {
        return jdbc.query("""
                SELECT e.student_id, e.academic_year_id, e.school_class_id,
                       e.status AS enrollment_status, st.repeat_history_reviewed,
                       st.student_number, st.first_name, st.last_name, sc.name AS class_name,
                       cl.id AS class_level_id, cl.code AS class_level_code,
                       arc.id AS annual_report_card_id,
                       arc.general_average, arc.grade_scale,
                       dp.pass_threshold, dp.repeat_minimum
                  FROM enrollment e
                  JOIN student st ON st.id = e.student_id
                  JOIN school_class sc ON sc.id = e.school_class_id
                  JOIN class_level cl ON cl.id = sc.class_level_id
                  JOIN annual_report_card arc
                    ON arc.enrollment_id = e.id AND arc.academic_year_id = e.academic_year_id
                   AND arc.status = 'PUBLISHED'
                  JOIN annual_decision_policy dp
                    ON dp.academic_year_id = e.academic_year_id
                   AND dp.class_level_id = sc.class_level_id
                 WHERE e.id = ?
                """, rs -> {
            if (!rs.next()) {
                throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "Inscription, bulletin annuel publié ou paramétrage des décisions introuvable.");
            }
            if (!"ACTIVE".equals(rs.getString("enrollment_status"))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La décision annuelle exige une inscription active.");
            }
            Map<String, Object> student = Map.of(
                    "studentNumber", rs.getString("student_number"),
                    "firstName", rs.getString("first_name"),
                    "lastName", rs.getString("last_name"));
            return new DecisionContext(rs.getObject("student_id", UUID.class),
                    rs.getObject("academic_year_id", UUID.class),
                    rs.getObject("school_class_id", UUID.class),
                    rs.getObject("class_level_id", UUID.class),
                    rs.getBoolean("repeat_history_reviewed"), rs.getString("class_name"),
                    rs.getString("class_level_code"), rs.getObject("annual_report_card_id", UUID.class),
                    rs.getBigDecimal("general_average"), rs.getBigDecimal("grade_scale"),
                    rs.getBigDecimal("pass_threshold"), rs.getBigDecimal("repeat_minimum"), student);
        }, enrollmentId);
    }

    private void audit(UUID actorId, String action, UUID entityId, String detail) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'ANNUAL_STUDENT_DECISION', ?, jsonb_build_object('detail', ?))
                """, actorId, action, entityId.toString(), detail);
    }

    private record ReviewContext(String outcome, String workflowStatus, UUID studentId,
                                 UUID academicYearId, UUID classLevelId) {}

    private record DecisionContext(
            UUID studentId, UUID academicYearId, UUID schoolClassId, UUID classLevelId,
            boolean repeatHistoryReviewed, String className, String classLevelCode,
            UUID annualReportCardId, BigDecimal average, BigDecimal gradeScale,
            BigDecimal passThreshold, BigDecimal repeatMinimum, Map<String, Object> student) {}
}
