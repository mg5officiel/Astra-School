package ml.astraschool.dto.pedagogy;

import java.util.UUID;

public record TeacherOption(UUID id, String username, String firstName, String lastName) {
    public String displayName() {
        return (firstName + " " + lastName).trim();
    }
}
