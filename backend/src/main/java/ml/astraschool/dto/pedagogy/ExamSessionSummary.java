package ml.astraschool.dto.pedagogy;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.UUID;

public record ExamSessionSummary(
        UUID id,
        UUID assessmentId,
        UUID academicYearId,
        UUID schoolClassId,
        String className,
        UUID subjectId,
        String subjectName,
        UUID teacherUserId,
        String teacherName,
        String assessmentTitle,
        String assessmentType,
        UUID roomId,
        String roomCode,
        String roomName,
        LocalDate examDate,
        LocalTime startTime,
        LocalTime endTime,
        String status,
        long candidateCount,
        String supervisors,
        String instructions
) {}
