package ml.astraschool.service;

import static org.junit.jupiter.api.Assertions.*;

import java.time.LocalDate;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import javax.sql.DataSource;

import ml.astraschool.dto.pedagogy.AnnualDecisionPolicyRequest;
import ml.astraschool.dto.students.ExternalRepeatHistoryRequest;
import ml.astraschool.dto.students.RepeatHistoryReviewRequest;
import ml.astraschool.dto.students.RepeatHistoryVoidRequest;
import ml.astraschool.dto.pedagogy.AnnualDecisionReviewRequest;
import ml.astraschool.dto.students.EnrollmentProgressionRequest;
import ml.astraschool.dto.students.EnrollmentRequest;
import ml.astraschool.dto.students.EnrollmentTransferRequest;
import ml.astraschool.dto.students.EnrollmentCancellationRequest;
import ml.astraschool.dto.students.StudentDepartureRequest;
import ml.astraschool.dto.students.GuardianLinkUpdateRequest;
import ml.astraschool.dto.students.GuardianUpdateRequest;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

@EnabledIfEnvironmentVariable(named = "PGHOST", matches = ".+")
class StudentEnrollmentPostgresIntegrationTest {

    private static JdbcTemplate jdbc;
    private static StudentEnrollmentService service;
    private static AnnualDecisionService annualDecisionService;
    private static GuardianService guardianService;
    private static TransactionTemplate transactions;

    @BeforeAll
    static void migrateRealPostgresDatabase() {
        String schema = "astra_it_" + token().replace("-", "");
        String host = System.getenv("PGHOST");
        String port = System.getenv().getOrDefault("PGPORT", "5432");
        String database = System.getenv().getOrDefault("PGDATABASE", "postgres");
        String username = System.getenv().getOrDefault("PGUSER", "postgres");
        String password = System.getenv().getOrDefault("PGPASSWORD", "");
        String jdbcUrl = "jdbc:postgresql://" + host + ":" + port + "/" + database
                + "?currentSchema=" + schema;
        DataSource dataSource = new DriverManagerDataSource(jdbcUrl, username, password);
        Flyway.configure()
                .dataSource(dataSource)
                .schemas(schema)
                .defaultSchema(schema)
                .locations("classpath:db/migration")
                .load()
                .migrate();
        jdbc = new JdbcTemplate(dataSource);
        service = new StudentEnrollmentService(jdbc);
        annualDecisionService = new AnnualDecisionService(jdbc);
        guardianService = new GuardianService(jdbc);
        transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }

    @AfterEach
    void closeOpenTestYears() {
        jdbc.update("UPDATE academic_year SET status = 'CLOSED', is_active = FALSE WHERE status = 'OPEN'");
    }

    @Test
    void admitsNewStudentIntoTenthGradeAndRejectsOrdinaryAdmissionIntoEleventh() {
        UUID year = createYear("OPEN");
        UUID tenth = createClass(year, "10E", null);
        UUID eleventh = createClass(year, "11E", null);
        UUID actor = createActor();
        UUID student = createStudent();

        UUID enrollment = transactions.execute(status -> service.createEnrollment(
                enrollmentRequest(student, year, tenth, "IT-10-" + token(), null), actor));

        assertNotNull(enrollment);
        assertEquals("ACTIVE", jdbc.queryForObject(
                "SELECT status FROM enrollment WHERE id = ?", String.class, enrollment));

        UUID anotherStudent = createStudent();
        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> transactions.execute(status -> service.createEnrollment(
                        enrollmentRequest(anotherStudent, year, eleventh,
                                "IT-11-" + token(), null), actor)));

