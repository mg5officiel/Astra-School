package ml.astraschool.service;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import javax.sql.DataSource;
import ml.astraschool.dto.admin.AssignRolesRequest;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.transaction.support.TransactionTemplate;

@EnabledIfEnvironmentVariable(named = "PGHOST", matches = ".+")
class AccountSecurityPostgresIntegrationTest {
    private static JdbcTemplate jdbc;
    private static UserAdministrationService users;
    private static LoginAttemptService loginAttempts;
    private static TransactionTemplate transactions;

    @BeforeAll
    static void migrateIsolatedPostgresSchema() {
        String schema = "astra_account_security_it_" + token();
        String host = System.getenv("PGHOST");
        String port = System.getenv().getOrDefault("PGPORT", "5432");
        String database = System.getenv().getOrDefault("PGDATABASE", "postgres");
        String username = System.getenv().getOrDefault("PGUSER", "postgres");
        String password = System.getenv().getOrDefault("PGPASSWORD", "");
        String jdbcUrl = "jdbc:postgresql://" + host + ":" + port + "/" + database
                + "?currentSchema=" + schema;
        DataSource dataSource = new DriverManagerDataSource(jdbcUrl, username, password);

        Flyway.configure().dataSource(dataSource).schemas(schema).defaultSchema(schema)
                .locations("classpath:db/migration").load().migrate();

        jdbc = new JdbcTemplate(dataSource);
        users = new UserAdministrationService(jdbc, new BCryptPasswordEncoder(4));
        loginAttempts = new LoginAttemptService(jdbc, 3, 2);
        transactions = new TransactionTemplate(new DataSourceTransactionManager(dataSource));
    }

    @AfterEach
    void removeUsersCreatedByEachScenario() {
        jdbc.update("DELETE FROM app_user");
    }

    @Test
    void refusesToDisableTheLastActiveAdministrator() {
        UUID admin = createUser("ADMINISTRATEUR");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> transactions.execute(status -> {
                    users.disableUser(admin, createUser("PROVISEUR"));
                    return null;
                }));

