package ml.astraschool.dto.pedagogy;

import java.util.UUID;

public record ClassLevelOption(UUID id, String code, String label, int displayOrder) {}
