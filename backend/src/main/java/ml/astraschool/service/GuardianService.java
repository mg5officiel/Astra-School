package ml.astraschool.service;

import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.students.GuardianLinkUpdateRequest;
import ml.astraschool.dto.students.GuardianRequest;
import ml.astraschool.dto.students.GuardianSummary;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class GuardianService {
    private final JdbcTemplate jdbc;

    public GuardianService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<GuardianSummary> list(UUID studentId) {
        ensureStudentExists(studentId);
        return jdbc.query("""
                SELECT g.id, g.first_name, g.last_name, g.relationship, g.phone,
                       g.email, g.address, g.profession, sg.is_primary,
                       sg.receives_notifications
                  FROM student_guardian sg
                  JOIN legal_guardian g ON g.id = sg.guardian_id
                 WHERE sg.student_id = ?
                 ORDER BY sg.is_primary DESC, lower(g.last_name), lower(g.first_name)
                """, (rs, row) -> new GuardianSummary(
                rs.getObject("id", UUID.class), rs.getString("first_name"),
                rs.getString("last_name"), rs.getString("relationship"),
                rs.getString("phone"), rs.getString("email"), rs.getString("address"),
                rs.getString("profession"), rs.getBoolean("is_primary"),
                rs.getBoolean("receives_notifications")), studentId);
    }

    @Transactional
    public UUID createAndLink(UUID studentId, GuardianRequest request, UUID actorId) {
        ensureStudentExists(studentId);
        UUID guardianId = jdbc.queryForObject("""
                INSERT INTO legal_guardian (
                    first_name, last_name, relationship, phone, email, address, profession
                ) VALUES (trim(?), trim(?), trim(?), trim(?), ?, ?, ?)
                RETURNING id
                """, UUID.class, request.firstName(), request.lastName(), request.relationship(),
                request.phone(), request.email(), request.address(), request.profession());

        if (request.primary()) {
            jdbc.update("UPDATE student_guardian SET is_primary = FALSE WHERE student_id = ?", studentId);
        }
        jdbc.update("""
                INSERT INTO student_guardian
                    (student_id, guardian_id, is_primary, receives_notifications)
                VALUES (?, ?, ?, ?)
                """, studentId, guardianId, request.primary(), request.receivesNotifications());
        audit(actorId, "GUARDIAN_CREATED_AND_LINKED", studentId,
                "{\"guardianId\":\"" + guardianId + "\"}");
        return guardianId;
    }

    @Transactional
    public void updateLink(UUID studentId, UUID guardianId,
            GuardianLinkUpdateRequest request, UUID actorId) {
        ensureLinkExists(studentId, guardianId);
        if (request.primary()) {
            jdbc.update("UPDATE student_guardian SET is_primary = FALSE WHERE student_id = ?", studentId);
        }
        jdbc.update("""
                UPDATE legal_guardian SET relationship = ?, updated_at = now() WHERE id = ?
                """, request.relationship().trim(), guardianId);
        int changed = jdbc.update("""
                UPDATE student_guardian
                   SET is_primary = ?, receives_notifications = ?
                 WHERE student_id = ? AND guardian_id = ?
                """, request.primary(), request.receivesNotifications(), studentId, guardianId);
        if (changed != 1) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Responsable introuvable.");
        audit(actorId, "GUARDIAN_LINK_UPDATED", studentId,
                "{\"guardianId\":\"" + guardianId + "\"}");
    }

    @Transactional
    public void updateGuardian(UUID studentId, UUID guardianId,
            ml.astraschool.dto.students.GuardianUpdateRequest request, UUID actorId) {
        ensureLinkExists(studentId, guardianId);
        int changed = jdbc.update("""
                UPDATE legal_guardian
                   SET first_name = trim(?), last_name = trim(?), relationship = trim(?),
                       phone = trim(?), email = ?, address = ?, profession = ?, updated_at = now()
                 WHERE id = ?
                """, request.firstName(), request.lastName(), request.relationship(),
                request.phone(), request.email(), request.address(), request.profession(), guardianId);
        if (changed != 1) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Responsable légal introuvable.");
        audit(actorId, "GUARDIAN_UPDATED", guardianId, "{\"guardianId\":\"" + guardianId + "\"}");
    }

    @Transactional
    public void unlink(UUID studentId, UUID guardianId, UUID actorId) {
        ensureLinkExists(studentId, guardianId);
        jdbc.update("DELETE FROM student_guardian WHERE student_id = ? AND guardian_id = ?",
                studentId, guardianId);
        audit(actorId, "GUARDIAN_UNLINKED", studentId,
                "{\"guardianId\":\"" + guardianId + "\"}");
    }

    private void ensureStudentExists(UUID studentId) {
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM student WHERE id = ?)", Boolean.class, studentId);
        if (!Boolean.TRUE.equals(exists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Élève introuvable.");
        }
    }

    private void ensureLinkExists(UUID studentId, UUID guardianId) {
        Boolean exists = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM student_guardian
                               WHERE student_id = ? AND guardian_id = ?)
                """, Boolean.class, studentId, guardianId);
        if (!Boolean.TRUE.equals(exists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Lien responsable-élève introuvable.");
        }
    }

    private void audit(UUID actorId, String action, UUID studentId, String details) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'STUDENT_GUARDIAN', ?, ?::jsonb)
                """, actorId, action, studentId.toString(), details);
    }
}
