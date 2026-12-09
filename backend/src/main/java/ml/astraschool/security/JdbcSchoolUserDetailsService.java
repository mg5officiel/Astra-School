package ml.astraschool.security;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.LockedException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

@Service
public class JdbcSchoolUserDetailsService implements UserDetailsService {
    private final JdbcTemplate jdbc;

    public JdbcSchoolUserDetailsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        var users = jdbc.query("""
                SELECT id, username, password_hash, is_enabled, must_change_password, locked_until
                FROM app_user
                WHERE lower(username) = lower(?)
                """, (rs, row) -> new UserRow(
                rs.getObject("id", UUID.class),
                rs.getString("username"),
                rs.getString("password_hash"),
                rs.getBoolean("is_enabled"),
                rs.getBoolean("must_change_password"),
                rs.getTimestamp("locked_until")
        ), username);

        if (users.isEmpty()) {
            throw new UsernameNotFoundException("Identifiants invalides");
        }

        UserRow user = users.get(0);
        if (!user.enabled()) {
            throw new LockedException("Compte désactivé");
        }
        Timestamp lockedUntil = user.lockedUntil();
        if (lockedUntil != null && lockedUntil.toInstant().isAfter(Instant.now())) {
            throw new LockedException("Compte temporairement verrouillé");
        }

        List<String> roles = jdbc.queryForList("""
                SELECT r.code
                FROM app_role r
                JOIN user_role ur ON ur.role_id = r.id
                WHERE ur.user_id = ?
                ORDER BY r.code
                """, String.class, user.id());

        List<String> permissions = jdbc.queryForList("""
                SELECT DISTINCT p.code
                FROM app_permission p
                JOIN role_permission rp ON rp.permission_id = p.id
                JOIN user_role ur ON ur.role_id = rp.role_id
                WHERE ur.user_id = ?
                ORDER BY p.code
                """, String.class, user.id());

        return new SchoolUserDetails(user.id(), user.username(), user.passwordHash(),
                user.enabled(), user.mustChangePassword(), roles, permissions);
    }

    private record UserRow(UUID id, String username, String passwordHash, boolean enabled,
                           boolean mustChangePassword, Timestamp lockedUntil) {}
}
