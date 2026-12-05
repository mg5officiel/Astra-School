package ml.astraschool.dto.auth;

import java.util.List;

public record LoginResponse(
        String accessToken,
        String tokenType,
        long expiresIn,
        String username,
        boolean mustChangePassword,
        List<String> roles,
        List<String> permissions
) {}
