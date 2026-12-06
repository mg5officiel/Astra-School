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

import ml.astraschool.dto.students.EnrollmentProgressionRequest;
import ml.astraschool.dto.students.EnrollmentRequest;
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
