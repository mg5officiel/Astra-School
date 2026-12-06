package ml.astraschool.controller;

import jakarta.validation.Valid;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ml.astraschool.dto.finance.FeeScheduleRequest;
import ml.astraschool.dto.finance.PaymentCancellationRequest;
import ml.astraschool.dto.finance.PaymentRequest;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.FinanceService;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/finance")
public class FinanceController {
    private final FinanceService service;

    public FinanceController(FinanceService service) {
        this.service = service;
    }

    @GetMapping("/fee-schedules")
    @PreAuthorize("hasAuthority('FEE_CONFIGURE') or hasAuthority('FINANCE_OVERVIEW')")
    public List<Map<String, Object>> feeSchedules(@RequestParam(required = false) UUID academicYearId) {
        return service.feeSchedules(academicYearId);
    }

    @PostMapping("/fee-schedules")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('FEE_CONFIGURE')")
    public Map<String, UUID> createFeeSchedule(@Valid @RequestBody FeeScheduleRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", service.createFeeSchedule(request, actor.getId()));
    }

    @PostMapping("/academic-years/{yearId}/generate-charges")
    @PreAuthorize("hasAuthority('FEE_CONFIGURE')")
    public Map<String, Integer> generateCharges(@PathVariable UUID yearId,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("created", service.generateCharges(yearId, actor.getId()));
    }

    @GetMapping("/charges")
    @PreAuthorize("hasAuthority('PAYMENT_READ') or hasAuthority('FINANCE_OVERVIEW')")
    public List<Map<String, Object>> charges(
            @RequestParam(required = false) UUID academicYearId,
            @RequestParam(required = false) UUID enrollmentId,
            @RequestParam(required = false) String status) {
        return service.charges(academicYearId, enrollmentId, status);
    }

    @PostMapping("/payments")
    @ResponseStatus(HttpStatus.CREATED)
    @PreAuthorize("hasAuthority('PAYMENT_CREATE')")
    public Map<String, UUID> registerPayment(@Valid @RequestBody PaymentRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        return Map.of("id", service.registerPayment(request, actor.getId()));
    }

    @GetMapping("/payments")
    @PreAuthorize("hasAuthority('PAYMENT_READ') or hasAuthority('FINANCE_OVERVIEW')")
    public List<Map<String, Object>> payments(
            @RequestParam(required = false) UUID enrollmentId,
            @RequestParam(required = false) UUID academicYearId) {
        return service.payments(enrollmentId, academicYearId);
    }

    @GetMapping("/payments/{id}/receipt")
    @PreAuthorize("hasAuthority('PAYMENT_READ') or hasAuthority('FINANCE_OVERVIEW')")
    public Map<String, Object> receipt(@PathVariable UUID id) {
        return service.receipt(id);
    }

    @PostMapping("/payments/{id}/cancel")
    @PreAuthorize("hasAuthority('PAYMENT_CANCEL')")
    public Map<String, String> cancelPayment(@PathVariable UUID id,
            @Valid @RequestBody PaymentCancellationRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        service.cancelPayment(id, request.reason(), actor.getId());
        return Map.of("message", "Paiement annulé avec motif et journalisation.");
    }
}
