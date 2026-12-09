package ml.astraschool.service;

import static org.junit.jupiter.api.Assertions.*;

import java.math.BigDecimal;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import ml.astraschool.dto.finance.FeeScheduleRequest;
import ml.astraschool.dto.finance.PaymentCancellationRequest;
import ml.astraschool.dto.finance.PaymentRequest;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfEnvironmentVariable(named = "PGHOST", matches = ".+")
class FinancePostgresIntegrationTest {
    private static JdbcTemplate jdbc;
    private static FinanceService service;
    private static TransactionTemplate transactions;

    @BeforeAll
    static void migratePostgresSchema() {
        String schema = "astra_fin_it_" + token();
        String host = System.getenv("PGHOST");
        String port = System.getenv().getOrDefault("PGPORT", "5432");
        String database = System.getenv().getOrDefault("PGDATABASE", "postgres");
        String username = System.getenv().getOrDefault("PGUSER", "postgres");
        String password = System.getenv().getOrDefault("PGPASSWORD", "");
        DataSource ds = new DriverManagerDataSource(
                "jdbc:postgresql://" + host + ":" + port + "/" + database + "?currentSchema=" + schema,
                username, password);
        Flyway.configure().dataSource(ds).schemas(schema).defaultSchema(schema)
                .locations("classpath:db/migration").load().migrate();
        jdbc = new JdbcTemplate(ds);
        service = new FinanceService(jdbc);
        transactions = new TransactionTemplate(new DataSourceTransactionManager(ds));
    }

    @AfterEach
    void closeOpenYears() {
        jdbc.update("UPDATE academic_year SET status = 'CLOSED', is_active = FALSE WHERE status = 'OPEN'");
    }

