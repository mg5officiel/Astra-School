package ml.astraschool.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.*;
import ml.astraschool.dto.finance.FeeScheduleRequest;
import ml.astraschool.dto.finance.PaymentRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class FinanceService {
    private final JdbcTemplate jdbc;

    public FinanceService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> feeSchedules(UUID yearId) {
        return jdbc.queryForList("""
                SELECT fs.id, fs.academic_year_id, ft.code AS fee_code, ft.label AS fee_label,
                       fs.class_level_id, cl.code AS class_level_code, fs.amount, fs.due_date,
                       fs.is_mandatory, fs.created_at, fs.updated_at
                  FROM fee_schedule fs
                  JOIN fee_type ft ON ft.id = fs.fee_type_id
                  LEFT JOIN class_level cl ON cl.id = fs.class_level_id
                 WHERE (?::uuid IS NULL OR fs.academic_year_id = ?)
                 ORDER BY fs.academic_year_id DESC, ft.code, cl.display_order NULLS FIRST
                """, yearId, yearId);
    }

    @Transactional
    public UUID createFeeSchedule(FeeScheduleRequest request, UUID actorId) {
        Boolean yearOpen = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM academic_year WHERE id = ? AND status = 'OPEN')
                """, Boolean.class, request.academicYearId());
        if (!Boolean.TRUE.equals(yearOpen)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le barème ne peut être créé que pour une année scolaire ouverte.");
        }
        UUID feeTypeId = jdbc.query("""
                SELECT id FROM fee_type WHERE code = ? AND is_active = TRUE
                """, rs -> rs.next() ? rs.getObject(1, UUID.class) : null,
                request.feeCode().trim().toUpperCase(Locale.ROOT));
        if (feeTypeId == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Type de frais inconnu ou inactif.");
        }
        try {
            UUID id = jdbc.queryForObject("""
                    INSERT INTO fee_schedule
                        (academic_year_id, fee_type_id, class_level_id, amount, due_date, is_mandatory)
                    VALUES (?, ?, ?, ?, ?, ?)
                    RETURNING id
                    """, UUID.class, request.academicYearId(), feeTypeId, request.classLevelId(),
                    request.amount(), request.dueDate(), request.mandatory());
            jdbc.update("""
                    INSERT INTO audit_log (actor_user_id, action, entity_type, entity_id, details)
                    VALUES (?, 'FEE_SCHEDULE_CREATED', 'FEE_SCHEDULE', ?, jsonb_build_object('feeCode', ?, 'amount', ?))
                    """, actorId, id.toString(), request.feeCode(), request.amount());
            return id;
        } catch (org.springframework.dao.DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Un barème existe déjà pour ce type de frais, cette année et ce niveau.", ex);
        }
    }

    @Transactional
    public int generateCharges(UUID yearId, UUID actorId) {
        Boolean yearOpen = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM academic_year WHERE id = ? AND status = 'OPEN')
                """, Boolean.class, yearId);
        if (!Boolean.TRUE.equals(yearOpen)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "La génération des frais exige une année scolaire ouverte.");
        }
        int created = jdbc.update("""
                INSERT INTO student_charge (enrollment_id, fee_schedule_id, amount_due, due_date)
                SELECT e.id, fs.id, fs.amount, fs.due_date
                  FROM enrollment e
                  JOIN school_class sc ON sc.id = e.school_class_id
                  JOIN fee_schedule fs ON fs.academic_year_id = e.academic_year_id
                  JOIN fee_type ft ON ft.id = fs.fee_type_id
                 WHERE e.academic_year_id = ?
                   AND e.status = 'ACTIVE'
                   AND fs.is_mandatory = TRUE
                   AND (fs.class_level_id IS NULL OR fs.class_level_id = sc.class_level_id)
                   AND (ft.code <> 'SCOLARITE' OR e.student_status = 'NON_REGULIER')
                ON CONFLICT (enrollment_id, fee_schedule_id) DO NOTHING
                """, yearId);
        audit(actorId, "STUDENT_CHARGES_GENERATED", "ACADEMIC_YEAR", yearId,
                "{\"created\":" + created + "}");
        return created;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> charges(UUID yearId, UUID enrollmentId, String status) {
        return jdbc.queryForList("""
                SELECT ch.id, ch.enrollment_id, e.academic_year_id, st.student_number,
                       st.first_name, st.last_name, ft.code AS fee_code, ft.label AS fee_label,
                       ch.amount_due,
                       COALESCE((SELECT SUM(pa.amount_allocated)
                                   FROM payment_allocation pa
                                   JOIN payment p ON p.id = pa.payment_id
                                  WHERE pa.student_charge_id = ch.id AND p.status = 'CONFIRMED'), 0) AS amount_paid,
                       ch.amount_due - COALESCE((SELECT SUM(pa.amount_allocated)
                                   FROM payment_allocation pa
                                   JOIN payment p ON p.id = pa.payment_id
                                  WHERE pa.student_charge_id = ch.id AND p.status = 'CONFIRMED'), 0) AS balance,
                       ch.due_date, ch.status
                  FROM student_charge ch
                  JOIN enrollment e ON e.id = ch.enrollment_id
                  JOIN student st ON st.id = e.student_id
                  JOIN fee_schedule fs ON fs.id = ch.fee_schedule_id
                  JOIN fee_type ft ON ft.id = fs.fee_type_id
                 WHERE (?::uuid IS NULL OR e.academic_year_id = ?)
                   AND (?::uuid IS NULL OR ch.enrollment_id = ?)
                   AND (? IS NULL OR ch.status = ?)
                 ORDER BY st.last_name, st.first_name, ft.code
                """, yearId, yearId, enrollmentId, enrollmentId, status, status);
    }

    @Transactional
    public UUID registerPayment(PaymentRequest request, UUID actorId) {
        var enrollment = jdbc.query("""
                SELECT e.academic_year_id, ay.label AS academic_year_label, e.status, ay.status AS year_status,
                       st.student_number, st.first_name, st.last_name
                  FROM enrollment e
                  JOIN academic_year ay ON ay.id = e.academic_year_id
                  JOIN student st ON st.id = e.student_id
                 WHERE e.id = ? FOR UPDATE OF e
                """, rs -> rs.next() ? new EnrollmentPaymentContext(
                rs.getObject("academic_year_id", UUID.class), rs.getString("academic_year_label"),
                rs.getString("status"), rs.getString("year_status"), rs.getString("student_number"),
                rs.getString("first_name"), rs.getString("last_name")) : null,
                request.enrollmentId());
        if (enrollment == null || !"ACTIVE".equals(enrollment.status())
                || !"OPEN".equals(enrollment.yearStatus())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le paiement exige une inscription active dans une année scolaire ouverte.");
        }
        BigDecimal allocated = request.allocations().stream()
                .map(PaymentRequest.Allocation::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (allocated.compareTo(request.amount()) != 0) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "La somme des affectations doit être égale au montant encaissé.");
        }

        String paymentNumber = nextNumber("payment_number_seq", "PAY");
        UUID paymentId = jdbc.queryForObject("""
                INSERT INTO payment (payment_number, enrollment_id, amount, payment_method,
                                     reference, received_by, notes)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                RETURNING id
                """, UUID.class, paymentNumber, request.enrollmentId(), request.amount(),
                request.paymentMethod(), request.reference(), actorId, request.notes());

        for (PaymentRequest.Allocation allocation : request.allocations()) {
            int inserted = jdbc.update("""
                    INSERT INTO payment_allocation (payment_id, student_charge_id, amount_allocated)
                    SELECT ?, ch.id, ?
                      FROM student_charge ch
                     WHERE ch.id = ? AND ch.enrollment_id = ?
                       AND ch.status <> 'CANCELLED'
                    """, paymentId, allocation.amount(), allocation.chargeId(), request.enrollmentId());
            if (inserted != 1) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Une charge est absente, annulée ou ne correspond pas à cette inscription.");
            }
            refreshChargeStatus(allocation.chargeId());
        }

        String receiptNumber = nextNumber("receipt_number_seq", "REC");
        jdbc.update("""
                INSERT INTO receipt (receipt_number, payment_id, issued_by, document_snapshot)
                VALUES (?, ?, ?, jsonb_build_object(
                    'paymentNumber', ?, 'studentNumber', ?, 'studentName', ?,
                    'amount', ?, 'paymentMethod', ?, 'paidAt', now(),
                    'academicYearId', ?, 'academicYearLabel', ?,
                    'establishment', (SELECT jsonb_build_object('name', name, 'slogan', slogan, 'address', address, 'phone', phone, 'email', email, 'academy', academy_name, 'cap', cap_name) FROM establishment_profile WHERE id = 1),
                    'allocations', (SELECT COALESCE(jsonb_agg(jsonb_build_object('feeCode', ft.code, 'feeLabel', ft.label, 'amount', pa.amount_allocated)), '[]'::jsonb)
                        FROM payment_allocation pa JOIN student_charge ch ON ch.id = pa.student_charge_id
                        JOIN fee_schedule fs ON fs.id = ch.fee_schedule_id JOIN fee_type ft ON ft.id = fs.fee_type_id
                        WHERE pa.payment_id = ?)))
                """, receiptNumber, paymentId, actorId, paymentNumber,
                enrollment.studentNumber(), enrollment.firstName() + " " + enrollment.lastName(),
                request.amount(), request.paymentMethod(), enrollment.yearId(), enrollment.yearLabel(), paymentId);
        audit(actorId, "PAYMENT_CONFIRMED", "PAYMENT", paymentId,
                "{\"paymentNumber\":\"" + paymentNumber + "\",\"receiptNumber\":\"" + receiptNumber + "\"}");
        return paymentId;
    }

    @Transactional(readOnly = true)
    public List<Map<String, Object>> payments(UUID enrollmentId, UUID academicYearId) {
        return jdbc.queryForList("""
                SELECT p.id, p.payment_number, p.enrollment_id, p.amount, p.payment_method,
                       p.paid_at, p.reference, p.notes, p.status,
                       r.id AS receipt_id, r.receipt_number, r.issued_at
                  FROM payment p LEFT JOIN receipt r ON r.payment_id = p.id
                 WHERE (?::uuid IS NULL OR p.enrollment_id = ?)
                   AND (?::uuid IS NULL OR EXISTS (
                       SELECT 1 FROM enrollment e
                        WHERE e.id = p.enrollment_id AND e.academic_year_id = ?
                   ))
                 ORDER BY p.paid_at DESC, p.created_at DESC
                """, enrollmentId, enrollmentId, academicYearId, academicYearId);
    }

    @Transactional(readOnly = true)
    public Map<String, Object> receipt(UUID paymentId) {
        return jdbc.query("""
                SELECT r.id, r.receipt_number, r.issued_at, r.document_snapshot,
                       p.id AS payment_id, p.payment_number, p.amount, p.payment_method, p.paid_at, p.status
                  FROM receipt r JOIN payment p ON p.id = r.payment_id
                 WHERE p.id = ?
                """, rs -> {
                    if (!rs.next()) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Reçu introuvable.");
                    Map<String, Object> result = new LinkedHashMap<>();
                    for (String key : List.of("id", "receipt_number", "issued_at", "document_snapshot",
                            "payment_id", "payment_number", "amount", "payment_method", "paid_at", "status")) {
                        result.put(key, rs.getObject(key));
                    }
                    return result;
                }, paymentId);
    }

    @Transactional
    public void cancelPayment(UUID paymentId, String reason, UUID actorId) {
        var payment = jdbc.query("""
                SELECT status FROM payment WHERE id = ? FOR UPDATE
                """, rs -> rs.next() ? rs.getString(1) : null, paymentId);
        if (payment == null) throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Paiement introuvable.");
        if (!"CONFIRMED".equals(payment)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Ce paiement est déjà annulé.");
        }
        List<UUID> chargeIds = jdbc.query("""
                SELECT student_charge_id FROM payment_allocation WHERE payment_id = ?
                """, (rs, row) -> rs.getObject(1, UUID.class), paymentId);
        jdbc.update("""
                INSERT INTO payment_cancellation (payment_id, reason, cancelled_by)
                VALUES (?, ?, ?)
                """, paymentId, reason.trim(), actorId);
        jdbc.update("UPDATE payment SET status = 'CANCELLED' WHERE id = ?", paymentId);
        chargeIds.forEach(this::refreshChargeStatus);
        jdbc.update("""
                INSERT INTO audit_log (actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, 'PAYMENT_CANCELLED', 'PAYMENT', ?, jsonb_build_object('reason', ?))
                """, actorId, paymentId.toString(), reason);
    }

    private void refreshChargeStatus(UUID chargeId) {
        jdbc.update("""
                UPDATE student_charge ch
                   SET status = CASE
                       WHEN ch.status = 'CANCELLED' THEN 'CANCELLED'
                       WHEN COALESCE((SELECT SUM(pa.amount_allocated)
                             FROM payment_allocation pa JOIN payment p ON p.id = pa.payment_id
                            WHERE pa.student_charge_id = ch.id AND p.status = 'CONFIRMED'), 0) = 0
                           THEN 'UNPAID'
                       WHEN COALESCE((SELECT SUM(pa.amount_allocated)
                             FROM payment_allocation pa JOIN payment p ON p.id = pa.payment_id
                            WHERE pa.student_charge_id = ch.id AND p.status = 'CONFIRMED'), 0) >= ch.amount_due
                           THEN 'PAID'
                       ELSE 'PARTIAL' END,
                       updated_at = now()
                 WHERE ch.id = ?
                """, chargeId);
    }

    private String nextNumber(String sequence, String prefix) {
        Long value = jdbc.queryForObject("SELECT nextval('" + sequence + "')", Long.class);
        return prefix + "-" + LocalDate.now().getYear() + "-" + String.format(Locale.ROOT, "%08d", value);
    }

    private void audit(UUID actorId, String action, String entityType, UUID entityId, String details) {
        jdbc.update("""
                INSERT INTO audit_log (actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, ?, ?, ?::jsonb)
                """, actorId, action, entityType, entityId.toString(), details);
    }

    private record EnrollmentPaymentContext(UUID yearId, String yearLabel, String status, String yearStatus,
            String studentNumber, String firstName, String lastName) {}
}
