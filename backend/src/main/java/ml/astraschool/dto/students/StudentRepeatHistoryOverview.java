package ml.astraschool.dto.students;

import java.time.OffsetDateTime;
import java.util.List;
import ml.astraschool.dto.pedagogy.ClassLevelOption;

public record StudentRepeatHistoryOverview(
        boolean reviewed,
        String reviewNote,
        String reviewedBy,
        OffsetDateTime reviewedAt,
        List<ExternalRepeatHistorySummary> entries,
        List<ClassLevelOption> classLevels
) {}
