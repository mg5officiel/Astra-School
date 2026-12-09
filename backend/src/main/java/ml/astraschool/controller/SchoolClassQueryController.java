package ml.astraschool.controller;

import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.students.SchoolClassOption;
import ml.astraschool.service.SchoolClassQueryService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/school-classes")
public class SchoolClassQueryController {
    private final SchoolClassQueryService service;

    public SchoolClassQueryController(SchoolClassQueryService service) {
        this.service = service;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('ENROLLMENT_READ')")
    public List<SchoolClassOption> list(@RequestParam UUID academicYearId) {
        return service.list(academicYearId);
    }
}
