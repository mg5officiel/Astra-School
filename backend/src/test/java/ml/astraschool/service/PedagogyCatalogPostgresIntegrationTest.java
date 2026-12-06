package ml.astraschool.service;

import static org.junit.jupiter.api.Assertions.*;

import java.util.UUID;
import javax.sql.DataSource;

import ml.astraschool.controller.PedagogyCatalogController;
import ml.astraschool.controller.TeacherDirectoryController;
import ml.astraschool.dto.pedagogy.SchoolClassCreateRequest;
import ml.astraschool.dto.pedagogy.SubjectCatalogRequest;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.security.access.prepost.PreAuthorize;

@EnabledIfEnvironmentVariable(named = "PGHOST", matches = ".+")
class PedagogyCatalogPostgresIntegrationTest {

    private static JdbcTemplate jdbc;
    private static PedagogyCatalogService catalog;

    @BeforeAll
    static void migrateIsolatedSchema() {
        String schema = "astra_pedagogy_catalog_it_" + token();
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
        catalog = new PedagogyCatalogService(jdbc);
    }

    @AfterEach
    void closeOpenYears() {
        jdbc.update("UPDATE academic_year SET status = 'CLOSED', is_active = FALSE WHERE status = 'OPEN'");
    }

    @Test
    void createsClassOnlyInOpenYearAndReturnsItInClassList() {
        UUID actor = createUser("DIRECTEUR");
        UUID year = createYear("OPEN");
        UUID level = jdbc.queryForObject("SELECT id FROM class_level WHERE code = '10E'", UUID.class);
        UUID classId = catalog.createClass(new SchoolClassCreateRequest(
                year, level, null, "10e A", 45), actor);

        var classes = catalog.listClasses(year);
        var created = classes.stream().filter(item -> item.id().equals(classId)).findFirst().orElseThrow();
        assertEquals("10e A", created.name());
        assertEquals("10E", created.classLevelCode());
        assertEquals(45, created.capacity());
        assertEquals(0, created.activeEnrollmentCount());
    }

