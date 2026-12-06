package ml.astraschool.dto.pedagogy;

import java.util.List;

public record PedagogyReferenceData(
        List<ClassLevelOption> classLevels,
        List<SeriesOption> series,
        List<SubjectOption> subjects,
        List<TeacherOption> teachers
) {}
