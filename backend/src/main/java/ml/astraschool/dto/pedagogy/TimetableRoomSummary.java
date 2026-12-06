package ml.astraschool.dto.pedagogy;

import java.util.UUID;

public record TimetableRoomSummary(
        UUID id,
        String code,
        String name,
        Integer capacity,
        boolean active
) {}
