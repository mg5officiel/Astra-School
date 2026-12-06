package ml.astraschool.service;

import java.nio.charset.StandardCharsets;
import java.util.UUID;
import ml.astraschool.dto.auth.ChangePasswordRequest;
import ml.astraschool.security.SchoolUserDetails;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PasswordChangeService {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;

    public PasswordChangeService(JdbcTemplate jdbc, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
    }

    @Transactional
    public void changePassword(SchoolUserDetails user, ChangePasswordRequest request) {
        if (!encoder.matches(request.currentPassword(), user.getPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le mot de passe actuel est incorrect.");
        }
        if (request.currentPassword().equals(request.newPassword())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Choisissez un nouveau mot de passe différent.");
        }
        if (request.newPassword().getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Le mot de passe dépasse la limite BCrypt de 72 octets UTF-8.");
        }
        UUID id = user.getId();
        jdbc.update("""
                UPDATE app_user SET password_hash = ?, must_change_password = FALSE,
                    failed_login_attempts = 0, locked_until = NULL, updated_at = now()
                WHERE id = ?
                """, encoder.encode(request.newPassword()), id);
        jdbc.update("UPDATE refresh_token SET revoked_at = now() WHERE user_id = ? AND revoked_at IS NULL", id);
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, 'PASSWORD_CHANGED', 'APP_USER', ?, '{}'::jsonb)
                """, id, id.toString());
    }
}
