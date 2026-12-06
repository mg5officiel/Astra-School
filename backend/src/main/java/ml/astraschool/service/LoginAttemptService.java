package ml.astraschool.service;

import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class LoginAttemptService {
    private final JdbcTemplate jdbc;
    private final int maxFailedAttempts;
    private final int lockMinutes;

    public LoginAttemptService(
            JdbcTemplate jdbc,
            @Value("${app.security.login.max-failed-attempts:5}") int maxFailedAttempts,
            @Value("${app.security.login.lock-minutes:15}") int lockMinutes) {
        this.jdbc = jdbc;
        this.maxFailedAttempts = Math.max(1, maxFailedAttempts);
        this.lockMinutes = Math.max(1, lockMinutes);
    }

    @Transactional
    public void recordFailure(String username) {
        var updated = jdbc.query("""
                UPDATE app_user
                   SET failed_login_attempts = failed_login_attempts + 1,
                       locked_until = CASE
                           WHEN failed_login_attempts + 1 >= ?
                           THEN now() + (? * interval '1 minute')
                           ELSE locked_until
                       END,
                       updated_at = now()
                 WHERE lower(username) = lower(?)
                   AND is_enabled = TRUE
                RETURNING id, failed_login_attempts, locked_until
                """, (rs, row) -> new FailureState(
                rs.getObject("id", UUID.class),
                rs.getInt("failed_login_attempts"),
                rs.getObject("locked_until", java.time.OffsetDateTime.class)),
                maxFailedAttempts, lockMinutes, username);

        for (FailureState state : updated) {
            if (state.attempts() == maxFailedAttempts || state.attempts() % maxFailedAttempts == 0) {
                jdbc.update("""
                        INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                        VALUES (NULL, 'LOGIN_TEMPORARY_LOCK', 'APP_USER', ?,
                                jsonb_build_object('failedAttempts', ?, 'lockedUntil', ?))
                        """, state.id().toString(), state.attempts(),
                        state.lockedUntil() == null ? null : state.lockedUntil().toString());
            }
        }
    }

    @Transactional
    public void recordSuccess(UUID userId) {
        jdbc.update("""
                UPDATE app_user
                   SET failed_login_attempts = 0, locked_until = NULL,
                       last_login_at = now(), updated_at = now()
                 WHERE id = ? AND is_enabled = TRUE
                """, userId);
    }

    private record FailureState(UUID id, int attempts, java.time.OffsetDateTime lockedUntil) {}
}
