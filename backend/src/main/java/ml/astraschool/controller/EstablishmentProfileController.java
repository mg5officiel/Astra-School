package ml.astraschool.controller;

import ml.astraschool.dto.admin.EstablishmentProfileRequest;
import ml.astraschool.dto.admin.EstablishmentProfileSummary;
import ml.astraschool.security.SchoolUserDetails;
import ml.astraschool.service.EstablishmentProfileService;
import jakarta.validation.Valid;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/establishment")
public class EstablishmentProfileController {
    private final EstablishmentProfileService profiles;

    public EstablishmentProfileController(EstablishmentProfileService profiles) {
        this.profiles = profiles;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ESTABLISHMENT_READ')")
    public EstablishmentProfileSummary get() {
        return profiles.get();
    }

    @PutMapping
    @PreAuthorize("hasAuthority('ESTABLISHMENT_UPDATE')")
    public EstablishmentProfileSummary update(
            @Valid @RequestBody EstablishmentProfileRequest request,
            @AuthenticationPrincipal SchoolUserDetails actor) {
        profiles.update(request, actor.getId());
        return profiles.get();
    }
}
