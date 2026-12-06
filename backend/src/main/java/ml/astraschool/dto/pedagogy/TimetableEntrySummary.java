package ml.astraschool.dto.pedagogy;

import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;

public record TimetableEntrySummary(
        UUID id,
        UUID academicYearId,
        UUID schoolClassId,
        String className,
        UUID teacherAssignmentId,
        UUID subjectId,
        String subjectName,
        UUID teacherUserId,
        String teacherName,
        UUID roomId,
        String roomCode,
        String roomName,
        Integer weekday,
        LocalTime startTime,
        LocalTime endTime,
        String status,
        OffsetDateTime publishedAt
) {}