    @Test
    void rejectsClassCreationForClosedOrPlannedYear() {
        UUID actor = createUser("DIRECTEUR");
        UUID year = createYear("PLANNED");
        UUID level = jdbc.queryForObject("SELECT id FROM class_level WHERE code = '10E'", UUID.class);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> catalog.createClass(new SchoolClassCreateRequest(year, level, null, "10e A", null), actor));
    }

    @Test
    void rejectsDeactivationOfClassWithActiveEnrollments() {
        UUID actor = createUser("DIRECTEUR");
        UUID year = createYear("OPEN");
        UUID level = jdbc.queryForObject("SELECT id FROM class_level WHERE code = '10E'", UUID.class);
        UUID classId = catalog.createClass(new SchoolClassCreateRequest(year, level, null, "10e A", null), actor);
        UUID student = jdbc.queryForObject("""
                INSERT INTO student(student_number, first_name, last_name)
                VALUES (?, 'Awa', 'Test') RETURNING id
                """, UUID.class, "AS-" + token());
        jdbc.update("""
                INSERT INTO enrollment(student_id, academic_year_id, school_class_id,
                    student_status, enrollment_number, status)
                VALUES (?, ?, ?, 'REGULIER', ?, 'ACTIVE')
                """, student, year, classId, "ENR-" + token());
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> catalog.deactivateClass(classId, actor));
    }

    @Test
    void createsAndUpdatesSubjectCatalogEntry() {
        UUID actor = createUser("DIRECTEUR");
        String code = "MAT" + token().substring(0, 6).toUpperCase();
        UUID id = catalog.createSubject(new SubjectCatalogRequest(code, "Mathématiques"), actor);
        assertEquals("Mathématiques", catalog.listSubjects().stream()
                .filter(subject -> subject.id().equals(id)).findFirst().orElseThrow().name());
        catalog.updateSubject(id, new SubjectCatalogRequest(code, "Mathématiques générales"), actor);
        assertEquals("Mathématiques générales", catalog.listSubjects().stream()
                .filter(subject -> subject.id().equals(id)).findFirst().orElseThrow().name());
    }

    @Test
    void rejectsDuplicateSubjectCode() {
        UUID actor = createUser("DIRECTEUR");
        String code = "DUP" + token().substring(0, 6).toUpperCase();
        catalog.createSubject(new SubjectCatalogRequest(code, "Matière A"), actor);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> catalog.createSubject(new SubjectCatalogRequest(code, "Matière B"), actor));
    }

    @Test
    void preventsDeactivatingSubjectUsedByActiveAssignment() {
        UUID actor = createUser("DIRECTEUR");
        UUID teacher = createTeacher();
        UUID year = createYear("OPEN");
        UUID level = jdbc.queryForObject("SELECT id FROM class_level WHERE code = '10E'", UUID.class);
        UUID classId = catalog.createClass(new SchoolClassCreateRequest(year, level, null, "10e A", null), actor);
        String code = "MAT" + token().substring(0, 6).toUpperCase();
        UUID subject = catalog.createSubject(new SubjectCatalogRequest(code, "Mathématiques"), actor);
        jdbc.update("""
                INSERT INTO teacher_assignment(academic_year_id, school_class_id, subject_id, teacher_user_id)
                VALUES (?, ?, ?, ?)
                """, year, classId, subject, teacher);
        assertThrows(org.springframework.web.server.ResponseStatusException.class,
                () -> catalog.deactivateSubject(subject, actor));
    }

    @Test
    void referenceDataContainsLevelsSeriesSubjectsAndOnlyEnabledTeachers() {
        UUID enabledTeacher = createTeacher();
        UUID disabledTeacher = createTeacher();
        jdbc.update("UPDATE app_user SET is_enabled = FALSE WHERE id = ?", disabledTeacher);
        var references = catalog.references();
        var teachers = catalog.listTeachers();
        assertTrue(references.classLevels().stream().anyMatch(level -> level.code().equals("10E")));
        assertNotNull(references.series());
        assertTrue(teachers.stream().anyMatch(teacher -> teacher.id().equals(enabledTeacher)));
        assertFalse(teachers.stream().anyMatch(teacher -> teacher.id().equals(disabledTeacher)));
    }


    @Test
    void teacherClassListContainsOnlyClassesWithTheirActiveAssignments() {
        UUID actor = createUser("DIRECTEUR");
        UUID year = createYear("OPEN");
        UUID level = jdbc.queryForObject("SELECT id FROM class_level WHERE code = '10E'", UUID.class);
        UUID classA = catalog.createClass(new SchoolClassCreateRequest(year, level, null, "10e A", null), actor);
        UUID classB = catalog.createClass(new SchoolClassCreateRequest(year, level, null, "10e B", null), actor);
        UUID teacher = createTeacher();
        UUID otherTeacher = createTeacher();
        String code = "MAT" + token().substring(0, 6).toUpperCase();
        UUID subject = catalog.createSubject(new SubjectCatalogRequest(code, "Mathématiques"), actor);
        jdbc.update("""
                INSERT INTO teacher_assignment(academic_year_id, school_class_id, subject_id, teacher_user_id)
                VALUES (?, ?, ?, ?)
                """, year, classA, subject, teacher);
        jdbc.update("""
                INSERT INTO teacher_assignment(academic_year_id, school_class_id, subject_id, teacher_user_id)
                VALUES (?, ?, ?, ?)
                """, year, classB, subject, otherTeacher);

        var visible = catalog.listClasses(year, teacher);
        assertEquals(1, visible.size());
        assertEquals(classA, visible.get(0).id());
    }

    @Test
    void catalogEndpointsHaveDedicatedAuthorities() throws Exception {
        var createClass = PedagogyCatalogController.class.getMethod("createClass",
                SchoolClassCreateRequest.class, ml.astraschool.security.SchoolUserDetails.class);
        assertEquals("hasAuthority('CLASS_MANAGE')",
                createClass.getAnnotation(PreAuthorize.class).value());
        var createSubject = PedagogyCatalogController.class.getMethod("createSubject",
                SubjectCatalogRequest.class, ml.astraschool.security.SchoolUserDetails.class);
        assertEquals("hasAuthority('SUBJECT_CATALOG_MANAGE')",
                createSubject.getAnnotation(PreAuthorize.class).value());
        var teachers = TeacherDirectoryController.class.getMethod("list");
        assertEquals("hasAuthority('TEACHER_ASSIGNMENT_MANAGE')",
                teachers.getAnnotation(PreAuthorize.class).value());

        var references = PedagogyCatalogController.class.getMethod("references");
        assertEquals("hasAnyAuthority('CLASS_MANAGE','SUBJECT_CATALOG_READ')",
                references.getAnnotation(PreAuthorize.class).value());
        var subjects = PedagogyCatalogController.class.getMethod("subjects");
        assertEquals("hasAnyAuthority('SUBJECT_CATALOG_READ','SUBJECT_CATALOG_MANAGE')",
                subjects.getAnnotation(PreAuthorize.class).value());

    }

    private UUID createYear(String status) {
        return jdbc.queryForObject("""
                INSERT INTO academic_year(label, start_date, end_date, status, is_active)
                VALUES (?, DATE '2025-10-01', DATE '2026-07-31', ?, ?)
                RETURNING id
                """, UUID.class, "IT-" + token(), status, "OPEN".equals(status));
    }

    private UUID createUser(String username) {
        return jdbc.queryForObject("""
                INSERT INTO app_user(username, password_hash, first_name, last_name, must_change_password)
                VALUES (?, 'test-hash', 'Test', 'Actor', FALSE) RETURNING id
                """, UUID.class, username + token());
    }

    private UUID createTeacher() {
        UUID id = createUser("ENSEIGNANT");
        UUID role = jdbc.queryForObject("SELECT id FROM app_role WHERE code = 'ENSEIGNANT'", UUID.class);
        jdbc.update("INSERT INTO user_role(user_id, role_id) VALUES (?, ?)", id, role);
        return id;
    }

    private static String token() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 12);
    }
}
