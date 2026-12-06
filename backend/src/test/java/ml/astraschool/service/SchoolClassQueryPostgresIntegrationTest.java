package ml.astraschool.service;

import static org.junit.jupiter.api.Assertions.*;

import java.lang.reflect.Method;
import java.util.List;
import java.util.UUID;

import javax.sql.DataSource;

import ml.astraschool.controller.SchoolClassQueryController;
import ml.astraschool.dto.students.SchoolClassOption;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.access.prepost.PreAuthorize;
import org.flywaydb.core.Flyway;
import org.springframework.web.bind.annotation.RequestParam;

@EnabledIfEnvironmentVariable(named = "PGHOST", matches = ".+")
class SchoolClassQueryPostgresIntegrationTest {

    private static JdbcTemplate jdbc;
    private static SchoolClassQueryService service;

    @BeforeAll
    static void migrateIsolatedPostgresSchema() {
        String schema = "astra_class_query_it_" + token();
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
        service = new SchoolClassQueryService(jdbc);
    }

    @AfterEach
    void closeOpenYears() {
        jdbc.update("UPDATE academic_year SET status = 'CLOSED', is_active = FALSE WHERE status = 'OPEN'");
    }

    @Test
    void returnsOnlyActiveClassesForRequestedAcademicYearInPedagogicalOrder() {
        UUID year = createYear("OPEN");
        UUID otherYear = createYear("PLANNED");
        UUID tenth = createClass(year, "10E", null, null, true);
        UUID eleventh = createClass(year, "11E", null, null, true);
        createClass(year, "12E", null, null, false);
        createClass(otherYear, "10E", null, null, true);

        List<SchoolClassOption> result = service.list(year);

        assertEquals(2, result.size());
        assertEquals(List.of(tenth, eleventh), result.stream().map(SchoolClassOption::id).toList());
        assertTrue(result.stream().allMatch(option -> year.equals(option.academicYearId())));
        assertEquals("10E", result.get(0).classLevelCode());
        assertEquals("11E", result.get(1).classLevelCode());
    }

    @Test
    void returnsSeriesAndNullableCapacityWithoutLosingClassRows() {
        UUID year = createYear("OPEN");
        UUID series = jdbc.queryForObject("""
                INSERT INTO series(code, label, description)
                VALUES (?, 'Terminale Sciences', 'Série de test')
                RETURNING id
                """, UUID.class, "IT-" + token());
        UUID withoutSeries = createClass(year, "10E", null, null, true);
        UUID withSeries = createClass(year, "12E", series, 35, true);

        List<SchoolClassOption> result = service.list(year);

        assertEquals(2, result.size());
        SchoolClassOption first = result.stream().filter(option -> option.id().equals(withoutSeries))
                .findFirst().orElseThrow();
        SchoolClassOption second = result.stream().filter(option -> option.id().equals(withSeries))
                .findFirst().orElseThrow();

        assertNull(first.seriesCode());
        assertNull(first.seriesLabel());
        assertNull(first.capacity());
        assertEquals(seriesCodeSuffix(series), second.seriesCode());
        assertEquals("Terminale Sciences", second.seriesLabel());
        assertEquals(35, second.capacity());
    }

    @Test
    void countsOnlyActiveEnrollmentsInEachClass() {
        UUID year = createYear("OPEN");
        UUID classId = createClass(year, "10E", null, 30, true);
        UUID activeStudent = createStudent();
        UUID completedStudent = createStudent();
        UUID cancelledStudent = createStudent();

        createEnrollment(activeStudent, year, classId, "ACTIVE");
        createEnrollment(completedStudent, year, classId, "COMPLETED");
        createEnrollment(cancelledStudent, year, classId, "CANCELLED");

        SchoolClassOption option = service.list(year).stream()
                .filter(item -> item.id().equals(classId))
                .findFirst().orElseThrow();

        assertEquals(1, option.activeEnrollmentCount());
        assertEquals(30, option.capacity());
    }