        assertEquals(409, error.getStatusCode().value());
        assertTrue(isEnabled(admin));
        assertEquals(1, activeAdministratorCount());
    }

    @Test
    void refusesToRemoveTheLastAdministratorRole() {
        UUID admin = createUser("ADMINISTRATEUR");
        UUID actor = createUser("PROVISEUR");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> transactions.execute(status -> {
                    users.assignRoles(admin, new AssignRolesRequest(List.of("PROVISEUR")), actor);
                    return null;
                }));

        assertEquals(409, error.getStatusCode().value());
        assertEquals(1, activeAdministratorCount());
    }

    @Test
    void serializesConcurrentRemovalOfTwoAdministratorRoles() throws Exception {
        UUID firstAdmin = createUser("ADMINISTRATEUR");
        UUID secondAdmin = createUser("ADMINISTRATEUR");
        UUID actor = createUser("PROVISEUR");
        CyclicBarrier start = new CyclicBarrier(2);
        ExecutorService executor = Executors.newFixedThreadPool(2);

        try {
            Future<Boolean> first = executor.submit(() -> removeAdministratorRole(start, firstAdmin, actor));
            Future<Boolean> second = executor.submit(() -> removeAdministratorRole(start, secondAdmin, actor));

            boolean firstRemoved = first.get(15, TimeUnit.SECONDS);
            boolean secondRemoved = second.get(15, TimeUnit.SECONDS);

            assertTrue(firstRemoved ^ secondRemoved,
                    "Une seule des deux opérations concurrentes doit pouvoir retirer le rôle.");
            assertEquals(1, activeAdministratorCount());
        } finally {
            executor.shutdownNow();
        }
    }

    @Test
    void businessRolePermissionsRespectResponsibilityBoundaries() {
        assertTrue(hasPermission("SECRETAIRE", "GRADE_ENTRY"));
        assertFalse(hasPermission("SECRETAIRE", "GRADE_REVIEW"));
        assertTrue(hasPermission("CENSEUR", "GRADE_REVIEW"));
        assertTrue(hasPermission("ECONOME", "PAYMENT_CREATE"));
        assertFalse(hasPermission("PROMOTEUR", "PAYMENT_CREATE"));
        assertTrue(hasPermission("PROMOTEUR", "FINANCE_OVERVIEW"));
        assertTrue(hasPermission("PROVISEUR", "USER_READ"));
        assertFalse(hasPermission("PROVISEUR", "USER_CREATE"));
        assertFalse(hasPermission("PROVISEUR", "ROLE_ASSIGN"));
        assertEquals(jdbc.queryForObject("SELECT count(*) FROM app_permission", Integer.class),
                jdbc.queryForObject("""
                        SELECT count(*) FROM role_permission rp
                        JOIN app_role r ON r.id = rp.role_id
                        WHERE r.code = 'ADMINISTRATEUR'
                        """, Integer.class));
    }

    @Test
    void locksAccountAfterConfiguredNumberOfBadPasswordsAndAuditsIt() {
        UUID user = createUser("SECRETAIRE");
        String username = username(user);

        loginAttempts.recordFailure(username);
        loginAttempts.recordFailure(username);
        assertEquals(2, failedAttempts(user));
        assertFalse(isCurrentlyLocked(user));

        loginAttempts.recordFailure(username);

        assertEquals(3, failedAttempts(user));
        assertTrue(isCurrentlyLocked(user));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*)::int FROM audit_log
                 WHERE entity_type = 'APP_USER' AND entity_id = ?
                   AND action = 'LOGIN_TEMPORARY_LOCK'
                """, Integer.class, user.toString()));
    }

    @Test
    void successfulAuthenticationClearsFailedAttemptsAndLock() {
        UUID user = createUser("ECONOME");
        String username = username(user);
        loginAttempts.recordFailure(username);
        loginAttempts.recordFailure(username);
        loginAttempts.recordFailure(username);

        loginAttempts.recordSuccess(user);

        assertEquals(0, failedAttempts(user));
        assertFalse(isCurrentlyLocked(user));
    }

    @Test
    void teachersCanUseAssignedPedagogyButCannotReadGlobalStudentDirectories() {
        assertFalse(hasPermission("ENSEIGNANT", "STUDENT_READ"));
        assertFalse(hasPermission("ENSEIGNANT", "ENROLLMENT_READ"));
        assertTrue(hasPermission("ENSEIGNANT", "TEACHER_ASSIGNMENT_READ"));
        assertTrue(hasPermission("ENSEIGNANT", "ASSESSMENT_READ"));
        assertTrue(hasPermission("ENSEIGNANT", "GRADE_READ"));
        assertTrue(hasPermission("ENSEIGNANT", "GRADE_ENTRY"));
    }

    @Test
    void failedLoginDoesNotChangeDisabledAccount() {
        UUID user = createUser("ENSEIGNANT");
        jdbc.update("UPDATE app_user SET is_enabled = FALSE WHERE id = ?", user);

        loginAttempts.recordFailure(username(user));

        assertEquals(0, failedAttempts(user));
        assertFalse(isCurrentlyLocked(user));
    }

    private boolean removeAdministratorRole(CyclicBarrier start, UUID target, UUID actor) throws Exception {
        start.await(10, TimeUnit.SECONDS);
        try {
            transactions.execute(status -> {
                users.assignRoles(target, new AssignRolesRequest(List.of("PROVISEUR")), actor);
                return null;
            });
            return true;
        } catch (ResponseStatusException ex) {
            if (ex.getStatusCode().value() == 409) return false;
            throw ex;
        }
    }

    private boolean hasPermission(String role, String permission) {
        return Boolean.TRUE.equals(jdbc.queryForObject("""
                SELECT EXISTS(
                    SELECT 1 FROM app_role r
                    JOIN role_permission rp ON rp.role_id = r.id
                    JOIN app_permission p ON p.id = rp.permission_id
                    WHERE r.code = ? AND p.code = ?
                )
                """, Boolean.class, role, permission));
    }

    private UUID createUser(String role) {
        UUID id = jdbc.queryForObject("""
                INSERT INTO app_user(username, password_hash, first_name, last_name,
                                     is_enabled, must_change_password)
                VALUES (?, 'test-hash', 'Test', 'Security', TRUE, FALSE)
                RETURNING id
                """, UUID.class, "it-" + token());
        jdbc.update("""
                INSERT INTO user_role(user_id, role_id)
                SELECT ?, id FROM app_role WHERE code = ?
                """, id, role);
        return id;
    }

    private String username(UUID id) {
        return jdbc.queryForObject("SELECT username FROM app_user WHERE id = ?", String.class, id);
    }

    private int failedAttempts(UUID id) {
        return jdbc.queryForObject("SELECT failed_login_attempts FROM app_user WHERE id = ?", Integer.class, id);
    }

    private boolean isCurrentlyLocked(UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT COALESCE(locked_until > now(), FALSE) FROM app_user WHERE id = ?",
                Boolean.class, id));
    }

    private boolean isEnabled(UUID id) {
        return Boolean.TRUE.equals(jdbc.queryForObject(
                "SELECT is_enabled FROM app_user WHERE id = ?", Boolean.class, id));
    }

    private long activeAdministratorCount() {
        return jdbc.queryForObject("""
                SELECT count(DISTINCT u.id) FROM app_user u
                JOIN user_role ur ON ur.user_id = u.id
                JOIN app_role r ON r.id = ur.role_id
                WHERE r.code = 'ADMINISTRATEUR' AND u.is_enabled = TRUE
                """, Long.class);
    }

    private static String token() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
