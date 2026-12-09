package ml.astraschool.service;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.pedagogy.SchoolPeriodRequest;
import ml.astraschool.dto.pedagogy.SchoolPeriodSummary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class SchoolPeriodService {
    private final JdbcTemplate jdbc;

    public SchoolPeriodService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public List<SchoolPeriodSummary> list(UUID academicYearId) {
        Boolean exists = jdbc.queryForObject(
                "SELECT EXISTS(SELECT 1 FROM academic_year WHERE id = ?)",
                Boolean.class, academicYearId);
        if (!Boolean.TRUE.equals(exists)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }
        return jdbc.query("""
                SELECT id, academic_year_id, code, label, period_type, sequence_number,
                       start_date, end_date, status
                  FROM school_period
                 WHERE academic_year_id = ?
                 ORDER BY sequence_number, start_date
                """, (rs, row) -> new SchoolPeriodSummary(
                rs.getObject("id", UUID.class),
                rs.getObject("academic_year_id", UUID.class),
                rs.getString("code"),
                rs.getString("label"),
                rs.getString("period_type"),
                rs.getInt("sequence_number"),
                rs.getObject("start_date", LocalDate.class),
                rs.getObject("end_date", LocalDate.class),
                rs.getString("status")), academicYearId);
    }

    @Transactional
    public UUID create(SchoolPeriodRequest request, UUID actorId) {
        if (request.endDate().isBefore(request.startDate())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La date de fin doit être postérieure ou égale à la date de début.");
        }

        String yearStatus;
        try {
            yearStatus = jdbc.queryForObject(
                    "SELECT status FROM academic_year WHERE id = ?",
                    String.class, request.academicYearId());
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Année scolaire introuvable.");
        }
        if ("CLOSED".equals(yearStatus)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Impossible d'ajouter une période à une année scolaire clôturée.");
        }

        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO school_period (
                        academic_year_id, code, label, period_type, sequence_number,
                        start_date, end_date, status
                    ) VALUES (?, upper(trim(?)), trim(?), ?, ?, ?, ?, 'PLANNED')
                    RETURNING id
                    """, UUID.class,
                    request.academicYearId(), request.code(), request.label(),
                    request.periodType(), request.sequenceNumber(),
                    request.startDate(), request.endDate());
            audit(actorId, "SCHOOL_PERIOD_CREATED", id, request.label());
            return id;
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Période non créée : vérifiez les dates, le code et l'absence de chevauchement.");
        }
    }

    @Transactional
    public void changeStatus(UUID periodId, String requestedStatus, UUID actorId) {
        PeriodState current;
        try {
            current = jdbc.queryForObject("""
                    SELECT sp.status AS period_status, ay.status AS year_status
                      FROM school_period sp
                      JOIN academic_year ay ON ay.id = sp.academic_year_id
                     WHERE sp.id = ?
                     FOR UPDATE OF sp, ay
                    """, (rs, row) -> new PeriodState(
                    rs.getString("period_status"), rs.getString("year_status")), periodId);
        } catch (org.springframework.dao.EmptyResultDataAccessException ex) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Période scolaire introuvable.");
        }

        if (current.periodStatus().equals(requestedStatus)) return;

        boolean opening = "PLANNED".equals(current.periodStatus()) && "OPEN".equals(requestedStatus);
        boolean closing = "OPEN".equals(current.periodStatus()) && "CLOSED".equals(requestedStatus);
        if (!opening && !closing) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Transition impossible. Une période suit le cycle PLANIFIÉE → OUVERTE → CLÔTURÉE.");
        }
        if (opening && !"OPEN".equals(current.yearStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "L'année scolaire doit être ouverte avant l'ouverture de la période.");
        }

        jdbc.update("UPDATE school_period SET status = ?, updated_at = now() WHERE id = ?",
                requestedStatus, periodId);
        audit(actorId, "SCHOOL_PERIOD_STATUS_CHANGED", periodId,
                current.periodStatus() + " -> " + requestedStatus);
    }

    private void audit(UUID actorId, String action, UUID entityId, String detail) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'SCHOOL_PERIOD', ?, jsonb_build_object('detail', ?))
                """, actorId, action, entityId.toString(), detail);
    }

    private record PeriodState(String periodStatus, String yearStatus) {}
}