    @Test
    void endpointRequiresEnrollmentReadAuthorityAndMandatoryAcademicYear() throws Exception {
        Method method = SchoolClassQueryController.class.getMethod("list", UUID.class);
        PreAuthorize authorization = method.getAnnotation(PreAuthorize.class);
        assertNotNull(authorization);
        assertEquals("hasAuthority('ENROLLMENT_READ')", authorization.value());

        RequestParam parameter = method.getParameters()[0].getAnnotation(RequestParam.class);
        assertNotNull(parameter);
        assertTrue(parameter.required(), "L'année scolaire doit obligatoirement être précisée.");
    }


    @Test
    void enrollmentReadPermissionIsAssignedToOperationalRolesButNotTeachers() {
        List<String> roles = jdbc.queryForList("""
                SELECT r.code
                  FROM app_role r
                  JOIN role_permission rp ON rp.role_id = r.id
                  JOIN app_permission p ON p.id = rp.permission_id
                 WHERE p.code = 'ENROLLMENT_READ'
                 ORDER BY r.code
                """, String.class);

        assertTrue(roles.containsAll(List.of(
                "ADMINISTRATEUR", "PROMOTEUR", "PROVISEUR", "CENSEUR",
                "SURVEILLANT_GENERAL", "ECONOME", "SECRETAIRE")));
        assertFalse(roles.contains("ENSEIGNANT"));
    }


    @Test
    void newlyCreatedPermissionsAreAutomaticallyGrantedToAdministrator() {
        UUID permissionId = jdbc.queryForObject("""
                INSERT INTO app_permission(code, label, module)
                VALUES (?, 'Permission de test', 'TEST')
                RETURNING id
                """, UUID.class, "TEST_PERMISSION_" + token());

        Integer grants = jdbc.queryForObject("""
                SELECT count(*)
                  FROM role_permission rp
                  JOIN app_role r ON r.id = rp.role_id
                 WHERE r.code = 'ADMINISTRATEUR'
                   AND rp.permission_id = ?
                """, Integer.class, permissionId);

        assertEquals(1, grants);
    }

    @Test
    void unknownAcademicYearReturnsAnEmptyList() {
        assertTrue(service.list(UUID.randomUUID()).isEmpty());
    }

    private UUID createYear(String status) {
        return jdbc.queryForObject("""
                INSERT INTO academic_year(label, start_date, end_date, status, is_active)
                VALUES (?, DATE '2025-10-01', DATE '2026-07-31', ?, ?)
                RETURNING id
                """, UUID.class, "IT-" + token(), status, "OPEN".equals(status));
    }

    private UUID createClass(UUID year, String levelCode, UUID seriesId,
            Integer capacity, boolean active) {
        UUID level = jdbc.queryForObject(
                "SELECT id FROM class_level WHERE code = ?", UUID.class, levelCode);
        return jdbc.queryForObject("""
                INSERT INTO school_class(academic_year_id, class_level_id, series_id,
                                         name, capacity, is_active)
                VALUES (?, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, year, level, seriesId, levelCode + "-" + token(), capacity, active);
    }

    private UUID createStudent() {
        return jdbc.queryForObject("""
                INSERT INTO student(student_number, first_name, last_name)
                VALUES (?, 'Test', 'Query')
                RETURNING id
                """, UUID.class, "AS-Q-" + token());
    }

    private void createEnrollment(UUID student, UUID year, UUID classId, String status) {
        jdbc.update("""
                INSERT INTO enrollment(student_id, academic_year_id, school_class_id,
                                       student_status, enrollment_number, status)
                VALUES (?, ?, ?, 'REGULIER', ?, ?)
                """, student, year, classId, "Q-" + token(), status);
    }

    private String seriesCodeSuffix(UUID seriesId) {
        return jdbc.queryForObject("SELECT code FROM series WHERE id = ?", String.class, seriesId);
    }

    private static String token() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
