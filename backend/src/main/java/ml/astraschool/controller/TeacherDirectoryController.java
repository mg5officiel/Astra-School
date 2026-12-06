package ml.astraschool.controller;

import java.util.List;
import ml.astraschool.dto.pedagogy.TeacherOption;
import ml.astraschool.service.PedagogyCatalogService;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/pedagogy/teachers")
public class TeacherDirectoryController {
    private final PedagogyCatalogService catalog;

    public TeacherDirectoryController(PedagogyCatalogService catalog) {
        this.catalog = catalog;
    }

    @GetMapping
    @PreAuthorize("hasAuthority('TEACHER_ASSIGNMENT_READ')")
    public List<TeacherOption> list() {
        return catalog.references().teachers();
    }
}