        assertEquals(409, error.getStatusCode().value());
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*)::int FROM enrollment WHERE student_id = ?",
                Integer.class, anotherStudent));
    }

    @Test
    void rejectsEnrollmentWhenClassCapacityIsReached() {
        UUID year = createYear("OPEN");
        UUID classId = createClass(year, "10E", 1);
        UUID actor = createActor();
        UUID firstStudent = createStudent();
        UUID secondStudent = createStudent();

        transactions.execute(status -> service.createEnrollment(
                enrollmentRequest(firstStudent, year, classId, "CAP-1-" + token(), null), actor));

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> transactions.execute(status -> service.createEnrollment(
                        enrollmentRequest(secondStudent, year, classId,
                                "CAP-2-" + token(), null), actor)));

        assertEquals(409, error.getStatusCode().value());
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*)::int FROM enrollment WHERE school_class_id = ? AND status = 'ACTIVE'",
                Integer.class, classId));
    }

    @Test
    void approvedPassDecisionCreatesNextYearEnrollmentAndCompletesPreviousOne() {
        UUID sourceYear = createYear("CLOSED");
        UUID targetYear = createYear("OPEN");
        UUID sourceClass = createClass(sourceYear, "10E", null);
        UUID targetClass = createClass(targetYear, "11E", null);
        UUID actor = createActor();
        UUID student = createStudent();
        UUID sourceEnrollment = createRawEnrollment(student, sourceYear, sourceClass, "PASS-SRC-" + token(), actor);
        createApprovedAnnualDecision(sourceEnrollment, sourceYear, actor, "PASS");

        UUID nextEnrollment = transactions.execute(status -> service.progressToNextYear(
                sourceEnrollment,
                new EnrollmentProgressionRequest(targetYear, targetClass,
                        "PASS-NEXT-" + token(), LocalDate.of(2026, 10, 1)),
                actor));

        assertNotNull(nextEnrollment);
        assertEquals("COMPLETED", jdbc.queryForObject(
                "SELECT status FROM enrollment WHERE id = ?", String.class, sourceEnrollment));
        assertEquals("ACTIVE", jdbc.queryForObject(
                "SELECT status FROM enrollment WHERE id = ?", String.class, nextEnrollment));
        assertEquals(targetClass, jdbc.queryForObject(
                "SELECT school_class_id FROM enrollment WHERE id = ?", UUID.class, nextEnrollment));
        assertEquals(2, jdbc.queryForObject(
                "SELECT count(*)::int FROM enrollment WHERE student_id = ?", Integer.class, student));
    }

    @Test
    void rejectsProgressionWhenAnnualDecisionHasNotBeenApproved() {
        UUID sourceYear = createYear("CLOSED");
        UUID targetYear = createYear("OPEN");
        UUID sourceClass = createClass(sourceYear, "10E", null);
        UUID targetClass = createClass(targetYear, "11E", null);
        UUID actor = createActor();
        UUID student = createStudent();
        UUID sourceEnrollment = createRawEnrollment(
                student, sourceYear, sourceClass, "NO-DECISION-" + token(), actor);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> transactions.execute(status -> service.progressToNextYear(
                        sourceEnrollment,
                        new EnrollmentProgressionRequest(targetYear, targetClass,
                                "NO-DECISION-NEXT-" + token(), null),
                        actor)));

        assertEquals(409, error.getStatusCode().value());
        assertEquals("ACTIVE", jdbc.queryForObject(
                "SELECT status FROM enrollment WHERE id = ?", String.class, sourceEnrollment));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*)::int FROM enrollment WHERE student_id = ?",
                Integer.class, student));
    }

    @Test
    void approvedRepeatKeepsStudentInTheSameClassLevel() {
        UUID sourceYear = createYear("CLOSED");
        UUID targetYear = createYear("OPEN");
        UUID sourceClass = createClass(sourceYear, "10E", null);
        UUID repeatClass = createClass(targetYear, "10E", null);
        UUID actor = createActor();
        UUID student = createStudent();
        UUID sourceEnrollment = createRawEnrollment(
                student, sourceYear, sourceClass, "REPEAT-SRC-" + token(), actor);
        createApprovedAnnualDecision(sourceEnrollment, sourceYear, actor, "REPEAT");

        UUID repeatedEnrollment = transactions.execute(status -> service.progressToNextYear(
                sourceEnrollment,
                new EnrollmentProgressionRequest(targetYear, repeatClass,
                        "REPEAT-NEXT-" + token(), null),
                actor));

        assertNotNull(repeatedEnrollment);
        assertEquals("COMPLETED", jdbc.queryForObject(
                "SELECT status FROM enrollment WHERE id = ?", String.class, sourceEnrollment));
        assertEquals(repeatClass, jdbc.queryForObject(
                "SELECT school_class_id FROM enrollment WHERE id = ?", UUID.class, repeatedEnrollment));
    }

    @Test
    void failedProgressionRollsBackAndLeavesPreviousEnrollmentActive() {
        UUID sourceYear = createYear("CLOSED");
        UUID targetYear = createYear("OPEN");
        UUID sourceClass = createClass(sourceYear, "10E", null);
        UUID targetClass = createClass(targetYear, "11E", 1);
        UUID actor = createActor();
        UUID student = createStudent();
        UUID alreadyAssignedStudent = createStudent();
        UUID sourceEnrollment = createRawEnrollment(
                student, sourceYear, sourceClass, "ROLLBACK-SRC-" + token(), actor);
        createRawEnrollment(alreadyAssignedStudent, targetYear, targetClass,
                "ROLLBACK-OCCUPIED-" + token(), actor);
        createApprovedAnnualDecision(sourceEnrollment, sourceYear, actor, "PASS");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> transactions.execute(status -> service.progressToNextYear(
                        sourceEnrollment,
                        new EnrollmentProgressionRequest(targetYear, targetClass,
                                "ROLLBACK-NEXT-" + token(), null),
                        actor)));

        assertEquals(409, error.getStatusCode().value());
        assertEquals("ACTIVE", jdbc.queryForObject(
                "SELECT status FROM enrollment WHERE id = ?", String.class, sourceEnrollment));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*)::int FROM enrollment WHERE student_id = ?",
                Integer.class, student));
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*)::int FROM enrollment WHERE school_class_id = ? AND status = 'ACTIVE'",
                Integer.class, targetClass));
    }


    @Test
    void publishedQuarterlyAndAnnualReportCardsAreImmutable() {
        UUID year = createYear("CLOSED");
        UUID classId = createClass(year, "10E", null);
        UUID actor = createActor();
        UUID student = createStudent();
        UUID enrollment = createRawEnrollment(
                student, year, classId, "IMMUTABLE-BULLETIN-" + token(), actor);
        UUID period = jdbc.queryForObject("""
                INSERT INTO school_period(academic_year_id, code, label, period_type,
                                          sequence_number, start_date, end_date, status)
                VALUES (?, ?, 'Trimestre publié', 'TRIMESTER', 1,
                        DATE '2025-10-01', DATE '2025-12-31', 'CLOSED')
                RETURNING id
                """, UUID.class, year, "IMMUTABLE-T1-" + token());
        UUID quarterly = jdbc.queryForObject("""
                INSERT INTO report_card(enrollment_id, school_period_id, academic_year_id,
                        status, grade_scale, general_average, header_snapshot,
                        content_snapshot, published_by)
                VALUES (?, ?, ?, 'PUBLISHED', 20, 13, '{}'::jsonb, '{}'::jsonb, ?)
                RETURNING id
                """, UUID.class, enrollment, period, year, actor);
        UUID annual = jdbc.queryForObject("""
                INSERT INTO annual_report_card(enrollment_id, academic_year_id, status,
                        grade_scale, general_average, available_trimesters,
                        header_snapshot, content_snapshot, published_by)
                VALUES (?, ?, 'PUBLISHED', 20, 13, 1, '{}'::jsonb, '{}'::jsonb, ?)
                RETURNING id
                """, UUID.class, enrollment, year, actor);

        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE report_card SET general_average = 19 WHERE id = ?", quarterly));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM report_card WHERE id = ?", quarterly));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE annual_report_card SET general_average = 19 WHERE id = ?", annual));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM annual_report_card WHERE id = ?", annual));

        assertEquals(new java.math.BigDecimal("13.0000"), jdbc.queryForObject(
                "SELECT general_average FROM report_card WHERE id = ?", java.math.BigDecimal.class, quarterly));
        assertEquals(new java.math.BigDecimal("13.0000"), jdbc.queryForObject(
                "SELECT general_average FROM annual_report_card WHERE id = ?", java.math.BigDecimal.class, annual));
    }

    @Test
    void classTransferPersistsHistoryAndAudit() {
        UUID year = createYear("OPEN");
        UUID from = createClass(year, "10E", null);
        UUID to = createClass(year, "10E", null);
        UUID actor = createActor();
        UUID student = createStudent();
        UUID enrollment = createRawEnrollment(student, year, from, "MOVE-" + token(), actor);
        transactions.execute(status -> {
            service.transfer(enrollment, new EnrollmentTransferRequest(to, "Réorganisation"), actor);
            return null;
        });
        assertEquals(to, jdbc.queryForObject("SELECT school_class_id FROM enrollment WHERE id = ?", UUID.class, enrollment));
        assertEquals(1, jdbc.queryForObject("SELECT count(*)::int FROM enrollment_class_history WHERE enrollment_id = ?", Integer.class, enrollment));
        assertEquals(1, jdbc.queryForObject("SELECT count(*)::int FROM audit_log WHERE action = 'ENROLLMENT_TRANSFERRED' AND entity_id = ?", Integer.class, enrollment.toString()));
    }

    @Test
    void fullDestinationRejectsTransferWithoutChangingSource() {
        UUID year = createYear("OPEN");
        UUID from = createClass(year, "10E", null);
        UUID to = createClass(year, "10E", 1);
        UUID actor = createActor();
        UUID student = createStudent();
        UUID enrollment = createRawEnrollment(student, year, from, "MOVE-FULL-" + token(), actor);
        createRawEnrollment(createStudent(), year, to, "OCCUPIED-" + token(), actor);
        ResponseStatusException error = assertThrows(ResponseStatusException.class, () ->
                transactions.execute(status -> {
                    service.transfer(enrollment, new EnrollmentTransferRequest(to, "Classe complète"), actor);
                    return null;
                }));
        assertEquals(409, error.getStatusCode().value());
        assertEquals(from, jdbc.queryForObject("SELECT school_class_id FROM enrollment WHERE id = ?", UUID.class, enrollment));
        assertEquals(0, jdbc.queryForObject("SELECT count(*)::int FROM enrollment_class_history WHERE enrollment_id = ?", Integer.class, enrollment));
    }

    @Test
    void cancellationIsAuditedAndCannotBeSilentlyReactivated() {
        UUID year = createYear("OPEN");
        UUID classId = createClass(year, "10E", null);
        UUID actor = createActor();
        UUID enrollment = createRawEnrollment(createStudent(), year, classId, "CANCEL-" + token(), actor);
        transactions.execute(status -> {
            service.cancelEnrollment(enrollment, new EnrollmentCancellationRequest("Erreur de saisie"), actor);
            return null;
        });
        assertEquals("CANCELLED", jdbc.queryForObject("SELECT status FROM enrollment WHERE id = ?", String.class, enrollment));
        assertEquals("Erreur de saisie", jdbc.queryForObject("SELECT reason FROM enrollment_cancellation WHERE enrollment_id = ?", String.class, enrollment));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE enrollment SET status = 'ACTIVE' WHERE id = ?", enrollment));
    }

    @Test
    void externalDepartureUpdatesStudentEnrollmentAndLifecycleHistory() {
        UUID year = createYear("OPEN");
        UUID classId = createClass(year, "10E", null);
        UUID actor = createActor();
        UUID student = createStudent();
        UUID enrollment = createRawEnrollment(student, year, classId, "LEAVE-" + token(), actor);
        transactions.execute(status -> {
            service.recordDeparture(student, new StudentDepartureRequest(
                    StudentDepartureRequest.DepartureType.EXTERNAL_TRANSFER,
                    "Déménagement familial", "Lycée de destination", LocalDate.of(2026, 12, 1)), actor);
            return null;
        });
        assertEquals("TRANSFERRED", jdbc.queryForObject("SELECT status FROM student WHERE id = ?", String.class, student));
        assertEquals("TRANSFERRED", jdbc.queryForObject("SELECT status FROM enrollment WHERE id = ?", String.class, enrollment));
        assertEquals(1, service.lifecycleEvents(student).size());
        assertEquals("EXTERNAL_TRANSFER", service.lifecycleEvents(student).get(0).eventType());
        assertEquals("Lycée de destination", service.lifecycleEvents(student).get(0).destinationSchool());
    }

    @Test
    void archivalRequiresNoActiveEnrollmentAndIsTerminal() {
        UUID year = createYear("OPEN");
        UUID classId = createClass(year, "10E", null);
        UUID actor = createActor();
        UUID activeStudent = createStudent();
        createRawEnrollment(activeStudent, year, classId, "ARCHIVE-ACTIVE-" + token(), actor);
        ResponseStatusException error = assertThrows(ResponseStatusException.class, () ->
                transactions.execute(status -> {
                    service.archiveStudent(activeStudent, "Archivage", actor);
                    return null;
                }));
        assertEquals(409, error.getStatusCode().value());

        UUID archivedStudent = createStudent();
        UUID oldEnrollment = createRawEnrollment(archivedStudent, year, classId, "ARCHIVE-OLD-" + token(), actor);
        transactions.execute(status -> {
            service.cancelEnrollment(oldEnrollment, new EnrollmentCancellationRequest("Dossier clôturé"), actor);
            return null;
        });
        transactions.execute(status -> {
            service.archiveStudent(archivedStudent, "Fin de conservation", actor);
            return null;
        });
        assertEquals("ARCHIVED", jdbc.queryForObject("SELECT status FROM student WHERE id = ?", String.class, archivedStudent));
        assertEquals(1, jdbc.queryForObject("SELECT count(*)::int FROM student_lifecycle_event WHERE student_id = ? AND event_type = 'ARCHIVAL'", Integer.class, archivedStudent));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE student SET status = 'ACTIVE' WHERE id = ?", archivedStudent));
    }

    @Test
    void guardianRelationshipIsSpecificToEachStudentAndUnlinkKeepsGuardianRecord() {
        UUID actor = createActor();
        UUID first = createStudent();
        UUID second = createStudent();
        UUID guardian = jdbc.queryForObject("""
                INSERT INTO legal_guardian(first_name, last_name, relationship, phone)
                VALUES ('Amadou', 'Traoré', 'Parent', '70000000') RETURNING id
                """, UUID.class);
        jdbc.update("""
                INSERT INTO student_guardian(student_id, guardian_id, relationship, is_primary, receives_notifications)
                VALUES (?, ?, 'Père', TRUE, TRUE), (?, ?, 'Tuteur', TRUE, FALSE)
                """, first, guardian, second, guardian);
        transactions.execute(status -> {
            guardianService.updateLink(second, guardian, new GuardianLinkUpdateRequest("Oncle", true, true), actor);
            guardianService.updateGuardian(first, guardian,
                    new GuardianUpdateRequest("Mamadou", "Traoré", "71112233", null, "Bamako", "Commerçant"), actor);
            return null;
        });
        assertEquals("Père", guardianService.list(first).get(0).relationship());
        assertEquals("Oncle", guardianService.list(second).get(0).relationship());
        assertEquals("Mamadou", guardianService.list(second).get(0).firstName());
        transactions.execute(status -> {
            guardianService.unlink(first, guardian, actor);
            return null;
        });
        assertEquals(0, guardianService.list(first).size());
        assertEquals(1, guardianService.list(second).size());
        assertEquals(1, jdbc.queryForObject("SELECT count(*)::int FROM legal_guardian WHERE id = ?", Integer.class, guardian));
    }

    @Test
    void annualDecisionPolicyCanConfigureRepeatLimitsBeforeTheYearIsClosed() {
        UUID year = createYear("OPEN");
        UUID level = jdbc.queryForObject(
                "SELECT id FROM class_level WHERE code = '10E'", UUID.class);
        UUID actor = createActor();

        transactions.execute(status -> {
            annualDecisionService.savePolicy(new AnnualDecisionPolicyRequest(
                    year, level, new java.math.BigDecimal("10"), new java.math.BigDecimal("7"),
                    new java.math.BigDecimal("16"), new java.math.BigDecimal("14"),
                    new java.math.BigDecimal("12"), new java.math.BigDecimal("10"),
                    new java.math.BigDecimal("7"), 1, 0), actor);
            return null;
        });

        var policy = annualDecisionService.policy(year, level);
        assertEquals(1, policy.get("maxTotalRepeats"));
        assertEquals(0, policy.get("maxRepeatsSameLevel"));
    }

    @Test
    void rejectsSecondRepeatAtTheSameClassLevelDuringApproval() {
        UUID actor = createActor();
        UUID firstYear = createYear("CLOSED");
        UUID firstClass = createClass(firstYear, "10E", null);
        UUID student = createStudent();
        UUID firstEnrollment = createRawEnrollment(
                student, firstYear, firstClass, "REPEAT-HISTORY-1-" + token(), actor);
        createApprovedAnnualDecision(firstEnrollment, firstYear, actor, "REPEAT");

        UUID currentYear = createYear("CLOSED");
        UUID currentClass = createClass(currentYear, "10E", null);
        UUID currentEnrollment = createRawEnrollment(
                student, currentYear, currentClass, "REPEAT-HISTORY-2-" + token(), actor);
        verifyRepeatHistory(student, actor);
        UUID pendingDecision = createPendingAnnualDecision(
                currentEnrollment, currentYear, actor, "REPEAT");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> transactions.execute(status -> {
                    annualDecisionService.review(pendingDecision,
                            new AnnualDecisionReviewRequest("APPROVED", "Redoublement proposé"), actor);
                    return null;
                }));

        assertEquals(409, error.getStatusCode().value());
        assertEquals("PROPOSED", jdbc.queryForObject(
                "SELECT workflow_status FROM annual_student_decision WHERE id = ?",
                String.class, pendingDecision));
    }

    @Test
    void rejectsRepeatWhenConfiguredTotalLimitIsAlreadyReached() {
        UUID actor = createActor();
        UUID student = createStudent();

        UUID firstYear = createYear("CLOSED");
        UUID firstClass = createClass(firstYear, "10E", null);
        UUID firstEnrollment = createRawEnrollment(
                student, firstYear, firstClass, "REPEAT-TOTAL-1-" + token(), actor);
        createApprovedAnnualDecision(firstEnrollment, firstYear, actor, "REPEAT");

        UUID secondYear = createYear("CLOSED");
        UUID secondClass = createClass(secondYear, "11E", null);
        UUID secondEnrollment = createRawEnrollment(
                student, secondYear, secondClass, "REPEAT-TOTAL-2-" + token(), actor);
        createApprovedAnnualDecision(secondEnrollment, secondYear, actor, "REPEAT");

        UUID currentYear = createYear("CLOSED");
        UUID currentClass = createClass(currentYear, "12E", null);
        UUID currentEnrollment = createRawEnrollment(
                student, currentYear, currentClass, "REPEAT-TOTAL-3-" + token(), actor);
        verifyRepeatHistory(student, actor);
        UUID pendingDecision = createPendingAnnualDecision(
                currentEnrollment, currentYear, actor, "REPEAT");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> transactions.execute(status -> {
                    annualDecisionService.review(pendingDecision,
                            new AnnualDecisionReviewRequest("APPROVED", "Troisième redoublement"), actor);
                    return null;
                }));

        assertEquals(409, error.getStatusCode().value());
        assertEquals("PROPOSED", jdbc.queryForObject(
                "SELECT workflow_status FROM annual_student_decision WHERE id = ?",
                String.class, pendingDecision));
    }

    @Test
    void externalRepeatHistoryMustBeReviewedAndIsCountedBeforeApproval() {
        UUID actor = createActor();
        UUID student = createStudent();
        UUID year = createYear("CLOSED");
        UUID classId = createClass(year, "10E", null);
        UUID enrollment = createRawEnrollment(
                student, year, classId, "EXT-REPEAT-CURRENT-" + token(), actor);
        UUID decision = createPendingAnnualDecision(enrollment, year, actor, "REPEAT");

        ResponseStatusException unreviewed = assertThrows(ResponseStatusException.class,
                () -> transactions.execute(status -> {
                    annualDecisionService.review(decision,
                            new AnnualDecisionReviewRequest("APPROVED", "Validation"), actor);
                    return null;
                }));
        assertEquals(409, unreviewed.getStatusCode().value());

        UUID tenthLevel = jdbc.queryForObject(
                "SELECT id FROM class_level WHERE code = '10E'", UUID.class);
        transactions.execute(status -> {
            service.addExternalRepeatHistory(student, new ExternalRepeatHistoryRequest(
                    tenthLevel, "2024-2025", "Ancien lycée", "Redoublement en 10e"), actor);
            service.reviewRepeatHistory(student,
                    new RepeatHistoryReviewRequest(true, "Dossier scolaire précédent examiné"), actor);
            return null;
        });

        ResponseStatusException repeatedLevel = assertThrows(ResponseStatusException.class,
                () -> transactions.execute(status -> {
                    annualDecisionService.review(decision,
                            new AnnualDecisionReviewRequest("APPROVED", "Validation"), actor);
                    return null;
                }));
        assertEquals(409, repeatedLevel.getStatusCode().value());
        assertEquals("PROPOSED", jdbc.queryForObject(
                "SELECT workflow_status FROM annual_student_decision WHERE id = ?",
                String.class, decision));
    }

    @Test
    void addingOrVoidingExternalRepeatHistoryReopensItsVerification() {
        UUID actor = createActor();
        UUID student = createStudent();
        UUID level = jdbc.queryForObject(
                "SELECT id FROM class_level WHERE code = '11E'", UUID.class);

        transactions.execute(status -> {
            service.reviewRepeatHistory(student,
                    new RepeatHistoryReviewRequest(true, "Aucun redoublement antérieur"), actor);
            return null;
        });
        assertTrue(service.repeatHistory(student).reviewed());

        UUID historyId = transactions.execute(status -> service.addExternalRepeatHistory(
                student, new ExternalRepeatHistoryRequest(level, "2023-2024",
                        "Établissement précédent", "Redoublement déclaré"), actor));
        assertFalse(service.repeatHistory(student).reviewed());

        transactions.execute(status -> {
            service.reviewRepeatHistory(student,
                    new RepeatHistoryReviewRequest(true, "Pièce scolaire vérifiée"), actor);
            service.voidExternalRepeatHistory(student, historyId,
                    new RepeatHistoryVoidRequest("Saisie erronée"), actor);
            return null;
        });

        var overview = service.repeatHistory(student);
        assertFalse(overview.reviewed());
        assertEquals(1, overview.entries().size());
        assertTrue(overview.entries().get(0).voided());
        assertEquals("Saisie erronée", overview.entries().get(0).voidReason());
    }

    @Test
    void concurrentRepeatApprovalsCannotBypassSameLevelLimit() throws Exception {
        UUID actor = createActor();
        UUID student = createStudent();
        UUID firstYear = createYear("CLOSED");
        UUID secondYear = createYear("CLOSED");
        UUID firstClass = createClass(firstYear, "10E", null);
        UUID secondClass = createClass(secondYear, "10E", null);
        UUID firstEnrollment = createRawEnrollment(
                student, firstYear, firstClass, "REPEAT-RACE-1-" + token(), actor);
        UUID secondEnrollment = createRawEnrollment(
                student, secondYear, secondClass, "REPEAT-RACE-2-" + token(), actor);
        verifyRepeatHistory(student, actor);
        UUID firstDecision = createPendingAnnualDecision(firstEnrollment, firstYear, actor, "REPEAT");
        UUID secondDecision = createPendingAnnualDecision(secondEnrollment, secondYear, actor, "REPEAT");
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<Boolean> first = executor.submit(
                    () -> approveRepeatConcurrently(start, firstDecision, actor));
            Future<Boolean> second = executor.submit(
                    () -> approveRepeatConcurrently(start, secondDecision, actor));

            boolean firstApproved = first.get(15, TimeUnit.SECONDS);
            boolean secondApproved = second.get(15, TimeUnit.SECONDS);

            assertTrue(firstApproved ^ secondApproved,
                    "Une seule décision de redoublement au même niveau peut être approuvée.");
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*)::int FROM annual_student_decision d
                    JOIN enrollment e ON e.id = d.enrollment_id
                    JOIN school_class sc ON sc.id = e.school_class_id
                    WHERE e.student_id = ? AND sc.class_level_id = ?
                      AND d.proposed_outcome = 'REPEAT' AND d.workflow_status = 'APPROVED'
                    """, Integer.class, student, firstClassLevelId()));
        } finally {
            executor.shutdownNow();
        }
    }

    private boolean approveRepeatConcurrently(CyclicBarrier start, UUID decisionId, UUID actor)
            throws Exception {
        start.await(10, TimeUnit.SECONDS);
        try {
            transactions.execute(status -> {
                annualDecisionService.review(decisionId,
                        new AnnualDecisionReviewRequest("APPROVED", "Contrôle de concurrence"), actor);
                return null;
            });
            return true;
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode().value() == 409) return false;
            throw ex;
        }
    }

    private UUID firstClassLevelId() {
        return jdbc.queryForObject("SELECT id FROM class_level WHERE code = '10E'", UUID.class);
    }

    @Test
    void allowsFirstRepeatWhenNoHistoricalRepeatExists() {
        UUID actor = createActor();
        UUID year = createYear("CLOSED");
        UUID classId = createClass(year, "10E", null);
        UUID student = createStudent();
        UUID enrollment = createRawEnrollment(
                student, year, classId, "REPEAT-FIRST-" + token(), actor);
        verifyRepeatHistory(student, actor);
        UUID decision = createPendingAnnualDecision(enrollment, year, actor, "REPEAT");

        transactions.execute(status -> {
            annualDecisionService.review(decision,
                    new AnnualDecisionReviewRequest("APPROVED", "Premier redoublement"), actor);
            return null;
        });

        assertEquals("APPROVED", jdbc.queryForObject(
                "SELECT workflow_status FROM annual_student_decision WHERE id = ?",
                String.class, decision));
    }

    @Test
    void concurrentAdmissionsCannotExceedTheLastAvailableSeat() throws Exception {
        UUID year = createYear("OPEN");
        UUID classId = createClass(year, "10E", 1);
        UUID actor = createActor();
        UUID firstStudent = createStudent();
        UUID secondStudent = createStudent();
        CyclicBarrier startTogether = new CyclicBarrier(2);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Boolean> first = pool.submit(() -> attemptConcurrentAdmission(
                    startTogether, firstStudent, year, classId, actor));
            Future<Boolean> second = pool.submit(() -> attemptConcurrentAdmission(
                    startTogether, secondStudent, year, classId, actor));

            boolean firstSucceeded = first.get(20, TimeUnit.SECONDS);
            boolean secondSucceeded = second.get(20, TimeUnit.SECONDS);

            assertNotEquals(firstSucceeded, secondSucceeded,
                    "Une seule transaction doit obtenir la dernière place disponible.");
            assertEquals(1, jdbc.queryForObject(
                    "SELECT count(*)::int FROM enrollment WHERE school_class_id = ? AND status = 'ACTIVE'",
                    Integer.class, classId));
        } finally {
            pool.shutdownNow();
        }
    }

    private boolean attemptConcurrentAdmission(CyclicBarrier barrier, UUID student,
            UUID year, UUID classId, UUID actor) throws Exception {
        try {
            return Boolean.TRUE.equals(transactions.execute(status -> {
                try {
                    barrier.await(10, TimeUnit.SECONDS);
                } catch (Exception ex) {
                    throw new IllegalStateException(ex);
                }
                service.createEnrollment(
                        enrollmentRequest(student, year, classId, "RACE-" + token(), null), actor);
                return true;
            }));
        } catch (ResponseStatusException expectedCapacityConflict) {
            assertEquals(409, expectedCapacityConflict.getStatusCode().value());
            return false;
        }
    }

    private UUID createYear(String status) {
        String suffix = token();
        return jdbc.queryForObject("""
                INSERT INTO academic_year(label, start_date, end_date, status, is_active)
                VALUES (?, DATE '2025-10-01', DATE '2026-07-31', ?, ?)
                RETURNING id
                """, UUID.class, "IT-" + suffix, status, "OPEN".equals(status));
    }

    private UUID createClass(UUID year, String levelCode, Integer capacity) {
        UUID level = jdbc.queryForObject(
                "SELECT id FROM class_level WHERE code = ?", UUID.class, levelCode);
        return jdbc.queryForObject("""
                INSERT INTO school_class(academic_year_id, class_level_id, name, capacity)
                VALUES (?, ?, ?, ?)
                RETURNING id
                """, UUID.class, year, level, levelCode + "-" + token(), capacity);
    }

    private UUID createStudent() {
        return jdbc.queryForObject("""
                INSERT INTO student(student_number, first_name, last_name)
                VALUES (?, 'Integration', ?)
                RETURNING id
                """, UUID.class, "AS-IT-" + token(), "Student-" + token());
    }

    private UUID createActor() {
        return jdbc.queryForObject("""
                INSERT INTO app_user(username, password_hash, first_name, last_name,
                                     must_change_password)
                VALUES (?, 'not-used-in-test', 'Test', 'Actor', FALSE)
                RETURNING id
                """, UUID.class, "it-actor-" + token());
    }

    private UUID createRawEnrollment(UUID student, UUID year, UUID classId,
            String number, UUID actor) {
        return jdbc.queryForObject("""
                INSERT INTO enrollment(student_id, academic_year_id, school_class_id,
                                        student_status, enrollment_number)
                VALUES (?, ?, ?, 'REGULIER', ?)
                RETURNING id
                """, UUID.class, student, year, classId, number);
    }

    private void verifyRepeatHistory(UUID studentId, UUID actorId) {
        transactions.execute(status -> {
            service.reviewRepeatHistory(studentId,
                    new RepeatHistoryReviewRequest(true, "Historique scolaire vérifié pour le test"), actorId);
            return null;
        });
    }

    private UUID createPendingAnnualDecision(UUID enrollment, UUID year,
            UUID actor, String outcome) {
        UUID period = jdbc.queryForObject("""
                INSERT INTO school_period(academic_year_id, code, label, period_type,
                                          sequence_number, start_date, end_date, status)
                VALUES (?, ?, 'Trimestre de test', 'TRIMESTER', 1,
                        DATE '2025-10-01', DATE '2025-12-31', 'CLOSED')
                RETURNING id
                """, UUID.class, year, "PENDING-T1-" + token());

        jdbc.update("""
                INSERT INTO report_card(enrollment_id, school_period_id, academic_year_id,
                                        status, grade_scale, general_average,
                                        header_snapshot, content_snapshot, published_by)
                VALUES (?, ?, ?, 'PUBLISHED', 20, 12,
                        '{}'::jsonb, '{}'::jsonb, ?)
                """, enrollment, period, year, actor);

        UUID annualReport = jdbc.queryForObject("""
                INSERT INTO annual_report_card(enrollment_id, academic_year_id, status,
                        grade_scale, general_average, available_trimesters,
                        header_snapshot, content_snapshot, published_by)
                VALUES (?, ?, 'PUBLISHED', 20, 12, 1, '{}'::jsonb, '{}'::jsonb, ?)
                RETURNING id
                """, UUID.class, enrollment, year, actor);

        return jdbc.queryForObject("""
                INSERT INTO annual_student_decision(enrollment_id, annual_report_card_id,
                        proposed_outcome, workflow_status, council_comment, proposed_by)
                VALUES (?, ?, ?, 'PROPOSED', 'Proposition du conseil', ?)
                RETURNING id
                """, UUID.class, enrollment, annualReport, outcome, actor);
    }

    private void createApprovedAnnualDecision(UUID enrollment, UUID year,
            UUID actor, String outcome) {
        UUID period = jdbc.queryForObject("""
                INSERT INTO school_period(academic_year_id, code, label, period_type,
                                          sequence_number, start_date, end_date, status)
                VALUES (?, ?, 'Trimestre de test', 'TRIMESTER', 1,
                        DATE '2025-10-01', DATE '2025-12-31', 'CLOSED')
                RETURNING id
                """, UUID.class, year, "T1-" + token());

        jdbc.update("""
                INSERT INTO report_card(enrollment_id, school_period_id, academic_year_id,
                                        status, grade_scale, general_average,
                                        header_snapshot, content_snapshot, published_by)
                VALUES (?, ?, ?, 'PUBLISHED', 20, 12,
                        '{}'::jsonb, '{}'::jsonb, ?)
                """, enrollment, period, year, actor);

        UUID annualReport = jdbc.queryForObject("""
                INSERT INTO annual_report_card(enrollment_id, academic_year_id, status,
                        grade_scale, general_average, available_trimesters,
                        header_snapshot, content_snapshot, published_by)
                VALUES (?, ?, 'PUBLISHED', 20, 12, 1, '{}'::jsonb, '{}'::jsonb, ?)
                RETURNING id
                """, UUID.class, enrollment, year, actor);

        jdbc.update("""
                INSERT INTO annual_student_decision(enrollment_id, annual_report_card_id,
                        proposed_outcome, workflow_status, council_comment,
                        proposed_by, reviewed_by, reviewed_at)
                VALUES (?, ?, ?, 'APPROVED', 'Décision de test', ?, ?, now())
                """, enrollment, annualReport, outcome, actor, actor);
    }

    private EnrollmentRequest enrollmentRequest(UUID student, UUID year,
            UUID classId, String number, String previousSchool) {
        return new EnrollmentRequest(student, year, classId, "REGULIER",
                number, null, previousSchool, null);
    }

    private static String token() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