    @Test
    void tuitionIsGeneratedOnlyForNonRegularStudentsAndOtherFeesForEveryone() {
        UUID year = createYear();
        UUID classId = createClass(year);
        UUID actor = createActor();
        UUID regular = createEnrollment(year, classId, "REGULIER");
        UUID nonRegular = createEnrollment(year, classId, "NON_REGULIER");
        createSchedule(year, "SCOLARITE", "150000");
        createSchedule(year, "TENUE_SCOLAIRE", "10000");
        createSchedule(year, "MASSE_GARANTIE", "5000");

        int first = transactions.execute(s -> service.generateCharges(year, actor));
        int second = transactions.execute(s -> service.generateCharges(year, actor));

        assertEquals(5, first);
        assertEquals(0, second);
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*)::int FROM student_charge ch
                JOIN fee_schedule fs ON fs.id = ch.fee_schedule_id
                JOIN fee_type ft ON ft.id = fs.fee_type_id
                WHERE ch.enrollment_id = ? AND ft.code = 'SCOLARITE'
                """, Integer.class, nonRegular));
        assertEquals(0, jdbc.queryForObject("""
                SELECT count(*)::int FROM student_charge ch
                JOIN fee_schedule fs ON fs.id = ch.fee_schedule_id
                JOIN fee_type ft ON ft.id = fs.fee_type_id
                WHERE ch.enrollment_id = ? AND ft.code = 'SCOLARITE'
                """, Integer.class, regular));
        assertEquals(2, jdbc.queryForObject("""
                SELECT count(*)::int FROM student_charge
                WHERE enrollment_id = ?
                """, Integer.class, regular));
    }

    @Test
    void partialPaymentCreatesReceiptAndCancellationRestoresOutstandingBalance() {
        UUID year = createYear();
        UUID classId = createClass(year);
        UUID actor = createActor();
        UUID enrollment = createEnrollment(year, classId, "REGULIER");
        createSchedule(year, "TENUE_SCOLAIRE", "100000");
        transactions.execute(s -> service.generateCharges(year, actor));
        UUID charge = jdbc.queryForObject("SELECT id FROM student_charge WHERE enrollment_id = ?",
                UUID.class, enrollment);

        UUID payment = transactions.execute(s -> service.registerPayment(
                new PaymentRequest(enrollment, new BigDecimal("30000"), "CASH",
                        null, "Premier versement",
                        java.util.List.of(new PaymentRequest.Allocation(charge, new BigDecimal("30000")))),
                actor));

        assertEquals(new BigDecimal("70000.00"), jdbc.queryForObject("""
                SELECT amount_due - (SELECT COALESCE(SUM(pa.amount_allocated), 0)
                  FROM payment_allocation pa JOIN payment p ON p.id = pa.payment_id
                 WHERE pa.student_charge_id = ch.id AND p.status = 'CONFIRMED')
                FROM student_charge ch WHERE ch.id = ?
                """, BigDecimal.class, charge));
        assertEquals("PARTIAL", jdbc.queryForObject(
                "SELECT status FROM student_charge WHERE id = ?", String.class, charge));
        assertEquals(1, jdbc.queryForObject("SELECT count(*)::int FROM receipt WHERE payment_id = ?",
                Integer.class, payment));

        transactions.execute(s -> {
            service.cancelPayment(payment, "Erreur de caisse", actor);
            return null;
        });

        assertEquals("CANCELLED", jdbc.queryForObject(
                "SELECT status FROM payment WHERE id = ?", String.class, payment));
        assertEquals("UNPAID", jdbc.queryForObject(
                "SELECT status FROM student_charge WHERE id = ?", String.class, charge));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*)::int FROM payment_cancellation
                 WHERE payment_id = ? AND reason = 'Erreur de caisse'
                """, Integer.class, payment));
        assertEquals(1, jdbc.queryForObject("SELECT count(*)::int FROM receipt WHERE payment_id = ?",
                Integer.class, payment));
    }

    @Test
    void paymentHistoryCanBeFilteredByAcademicYearWithoutLosingAllYearsView() {
        UUID firstYear = createYear();
        UUID firstEnrollment = createPaidEnrollment(firstYear);
        jdbc.update("UPDATE academic_year SET status = 'CLOSED', is_active = FALSE WHERE id = ?", firstYear);

        UUID secondYear = createYear();
        UUID secondEnrollment = createPaidEnrollment(secondYear);

        assertEquals(1, service.payments(firstEnrollment, firstYear).size());
        assertEquals(0, service.payments(firstEnrollment, secondYear).size());
        assertEquals(1, service.payments(secondEnrollment, secondYear).size());
        assertEquals(0, service.payments(secondEnrollment, firstYear).size());
        assertEquals(1, service.payments(firstEnrollment, null).size());
        assertEquals(1, service.payments(secondEnrollment, null).size());
    }

    private UUID createPaidEnrollment(UUID year) {
        UUID classId = createClass(year);
        UUID actor = createActor();
        UUID enrollment = createEnrollment(year, classId, "REGULIER");
        createSchedule(year, "TENUE_SCOLAIRE", "25000");
        transactions.execute(status -> service.generateCharges(year, actor));
        UUID charge = jdbc.queryForObject(
                "SELECT id FROM student_charge WHERE enrollment_id = ?", UUID.class, enrollment);
        transactions.execute(status -> service.registerPayment(
                new PaymentRequest(enrollment, new BigDecimal("10000"), "CASH",
                        null, "Test historique par année",
                        java.util.List.of(new PaymentRequest.Allocation(
                                charge, new BigDecimal("10000")))), actor));
        return enrollment;
    }

    @Test
    void databaseRejectsPaymentAllocatedAboveChargeBalanceAndRollsBackPayment() {
        UUID year = createYear();
        UUID classId = createClass(year);
        UUID actor = createActor();
        UUID enrollment = createEnrollment(year, classId, "REGULIER");
        createSchedule(year, "MASSE_GARANTIE", "5000");
        transactions.execute(s -> service.generateCharges(year, actor));
        UUID charge = jdbc.queryForObject("SELECT id FROM student_charge WHERE enrollment_id = ?",
                UUID.class, enrollment);

        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () ->
                transactions.execute(s -> service.registerPayment(
                        new PaymentRequest(enrollment, new BigDecimal("6000"), "CASH",
                                null, null,
                                java.util.List.of(new PaymentRequest.Allocation(charge, new BigDecimal("6000")))),
                        actor)));
        assertEquals(0, jdbc.queryForObject("SELECT count(*)::int FROM payment WHERE enrollment_id = ?",
                Integer.class, enrollment));
    }

    @Test
    void concurrentPartialPaymentsCannotExceedOutstandingChargeBalance() throws Exception {
        UUID year = createYear();
        UUID classId = createClass(year);
        UUID actor = createActor();
        UUID enrollment = createEnrollment(year, classId, "REGULIER");
        createSchedule(year, "TENUE_SCOLAIRE", "100000");
        transactions.execute(status -> service.generateCharges(year, actor));
        UUID charge = jdbc.queryForObject(
                "SELECT id FROM student_charge WHERE enrollment_id = ?", UUID.class, enrollment);
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<Boolean> first = executor.submit(
                    () -> attemptConcurrentPayment(start, enrollment, charge, actor));
            Future<Boolean> second = executor.submit(
                    () -> attemptConcurrentPayment(start, enrollment, charge, actor));

            boolean firstAccepted = first.get(15, TimeUnit.SECONDS);
            boolean secondAccepted = second.get(15, TimeUnit.SECONDS);

            assertTrue(firstAccepted ^ secondAccepted,
                    "Un seul versement de 60 000 doit être accepté sur une charge de 100 000.");
            assertEquals(new BigDecimal("60000.00"), jdbc.queryForObject("""
                    SELECT COALESCE(SUM(pa.amount_allocated), 0)
                      FROM payment_allocation pa
                      JOIN payment p ON p.id = pa.payment_id
                     WHERE pa.student_charge_id = ? AND p.status = 'CONFIRMED'
                    """, BigDecimal.class, charge));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*)::int FROM payment
                     WHERE enrollment_id = ? AND status = 'CONFIRMED'
                    """, Integer.class, enrollment));
            assertEquals(1, jdbc.queryForObject("""
                    SELECT count(*)::int FROM receipt r
                    JOIN payment p ON p.id = r.payment_id
                     WHERE p.enrollment_id = ?
                    """, Integer.class, enrollment));
            assertEquals("PARTIAL", jdbc.queryForObject(
                    "SELECT status FROM student_charge WHERE id = ?", String.class, charge));
        } finally {
            executor.shutdownNow();
        }
    }

    private boolean attemptConcurrentPayment(CyclicBarrier start, UUID enrollment,
            UUID charge, UUID actor) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        try {
            transactions.execute(status -> service.registerPayment(
                    new PaymentRequest(enrollment, new BigDecimal("60000"), "CASH",
                            null, "Versement concurrent",
                            java.util.List.of(new PaymentRequest.Allocation(
                                    charge, new BigDecimal("60000")))), actor));
            return true;
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            return false;
        }
    }

    @Test
    void databasePreventsTuitionChargeForRegularStudent() {
        UUID year = createYear();
        UUID classId = createClass(year);
        UUID regular = createEnrollment(year, classId, "REGULIER");
        UUID schedule = createSchedule(year, "SCOLARITE", "120000");
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () ->
                jdbc.update("""
                        INSERT INTO student_charge(enrollment_id, fee_schedule_id, amount_due)
                        VALUES (?, ?, 120000)
                        """, regular, schedule));
    }

    @Test
    void confirmedPaymentAllocationsAndCancellationEvidenceAreImmutable() {
        UUID year = createYear();
        UUID classId = createClass(year);
        UUID actor = createActor();
        UUID enrollment = createEnrollment(year, classId, "REGULIER");
        createSchedule(year, "TENUE_SCOLAIRE", "100000");
        transactions.execute(s -> service.generateCharges(year, actor));
        UUID charge = jdbc.queryForObject("SELECT id FROM student_charge WHERE enrollment_id = ?",
                UUID.class, enrollment);
        UUID payment = transactions.execute(s -> service.registerPayment(
                new PaymentRequest(enrollment, new BigDecimal("25000"), "CASH",
                        null, null,
                        java.util.List.of(new PaymentRequest.Allocation(charge, new BigDecimal("25000")))),
                actor));

        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () ->
                jdbc.update("UPDATE payment_allocation SET amount_allocated = 20000 WHERE payment_id = ?",
                        payment));

        transactions.execute(s -> {
            service.cancelPayment(payment, "Correction de caisse", actor);
            return null;
        });

        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () ->
                jdbc.update("UPDATE payment SET amount = 1 WHERE id = ?", payment));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () ->
                jdbc.update("UPDATE payment SET status = 'CONFIRMED' WHERE id = ?", payment));
        assertThrows(org.springframework.dao.DataIntegrityViolationException.class, () ->
                jdbc.update("UPDATE payment_cancellation SET reason = 'Motif altéré' WHERE payment_id = ?",
                        payment));
        assertEquals("Correction de caisse", jdbc.queryForObject(
                "SELECT reason FROM payment_cancellation WHERE payment_id = ?", String.class, payment));
    }

    private UUID createYear() {
        return jdbc.queryForObject("""
                INSERT INTO academic_year(label, start_date, end_date, status, is_active)
                VALUES (?, DATE '2026-10-01', DATE '2027-07-31', 'OPEN', TRUE) RETURNING id
                """, UUID.class, "FIN-" + token());
    }

    private UUID createClass(UUID year) {
        UUID level = jdbc.queryForObject("SELECT id FROM class_level WHERE code = '10E'", UUID.class);
        return jdbc.queryForObject("""
                INSERT INTO school_class(academic_year_id, class_level_id, name)
                VALUES (?, ?, ?) RETURNING id
                """, UUID.class, year, level, "FIN-10E-" + token());
    }

    private UUID createEnrollment(UUID year, UUID classId, String status) {
        UUID student = jdbc.queryForObject("""
                INSERT INTO student(student_number, first_name, last_name)
                VALUES (?, 'Finance', ?) RETURNING id
                """, UUID.class, "FIN-" + token(), token());
        return jdbc.queryForObject("""
                INSERT INTO enrollment(student_id, academic_year_id, school_class_id,
                                       student_status, enrollment_number)
                VALUES (?, ?, ?, ?, ?) RETURNING id
                """, UUID.class, student, year, classId, status, "FIN-ENR-" + token());
    }

    private UUID createSchedule(UUID year, String code, String amount) {
        FeeScheduleRequest request = new FeeScheduleRequest(year, code, null,
                new BigDecimal(amount), null, true);
        return transactions.execute(s -> service.createFeeSchedule(request, createActor()));
    }

    private UUID createActor() {
        return jdbc.queryForObject("""
                INSERT INTO app_user(username, password_hash, first_name, last_name, must_change_password)
                VALUES (?, 'unused', 'Finance', 'Actor', FALSE) RETURNING id
                """, UUID.class, "fin-actor-" + token());
    }

    private static String token() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
