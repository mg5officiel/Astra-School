package ml.astraschool.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.students.ExternalRepeatHistoryRequest;
import ml.astraschool.dto.students.ExternalRepeatHistorySummary;
import ml.astraschool.dto.students.RepeatHistoryReviewRequest;
import ml.astraschool.dto.students.RepeatHistoryVoidRequest;
import ml.astraschool.dto.students.StudentRepeatHistoryOverview;
import ml.astraschool.dto.pedagogy.ClassLevelOption;
import ml.astraschool.dto.students.EnrollmentRequest;
import ml.astraschool.dto.students.EnrollmentSummary;
import ml.astraschool.dto.students.EnrollmentTransferRequest;
import ml.astraschool.dto.students.EnrollmentProgressionRequest;
import ml.astraschool.dto.students.StudentRequest;
import ml.astraschool.dto.students.StudentSummary;
import ml.astraschool.dto.students.StudentDepartureRequest;
import ml.astraschool.dto.students.StudentDepartureSummary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class StudentEnrollmentService {
    private final JdbcTemplate jdbc;

    public StudentEnrollmentService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<StudentSummary> listStudents(String search) {
        String term = search == null ? "" : search.trim();
        return jdbc.query("""
                SELECT id, student_number, first_name, last_name, date_of_birth,
                       place_of_birth, gender, nationality, address, phone, email, status
                  FROM student
                 WHERE ? = ''
                    OR student_number ILIKE '%' || ? || '%'
                    OR first_name ILIKE '%' || ? || '%'
                    OR last_name ILIKE '%' || ? || '%'
                 ORDER BY lower(last_name), lower(first_name), student_number
                 LIMIT 200
                """, (rs, row) -> new StudentSummary(
                rs.getObject("id", UUID.class), rs.getString("student_number"),
                rs.getString("first_name"), rs.getString("last_name"),
                rs.getObject("date_of_birth", LocalDate.class), rs.getString("place_of_birth"),
                rs.getString("gender"), rs.getString("nationality"), rs.getString("address"),
                rs.getString("phone"), rs.getString("email"), rs.getString("status")),
                term, term, term, term);
    }

    @Transactional
    public UUID createStudent(StudentRequest request, UUID actorId) {
        String gender = request.gender() == null || request.gender().isBlank()
                ? null : request.gender().trim().toUpperCase(java.util.Locale.ROOT);
        if (gender != null && !List.of("M", "F", "OTHER").contains(gender)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Genre non reconnu.");
        }
        String number = nextStudentNumber();
        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO student (
                        student_number, first_name, last_name, date_of_birth, place_of_birth,
                        gender, nationality, address, phone, email
                    ) VALUES (?, trim(?), trim(?), ?, ?, ?, ?, ?, ?, ?)
                    RETURNING id
                    """, UUID.class, number, request.firstName(), request.lastName(),
                    request.dateOfBirth(), request.placeOfBirth(), gender,
                    request.nationality() == null || request.nationality().isBlank()
                            ? "Malienne" : request.nationality().trim(),
                    request.address(), request.phone(), request.email());
            audit(actorId, "STUDENT_CREATED", "STUDENT", id, "{\"studentNumber\":\"" + number + "\"}");
            return id;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible de créer le dossier élève avec ces informations.", ex);
        }
    }

    @Transactional(readOnly = true)
    public List<EnrollmentSummary> listEnrollments(UUID academicYearId, UUID schoolClassId) {
        return jdbc.query("""
                SELECT e.id, st.id AS student_id, st.student_number, st.first_name, st.last_name,
                       e.academic_year_id, ay.label AS academic_year_label,
                       e.school_class_id, sc.name AS class_name, e.student_status,
                       e.enrollment_date, e.enrollment_number, e.status AS enrollment_status,
                       e.previous_school, e.notes
                  FROM enrollment e
                  JOIN student st ON st.id = e.student_id
                  JOIN academic_year ay ON ay.id = e.academic_year_id
                  JOIN school_class sc ON sc.id = e.school_class_id
                 WHERE (?::uuid IS NULL OR e.academic_year_id = ?)
                   AND (?::uuid IS NULL OR e.school_class_id = ?)
                 ORDER BY sc.name, lower(st.last_name), lower(st.first_name)
                """, (rs, row) -> new EnrollmentSummary(
                rs.getObject("id", UUID.class), rs.getObject("student_id", UUID.class),
                rs.getString("student_number"), rs.getString("first_name"), rs.getString("last_name"),
                rs.getObject("academic_year_id", UUID.class), rs.getString("academic_year_label"),
                rs.getObject("school_class_id", UUID.class), rs.getString("class_name"),
                rs.getString("student_status"), rs.getObject("enrollment_date", LocalDate.class),
                rs.getString("enrollment_number"), rs.getString("enrollment_status"),
                rs.getString("previous_school"), rs.getString("notes")),
                academicYearId, academicYearId, schoolClassId, schoolClassId);
    }

    @Transactional
    public UUID createEnrollment(EnrollmentRequest request, UUID actorId) {
        Boolean yearOpen = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM academic_year WHERE id = ? AND status = 'OPEN')
                """, Boolean.class, request.academicYearId());
        if (!Boolean.TRUE.equals(yearOpen)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "L'année scolaire est introuvable ou n'est pas ouverte.");
        }
        Boolean studentActive = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM student WHERE id = ? AND status = 'ACTIVE')
                """, Boolean.class, request.studentId());
        if (!Boolean.TRUE.equals(studentActive)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Élève actif introuvable.");
        }
        Boolean classActive = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM school_class
                               WHERE id = ? AND academic_year_id = ? AND is_active = TRUE)
                """, Boolean.class, request.schoolClassId(), request.academicYearId());
        if (!Boolean.TRUE.equals(classActive)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La classe est inactive ou ne correspond pas à l'année scolaire.");
        }

        String targetLevel = jdbc.queryForObject("""
                SELECT cl.code FROM school_class sc
                JOIN class_level cl ON cl.id = sc.class_level_id
                WHERE sc.id = ?
                """, String.class, request.schoolClassId());
        boolean externalAdmission = request.previousSchool() != null
                && !request.previousSchool().isBlank();
        Boolean hasSchoolHistory = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM enrollment WHERE student_id = ?)
                """, Boolean.class, request.studentId());
        if (Boolean.TRUE.equals(hasSchoolHistory)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cet élève possède déjà un parcours dans l'établissement. Utilisez la procédure de passage annuel ou de redoublement.");
        }
        if (!"10E".equals(targetLevel) && !externalAdmission) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "L'inscription initiale dans l'établissement se fait en 10e année. Pour une admission venant d'un autre établissement, renseignez previousSchool.");
        }
        ensureClassCapacity(request.schoolClassId(), request.academicYearId());

        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO enrollment (
                        student_id, academic_year_id, school_class_id, student_status,
                        enrollment_date, enrollment_number, previous_school, notes
                    ) VALUES (?, ?, ?, ?, COALESCE(?, CURRENT_DATE), ?, ?, ?)
                    RETURNING id
                    """, UUID.class, request.studentId(), request.academicYearId(),
                    request.schoolClassId(), request.studentStatus(), request.enrollmentDate(),
                    request.enrollmentNumber().trim(), request.previousSchool(), request.notes());
            audit(actorId, "ENROLLMENT_CREATED", "ENROLLMENT", id,
                    "{\"academicYearId\":\"" + request.academicYearId() + "\"}");
            return id;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Une inscription existe déjà pour cet élève dans cette année, ou le numéro est déjà utilisé.", ex);
        }
    }

    @Transactional
    public UUID progressToNextYear(UUID sourceEnrollmentId,
            EnrollmentProgressionRequest request, UUID actorId) {
        ProgressionSource source = jdbc.query("""
                SELECT e.student_id, e.academic_year_id, e.student_status, e.status AS enrollment_status,
                       ay.status AS source_year_status, cl.code AS source_level_code,
                       cl.display_order AS source_level_order, sc.series_id AS source_series_id,
                       ser.code AS source_series_code, d.proposed_outcome, d.workflow_status AS decision_status
                  FROM enrollment e
                  JOIN student st ON st.id = e.student_id
                  JOIN academic_year ay ON ay.id = e.academic_year_id
                  JOIN school_class sc ON sc.id = e.school_class_id
                  JOIN class_level cl ON cl.id = sc.class_level_id
                  LEFT JOIN series ser ON ser.id = sc.series_id
                  LEFT JOIN annual_student_decision d ON d.enrollment_id = e.id
                 WHERE e.id = ?
                 FOR UPDATE OF e, st, ay
                """, rs -> rs.next() ? new ProgressionSource(
                rs.getObject("student_id", UUID.class),
                rs.getObject("academic_year_id", UUID.class),
                rs.getString("student_status"), rs.getString("enrollment_status"),
                rs.getString("source_year_status"), rs.getString("source_level_code"),
                rs.getInt("source_level_order"), rs.getObject("source_series_id", UUID.class),
                rs.getString("source_series_code"), rs.getString("proposed_outcome"),
                rs.getString("decision_status")) : null, sourceEnrollmentId);
        if (source == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Inscription de l'année précédente introuvable.");
        }
        if (!"ACTIVE".equals(source.enrollmentStatus()) || !"CLOSED".equals(source.sourceYearStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le passage annuel exige une inscription active d'une année scolaire clôturée.");
        }
        if (!"APPROVED".equals(source.decisionStatus())
                || !List.of("PASS", "REPEAT").contains(source.proposedOutcome())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le passage ou le redoublement exige une décision annuelle approuvée par le conseil compétent.");
        }
        Boolean studentActive = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM student WHERE id = ? AND status = 'ACTIVE')",
                Boolean.class, source.studentId());
        if (!Boolean.TRUE.equals(studentActive)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le dossier de l'élève n'est pas actif.");
        }
        Boolean targetYearOpen = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM academic_year WHERE id = ? AND status = 'OPEN')
                """, Boolean.class, request.targetAcademicYearId());
        if (!Boolean.TRUE.equals(targetYearOpen)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "L'année scolaire de destination doit être ouverte.");
        }

        TargetClass target = jdbc.query("""
                SELECT sc.id, cl.code AS level_code, cl.display_order, ser.code AS series_code
                  FROM school_class sc
                  JOIN class_level cl ON cl.id = sc.class_level_id
                  LEFT JOIN series ser ON ser.id = sc.series_id
                 WHERE sc.id = ? AND sc.academic_year_id = ? AND sc.is_active = TRUE
                """, rs -> rs.next() ? new TargetClass(
                rs.getObject("id", UUID.class), rs.getString("level_code"),
                rs.getInt("display_order"), rs.getString("series_code")) : null,
                request.targetClassId(), request.targetAcademicYearId());
        if (target == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La classe de destination doit être active et appartenir à la nouvelle année scolaire.");
        }
        int expectedOrder = "PASS".equals(source.proposedOutcome())
                ? source.sourceLevelOrder() + 1 : source.sourceLevelOrder();
        if (target.displayOrder() != expectedOrder) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La classe choisie ne correspond pas à la décision annuelle : passage au niveau supérieur ou redoublement.");
        }
        if ("REPEAT".equals(source.proposedOutcome())
                && !java.util.Objects.equals(source.sourceSeriesCode(), target.seriesCode())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "En cas de redoublement, l'élève doit rester dans la même série.");
        }

        ensureClassCapacity(request.targetClassId(), request.targetAcademicYearId());
        try {
            UUID newEnrollmentId = jdbc.queryForObject("""
                    INSERT INTO enrollment (
                        student_id, academic_year_id, school_class_id, student_status,
                        enrollment_date, enrollment_number
                    ) VALUES (?, ?, ?, ?, COALESCE(?, CURRENT_DATE), ?)
                    RETURNING id
                    """, UUID.class, source.studentId(), request.targetAcademicYearId(),
                    request.targetClassId(), source.studentStatus(), request.enrollmentDate(),
                    request.enrollmentNumber().trim());
            jdbc.update("""
                    UPDATE enrollment SET status = 'COMPLETED', updated_at = now()
                     WHERE id = ? AND status = 'ACTIVE'
                    """, sourceEnrollmentId);
            audit(actorId, "ANNUAL_PROGRESSION_CREATED", "ENROLLMENT", newEnrollmentId,
                    "{\"sourceEnrollmentId\":\"" + sourceEnrollmentId + "\",\"outcome\":\""
                            + source.proposedOutcome() + "\"}");
            return newEnrollmentId;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Une affectation existe déjà pour cet élève dans l'année cible, ou le numéro d'inscription est déjà utilisé.", ex);
        }
    }

    @Transactional
    public void transfer(UUID enrollmentId, EnrollmentTransferRequest request, UUID actorId) {
        EnrollmentState current = jdbc.query("""
                SELECT e.academic_year_id, e.school_class_id, e.status, ay.status AS year_status
                  FROM enrollment e
                  JOIN academic_year ay ON ay.id = e.academic_year_id
                 WHERE e.id = ? FOR UPDATE OF e, ay
                """, rs -> rs.next() ? new EnrollmentState(
                rs.getObject("academic_year_id", UUID.class),
                rs.getObject("school_class_id", UUID.class),
                rs.getString("status"), rs.getString("year_status")) : null, enrollmentId);
        if (current == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Inscription introuvable.");
        if (!"ACTIVE".equals(current.status()) || !"OPEN".equals(current.yearStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le transfert exige une inscription active et une année scolaire ouverte.");
        }
        if (current.classId().equals(request.targetClassId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "L'élève est déjà dans cette classe.");
        }
        Boolean targetValid = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM school_class
                               WHERE id = ? AND academic_year_id = ? AND is_active = TRUE)
                """, Boolean.class, request.targetClassId(), current.yearId());
        if (!Boolean.TRUE.equals(targetValid)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La classe de destination doit être active et appartenir à la même année scolaire.");
        }
        ensureClassCapacity(request.targetClassId(), current.yearId());
        jdbc.update("""
                INSERT INTO enrollment_class_history
                    (enrollment_id, from_class_id, to_class_id, reason, changed_by)
                VALUES (?, ?, ?, ?, ?)
                """, enrollmentId, current.classId(), request.targetClassId(),
                request.reason().trim(), actorId);
        jdbc.update("""
                UPDATE enrollment SET school_class_id = ?, updated_at = now() WHERE id = ?
                """, request.targetClassId(), enrollmentId);
        audit(actorId, "ENROLLMENT_TRANSFERRED", "ENROLLMENT", enrollmentId, "{}");
    }

    @Transactional(readOnly = true)
    public List<?> classHistory(UUID enrollmentId) {
        return jdbc.queryForList("""
                SELECT h.id, h.from_class_id, old_class.name AS from_class_name,
                       h.to_class_id, new_class.name AS to_class_name,
                       h.reason, h.changed_at, u.username AS changed_by
                  FROM enrollment_class_history h
                  JOIN school_class old_class ON old_class.id = h.from_class_id
                  JOIN school_class new_class ON new_class.id = h.to_class_id
                  JOIN app_user u ON u.id = h.changed_by
                 WHERE h.enrollment_id = ?
                 ORDER BY h.changed_at
                """, enrollmentId);
    }

    @Transactional
    public void updateStudent(UUID studentId, ml.astraschool.dto.students.StudentUpdateRequest request, UUID actorId) {
        String gender = request.gender() == null || request.gender().isBlank()
                ? null : request.gender().trim().toUpperCase(java.util.Locale.ROOT);
        if (gender != null && !List.of("M", "F", "OTHER").contains(gender)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Genre non reconnu.");
        }
        int changed = jdbc.update("""
                UPDATE student
                   SET first_name = trim(?), last_name = trim(?), date_of_birth = ?,
                       place_of_birth = ?, gender = ?, nationality = ?, address = ?,
                       phone = ?, email = ?, updated_at = now()
                 WHERE id = ?
                """, request.firstName(), request.lastName(), request.dateOfBirth(),
                request.placeOfBirth(), gender,
                request.nationality() == null || request.nationality().isBlank()
                        ? "Malienne" : request.nationality().trim(),
                request.address(), request.phone(), request.email(), studentId);
        if (changed != 1) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Élève introuvable.");
        audit(actorId, "STUDENT_UPDATED", "STUDENT", studentId, "{}");
    }

    @Transactional(readOnly = true)
    public ml.astraschool.dto.students.StudentAcademicHistory academicHistory(UUID studentId) {
        StudentSummary student = jdbc.query("""
                SELECT id, student_number, first_name, last_name, date_of_birth,
                       place_of_birth, gender, nationality, address, phone, email, status
                  FROM student WHERE id = ?
                """, rs -> rs.next() ? new StudentSummary(
                rs.getObject("id", UUID.class), rs.getString("student_number"),
                rs.getString("first_name"), rs.getString("last_name"),
                rs.getObject("date_of_birth", LocalDate.class), rs.getString("place_of_birth"),
                rs.getString("gender"), rs.getString("nationality"), rs.getString("address"),
                rs.getString("phone"), rs.getString("email"), rs.getString("status")) : null, studentId);
        if (student == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Élève introuvable.");

        List<ml.astraschool.dto.students.StudentAcademicHistory.YearRecord> years = jdbc.query("""
                SELECT e.id, e.academic_year_id, ay.label, sc.name, e.student_status,
                       e.status, e.enrollment_date, e.enrollment_number, e.previous_school
                  FROM enrollment e
                  JOIN academic_year ay ON ay.id = e.academic_year_id
                  JOIN school_class sc ON sc.id = e.school_class_id
                 WHERE e.student_id = ?
                 ORDER BY ay.start_date DESC, e.enrollment_date DESC
                """, (rs, row) -> {
            UUID enrollmentId = rs.getObject("id", UUID.class);
            List<ml.astraschool.dto.students.StudentAcademicHistory.ClassChange> changes =
                    jdbc.query("""
                            SELECT old_class.name AS from_class, new_class.name AS to_class,
                                   h.id, h.reason, u.username, h.changed_at
                              FROM enrollment_class_history h
                              JOIN school_class old_class ON old_class.id = h.from_class_id
                              JOIN school_class new_class ON new_class.id = h.to_class_id
                              JOIN app_user u ON u.id = h.changed_by
                             WHERE h.enrollment_id = ?
                             ORDER BY h.changed_at
                            """, (cr, ci) -> new ml.astraschool.dto.students.StudentAcademicHistory.ClassChange(
                            cr.getObject("id", UUID.class), cr.getString("from_class"),
                            cr.getString("to_class"), cr.getString("reason"),
                            cr.getString("username"), cr.getObject("changed_at", java.time.OffsetDateTime.class)),
                            enrollmentId);
            return new ml.astraschool.dto.students.StudentAcademicHistory.YearRecord(
                    enrollmentId, rs.getObject("academic_year_id", UUID.class),
                    rs.getString("label"), rs.getString("name"), rs.getString("student_status"),
                    rs.getString("status"), rs.getObject("enrollment_date", LocalDate.class),
                    rs.getString("enrollment_number"), rs.getString("previous_school"), changes);
        }, studentId);
        return new ml.astraschool.dto.students.StudentAcademicHistory(
                student.id(), student.studentNumber(), student.firstName(), student.lastName(), years);
    }

    @Transactional
    public void cancelEnrollment(UUID enrollmentId,
            ml.astraschool.dto.students.EnrollmentCancellationRequest request, UUID actorId) {
        EnrollmentState current = jdbc.query("""
                SELECT e.academic_year_id, e.school_class_id, e.status, ay.status AS year_status
                  FROM enrollment e JOIN academic_year ay ON ay.id = e.academic_year_id
                 WHERE e.id = ? FOR UPDATE OF e, ay
                """, rs -> rs.next() ? new EnrollmentState(
                rs.getObject("academic_year_id", UUID.class),
                rs.getObject("school_class_id", UUID.class),
                rs.getString("status"), rs.getString("year_status")) : null, enrollmentId);
        if (current == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Inscription introuvable.");
        if (!"ACTIVE".equals(current.status()) || !"OPEN".equals(current.yearStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Seule une inscription active d'une année ouverte peut être annulée.");
        }
        jdbc.update("""
                INSERT INTO enrollment_cancellation(enrollment_id, reason, cancelled_by)
                VALUES (?, ?, ?)
                """, enrollmentId, request.reason().trim(), actorId);
        jdbc.update("UPDATE enrollment SET status = 'CANCELLED', updated_at = now() WHERE id = ?",
                enrollmentId);
        audit(actorId, "ENROLLMENT_CANCELLED", "ENROLLMENT", enrollmentId, "{}");
    }

    @Transactional
    public void recordDeparture(UUID studentId, StudentDepartureRequest request, UUID actorId) {
        StudentState student = jdbc.query("""
                SELECT id, status FROM student WHERE id = ? FOR UPDATE
                """, rs -> rs.next() ? new StudentState(
                rs.getObject("id", UUID.class), rs.getString("status")) : null, studentId);
        if (student == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Élève introuvable.");
        if (!"ACTIVE".equals(student.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le dossier de cet élève a déjà fait l'objet d'un départ ou d'un archivage.");
        }

        DepartureEnrollment current = jdbc.query("""
                SELECT e.id, e.status, ay.status AS year_status
                  FROM enrollment e
                  JOIN academic_year ay ON ay.id = e.academic_year_id
                 WHERE e.student_id = ? AND e.status = 'ACTIVE'
                 ORDER BY ay.start_date DESC
                 LIMIT 1
                 FOR UPDATE OF e
                """, rs -> rs.next() ? new DepartureEnrollment(
                rs.getObject("id", UUID.class), rs.getString("status"),
                rs.getString("year_status")) : null, studentId);
        if (current == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Aucune inscription active à clôturer. Utilisez l'archivage si le dossier est inactif.");
        }
        if (!"OPEN".equals(current.yearStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le départ doit être enregistré pendant une année scolaire ouverte.");
        }

        String eventType = request.type().name();
        if (request.type() == StudentDepartureRequest.DepartureType.EXTERNAL_TRANSFER
                && (request.destinationSchool() == null || request.destinationSchool().isBlank())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "L'établissement de destination est obligatoire pour un transfert externe.");
        }
        String enrollmentStatus = request.type()
                == StudentDepartureRequest.DepartureType.EXTERNAL_TRANSFER ? "TRANSFERRED" : "WITHDRAWN";
        String studentStatus = enrollmentStatus;
        jdbc.update("""
                INSERT INTO student_lifecycle_event
                    (student_id, enrollment_id, event_type, reason, destination_school,
                     effective_date, recorded_by)
                VALUES (?, ?, ?, ?, ?, COALESCE(?, CURRENT_DATE), ?)
                """, studentId, current.id(), eventType, request.reason().trim(),
                request.destinationSchool() == null || request.destinationSchool().isBlank()
                        ? null : request.destinationSchool().trim(),
                request.effectiveDate(), actorId);
        jdbc.update("UPDATE enrollment SET status = ?, updated_at = now() WHERE id = ?",
                enrollmentStatus, current.id());
        jdbc.update("UPDATE student SET status = ?, updated_at = now() WHERE id = ?",
                studentStatus, studentId);
        audit(actorId, eventType, "STUDENT", studentId,
                "{\"enrollmentId\":\"" + current.id() + "\"}");
    }

    @Transactional
    public void archiveStudent(UUID studentId, String reason, UUID actorId) {
        StudentState student = jdbc.query("""
                SELECT id, status FROM student WHERE id = ? FOR UPDATE
                """, rs -> rs.next() ? new StudentState(
                rs.getObject("id", UUID.class), rs.getString("status")) : null, studentId);
        if (student == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Élève introuvable.");
        if (!"ACTIVE".equals(student.status())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Seul un dossier encore actif peut être archivé par cette procédure.");
        }
        Boolean hasActiveEnrollment = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM enrollment WHERE student_id = ? AND status = 'ACTIVE')
                """, Boolean.class, studentId);
        if (Boolean.TRUE.equals(hasActiveEnrollment)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible d'archiver un élève ayant une inscription active.");
        }
        jdbc.update("""
                INSERT INTO student_lifecycle_event
                    (student_id, event_type, reason, effective_date, recorded_by)
                VALUES (?, 'ARCHIVAL', ?, CURRENT_DATE, ?)
                """, studentId, reason.trim(), actorId);
        jdbc.update("UPDATE student SET status = 'ARCHIVED', updated_at = now() WHERE id = ?",
                studentId);
        audit(actorId, "STUDENT_ARCHIVED", "STUDENT", studentId, "{}");
    }

    @Transactional(readOnly = true)
    public StudentRepeatHistoryOverview repeatHistory(UUID studentId) {
        var review = jdbc.query("""
                SELECT st.repeat_history_reviewed, st.repeat_history_review_note,
                       u.username AS reviewed_by, st.repeat_history_reviewed_at
                  FROM student st
                  LEFT JOIN app_user u ON u.id = st.repeat_history_reviewed_by
                 WHERE st.id = ?
                """, rs -> rs.next() ? new Object[] {
                    rs.getBoolean("repeat_history_reviewed"),
                    rs.getString("repeat_history_review_note"),
                    rs.getString("reviewed_by"),
                    rs.getObject("repeat_history_reviewed_at", java.time.OffsetDateTime.class)
                } : null, studentId);
        if (review == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Élève introuvable.");
        }
        List<ExternalRepeatHistorySummary> entries = jdbc.query("""
                SELECT h.id, h.class_level_id, cl.code AS class_level_code,
                       cl.label AS class_level_label, h.school_year_label,
                       h.previous_school, h.notes, recorder.username AS recorded_by,
                       h.recorded_at, h.is_voided, h.void_reason,
                       voider.username AS voided_by, h.voided_at
                  FROM student_external_repeat_history h
                  JOIN class_level cl ON cl.id = h.class_level_id
                  JOIN app_user recorder ON recorder.id = h.recorded_by
                  LEFT JOIN app_user voider ON voider.id = h.voided_by
                 WHERE h.student_id = ?
                 ORDER BY h.school_year_label, h.recorded_at
                """, (rs, row) -> new ExternalRepeatHistorySummary(
                rs.getObject("id", UUID.class), rs.getObject("class_level_id", UUID.class),
                rs.getString("class_level_code"), rs.getString("class_level_label"),
                rs.getString("school_year_label"), rs.getString("previous_school"),
                rs.getString("notes"), rs.getString("recorded_by"),
                rs.getObject("recorded_at", java.time.OffsetDateTime.class),
                rs.getBoolean("is_voided"), rs.getString("void_reason"),
                rs.getString("voided_by"), rs.getObject("voided_at", java.time.OffsetDateTime.class)),
                studentId);
        List<ClassLevelOption> levels = jdbc.query("""
                SELECT id, code, label, display_order FROM class_level ORDER BY display_order, code
                """, (rs, row) -> new ClassLevelOption(rs.getObject("id", UUID.class),
                rs.getString("code"), rs.getString("label"), rs.getInt("display_order")));
        return new StudentRepeatHistoryOverview((Boolean) review[0], (String) review[1],
                (String) review[2], (java.time.OffsetDateTime) review[3], entries, levels);
    }

    @Transactional
    public UUID addExternalRepeatHistory(UUID studentId,
            ExternalRepeatHistoryRequest request, UUID actorId) {
        lockStudentForRepeatHistory(studentId);
        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO student_external_repeat_history (
                        student_id, class_level_id, school_year_label, previous_school,
                        notes, recorded_by
                    ) VALUES (?, ?, trim(?), trim(?), ?, ?)
                    RETURNING id
                    """, UUID.class, studentId, request.classLevelId(),
                    request.schoolYearLabel(), request.previousSchool(),
                    request.notes() == null || request.notes().isBlank() ? null : request.notes().trim(),
                    actorId);
            jdbc.update("""
                    UPDATE student SET repeat_history_reviewed = FALSE,
                        repeat_history_review_note = NULL, repeat_history_reviewed_by = NULL,
                        repeat_history_reviewed_at = NULL, updated_at = now()
                     WHERE id = ?
                    """, studentId);
            jdbc.update("""
                    INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                    VALUES (?, 'EXTERNAL_REPEAT_HISTORY_ADDED', 'STUDENT', ?,
                            jsonb_build_object('historyId', ?, 'classLevelId', ?,
                                               'schoolYearLabel', ?, 'previousSchool', ?))
                    """, actorId, studentId.toString(), id, request.classLevelId(),
                    request.schoolYearLabel().trim(), request.previousSchool().trim());
            return id;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Un redoublement est déjà enregistré pour cet élève, ce niveau et cette année scolaire.", ex);
        }
    }

    @Transactional
    public void reviewRepeatHistory(UUID studentId,
            RepeatHistoryReviewRequest request, UUID actorId) {
        lockStudentForRepeatHistory(studentId);
        if (Boolean.TRUE.equals(request.reviewed())) {
            jdbc.update("""
                    UPDATE student SET repeat_history_reviewed = TRUE,
                        repeat_history_review_note = ?, repeat_history_reviewed_by = ?,
                        repeat_history_reviewed_at = now(), updated_at = now()
                     WHERE id = ?
                    """, request.note().trim(), actorId, studentId);
        } else {
            jdbc.update("""
                    UPDATE student SET repeat_history_reviewed = FALSE,
                        repeat_history_review_note = ?, repeat_history_reviewed_by = NULL,
                        repeat_history_reviewed_at = NULL, updated_at = now()
                     WHERE id = ?
                    """, request.note().trim(), studentId);
        }
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'STUDENT', ?, jsonb_build_object('note', ?, 'reviewed', ?))
                """, actorId, Boolean.TRUE.equals(request.reviewed())
                ? "STUDENT_REPEAT_HISTORY_VERIFIED" : "STUDENT_REPEAT_HISTORY_REOPENED",
                studentId.toString(), request.note().trim(), request.reviewed());
    }

    @Transactional
    public void voidExternalRepeatHistory(UUID studentId, UUID historyId,
            RepeatHistoryVoidRequest request, UUID actorId) {
        lockStudentForRepeatHistory(studentId);
        int changed = jdbc.update("""
                UPDATE student_external_repeat_history
                   SET is_voided = TRUE, void_reason = ?, voided_by = ?, voided_at = now()
                 WHERE id = ? AND student_id = ? AND is_voided = FALSE
                """, request.reason().trim(), actorId, historyId, studentId);
        if (changed == 0) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND,
                    "Entrée d'historique introuvable ou déjà annulée.");
        }
        jdbc.update("""
                UPDATE student SET repeat_history_reviewed = FALSE,
                    repeat_history_review_note = NULL, repeat_history_reviewed_by = NULL,
                    repeat_history_reviewed_at = NULL, updated_at = now()
                 WHERE id = ?
                """, studentId);
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, 'EXTERNAL_REPEAT_HISTORY_VOIDED', 'STUDENT', ?,
                        jsonb_build_object('historyId', ?, 'reason', ?))
                """, actorId, studentId.toString(), historyId, request.reason().trim());
    }

    private void lockStudentForRepeatHistory(UUID studentId) {
        UUID locked = jdbc.query("""
                SELECT id FROM student WHERE id = ? FOR UPDATE
                """, rs -> rs.next() ? rs.getObject("id", UUID.class) : null, studentId);
        if (locked == null) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Élève introuvable.");
        }
    }

    @Transactional(readOnly = true)
    public List<StudentDepartureSummary> lifecycleEvents(UUID studentId) {
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM student WHERE id = ?)", Boolean.class, studentId);
        if (!Boolean.TRUE.equals(exists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Élève introuvable.");
        }
        return jdbc.query("""
                SELECT ev.id, ev.student_id, st.student_number,
                       st.first_name || ' ' || st.last_name AS student_name,
                       ev.enrollment_id, ay.label AS academic_year, ev.event_type,
                       ev.reason, ev.destination_school, ev.effective_date,
                       u.username AS recorded_by, ev.recorded_at
                  FROM student_lifecycle_event ev
                  JOIN student st ON st.id = ev.student_id
                  LEFT JOIN enrollment e ON e.id = ev.enrollment_id
                  LEFT JOIN academic_year ay ON ay.id = e.academic_year_id
                  JOIN app_user u ON u.id = ev.recorded_by
                 WHERE ev.student_id = ?
                 ORDER BY ev.effective_date DESC, ev.recorded_at DESC
                """, (rs, row) -> new StudentDepartureSummary(
                rs.getObject("id", UUID.class), rs.getObject("student_id", UUID.class),
                rs.getString("student_number"), rs.getString("student_name"),
                rs.getObject("enrollment_id", UUID.class), rs.getString("academic_year"),
                rs.getString("event_type"), rs.getString("reason"),
                rs.getString("destination_school"), rs.getObject("effective_date", LocalDate.class),
                rs.getString("recorded_by"), rs.getObject("recorded_at", java.time.OffsetDateTime.class)),
                studentId);
    }

    private void ensureClassCapacity(UUID classId, UUID academicYearId) {
        Integer capacity = jdbc.query("""
                SELECT capacity FROM school_class
                 WHERE id = ? AND academic_year_id = ? AND is_active = TRUE
                 FOR UPDATE
                """, rs -> {
            if (!rs.next()) return null;
            int value = rs.getInt("capacity");
            return rs.wasNull() ? null : value;
        }, classId, academicYearId);
        if (capacity == null) {
            Boolean classExists = jdbc.queryForObject("""
                    SELECT EXISTS(SELECT 1 FROM school_class
                                   WHERE id = ? AND academic_year_id = ? AND is_active = TRUE)
                    """, Boolean.class, classId, academicYearId);
            if (!Boolean.TRUE.equals(classExists)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT,
                        "La classe n'est plus disponible pour cette affectation.");
            }
            return; // Capacité non renseignée : aucune limite numérique configurée.
        }
        Integer occupied = jdbc.queryForObject("""
                SELECT count(*)::int FROM enrollment
                 WHERE school_class_id = ? AND academic_year_id = ? AND status = 'ACTIVE'
                """, Integer.class, classId, academicYearId);
        if (occupied >= capacity) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La classe a atteint sa capacité maximale (" + occupied + "/" + capacity + ").");
        }
    }

    private String nextStudentNumber() {
        return jdbc.queryForObject("""
                SELECT 'AS-' || to_char(CURRENT_DATE, 'YYYY') || '-' ||
                       lpad(nextval('student_number_seq')::text, 6, '0')
                """, String.class);
    }

    private void audit(UUID actorId, String action, String entityType, UUID entityId, String details) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, ?, ?, ?::jsonb)
                """, actorId, action, entityType, entityId.toString(), details);
    }

    private record EnrollmentState(UUID yearId, UUID classId, String status, String yearStatus) {}
    private record ProgressionSource(UUID studentId, UUID sourceYearId, String studentStatus,
            String enrollmentStatus, String sourceYearStatus, String sourceLevelCode,
            int sourceLevelOrder, UUID sourceSeriesId, String sourceSeriesCode,
            String proposedOutcome, String decisionStatus) {}
    private record TargetClass(UUID id, String levelCode, int displayOrder, String seriesCode) {}
    private record StudentState(UUID id, String status) {}
    private record DepartureEnrollment(UUID id, String status, String yearStatus) {}
}
