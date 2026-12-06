package ml.astraschool.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.pedagogy.AcademicYearRequest;
import ml.astraschool.dto.pedagogy.AcademicYearSummary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class AcademicYearService {
    private final JdbcTemplate jdbc;

    public AcademicYearService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<AcademicYearSummary> list() {
        return jdbc.query("""
                SELECT id, label, start_date, end_date, is_active, status
                  FROM academic_year
                 ORDER BY start_date DESC, label DESC
                """, (rs, row) -> new AcademicYearSummary(
                rs.getObject("id", UUID.class),
                rs.getString("label"),
                rs.getObject("start_date", LocalDate.class),
                rs.getObject("end_date", LocalDate.class),
                rs.getBoolean("is_active"),
                rs.getString("status")));
    }

    @Transactional
    public UUID create(AcademicYearRequest request, UUID actorId) {
        if (!request.endDate().isAfter(request.startDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La date de fin doit être postérieure à la date de début.");
        }
        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO academic_year(label, start_date, end_date, is_active, status)
                    VALUES (trim(?), ?, ?, FALSE, 'PLANNED')
                    RETURNING id
                    """, UUID.class, request.label(), request.startDate(), request.endDate());
            audit(actorId, "ACADEMIC_YEAR_CREATED", id, request.label());
            return id;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Cette année scolaire existe déjà ou ses dates sont invalides.");
        }
    }

    @Transactional
    public void changeStatus(UUID yearId, String requestedStatus, UUID actorId) {
        String currentStatus;
        try {
            currentStatus = jdbc.queryForObject("""
                    SELECT status FROM academic_year WHERE id = ? FOR UPDATE
                    """, String.class, yearId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }

        if (currentStatus.equals(requestedStatus)) return;

        boolean opening = "PLANNED".equals(currentStatus) && "OPEN".equals(requestedStatus);
        boolean closing = "OPEN".equals(currentStatus) && "CLOSED".equals(requestedStatus);
        if (!opening && !closing) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Transition impossible. Une année scolaire suit le cycle PLANIFIÉE → OUVERTE → CLÔTURÉE.");
        }

        try {
            jdbc.update("""
                    UPDATE academic_year
                       SET status = ?, is_active = ?, updated_at = now()
                     WHERE id = ?
                    """, requestedStatus, opening, yearId);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Une autre année scolaire est déjà ouverte. Clôturez-la avant d'en ouvrir une nouvelle.");
        }
        audit(actorId, "ACADEMIC_YEAR_STATUS_CHANGED", yearId,
                currentStatus + " -> " + requestedStatus);
    }

    private void audit(UUID actorId, String action, UUID entityId, String detail) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'ACADEMIC_YEAR', ?, jsonb_build_object('detail', ?))
                """, actorId, action, entityId.toString(), detail);
    }
}
