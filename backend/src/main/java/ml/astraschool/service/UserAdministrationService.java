package ml.astraschool.service;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.admin.AssignRolesRequest;
import ml.astraschool.dto.admin.CreateUserRequest;
import ml.astraschool.dto.admin.UpdateUserRequest;
import ml.astraschool.dto.admin.UserSummary;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class UserAdministrationService {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;

    public UserAdministrationService(JdbcTemplate jdbc, PasswordEncoder passwordEncoder) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
    }

    public List<UserSummary> listUsers() {
        var rows = jdbc.query("""
                SELECT id, username, first_name, last_name, email, phone, is_enabled,
                       must_change_password, created_at
                FROM app_user ORDER BY last_name, first_name, username
                """, (rs, n) -> new UserRow(rs.getObject("id", UUID.class), rs.getString("username"),
                rs.getString("first_name"), rs.getString("last_name"), rs.getString("email"),
                rs.getString("phone"), rs.getBoolean("is_enabled"),
                rs.getBoolean("must_change_password"), rs.getObject("created_at", java.time.OffsetDateTime.class)));
        List<UserSummary> result = new ArrayList<>();
        for (UserRow row : rows) {
            List<String> roles = jdbc.queryForList("""
                    SELECT r.code FROM app_role r JOIN user_role ur ON ur.role_id = r.id
                    WHERE ur.user_id = ? ORDER BY r.code
                    """, String.class, row.id());
            result.add(new UserSummary(row.id(), row.username(), row.firstName(), row.lastName(),
                    row.email(), row.phone(), row.enabled(), row.mustChangePassword(), roles, row.createdAt()));
        }
        return result;
    }

    @Transactional
    public UUID createUser(CreateUserRequest request, UUID actorId) {
        BootstrapAdminService.ensureBcryptLength(request.temporaryPassword());
        validateRoles(request.roles());
        UUID id;
        try {
            id = jdbc.queryForObject("""
                    INSERT INTO app_user(username, password_hash, first_name, last_name, email, phone,
                                         is_enabled, must_change_password)
                    VALUES (lower(trim(?)), ?, trim(?), trim(?), nullif(trim(?), ''), nullif(trim(?), ''),
                            TRUE, TRUE)
                    RETURNING id
                    """, UUID.class, request.username(), passwordEncoder.encode(request.temporaryPassword()),
                    request.firstName(), request.lastName(), request.email(), request.phone());
        } catch (org.springframework.dao.DuplicateKeyException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Nom d'utilisateur ou adresse e-mail déjà utilisé.");
        }
        replaceRoles(id, request.roles());
        audit(actorId, "USER_CREATED", id, request.username());
        return id;
    }

    @Transactional
    public void updateUser(UUID id, UpdateUserRequest request, UUID actorId) {
        int changed = jdbc.update("""
                UPDATE app_user SET
                    first_name = COALESCE(NULLIF(trim(?), ''), first_name),
                    last_name = COALESCE(NULLIF(trim(?), ''), last_name),
                    email = CASE WHEN ? IS NULL THEN email ELSE nullif(trim(?), '') END,
                    phone = CASE WHEN ? IS NULL THEN phone ELSE nullif(trim(?), '') END,
                    updated_at = now()
                WHERE id = ?
                """, request.firstName(), request.lastName(), request.email(), request.email(),
                request.phone(), request.phone(), id);
        if (changed == 0) throw notFound();
        audit(actorId, "USER_UPDATED", id, "Profil utilisateur modifié");
    }

    @Transactional
    public void disableUser(UUID id, UUID actorId) {
        if (id.equals(actorId)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Vous ne pouvez pas désactiver votre propre compte.");
        }
        ensureNotLastAdministrator(id);
        int changed = jdbc.update("UPDATE app_user SET is_enabled = FALSE, updated_at = now() WHERE id = ?", id);
        if (changed == 0) throw notFound();
        jdbc.update("UPDATE refresh_token SET revoked_at = now() WHERE user_id = ? AND revoked_at IS NULL", id);
        audit(actorId, "USER_DISABLED", id, "Compte désactivé");
    }

    @Transactional
    public void enableUser(UUID id, UUID actorId) {
        int changed = jdbc.update("UPDATE app_user SET is_enabled = TRUE, locked_until = NULL, failed_login_attempts = 0, updated_at = now() WHERE id = ?", id);
        if (changed == 0) throw notFound();
        audit(actorId, "USER_ENABLED", id, "Compte réactivé");
    }

    @Transactional
    public void assignRoles(UUID id, AssignRolesRequest request, UUID actorId) {
        validateRoles(request.roles());
        if (id.equals(actorId) && !request.roles().contains("ADMINISTRATEUR")) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Vous ne pouvez pas retirer votre propre rôle administrateur.");
        }
        if (!request.roles().contains("ADMINISTRATEUR")) ensureNotLastAdministrator(id);
        if (jdbc.queryForObject("SELECT count(*) FROM app_user WHERE id = ?", Long.class, id) == 0) {
            throw notFound();
        }
        replaceRoles(id, request.roles());
        audit(actorId, "USER_ROLES_CHANGED", id, String.join(",", request.roles()));
    }

    public List<RoleSummary> listRoles() {
        return jdbc.query("""
                SELECT r.code, r.label, count(rp.permission_id) AS permission_count
                FROM app_role r LEFT JOIN role_permission rp ON rp.role_id = r.id
                GROUP BY r.id, r.code, r.label ORDER BY r.code
                """, (rs, n) -> new RoleSummary(rs.getString("code"), rs.getString("label"),
                rs.getInt("permission_count")));
    }

    private void validateRoles(List<String> roles) {
        String placeholders = String.join(",", java.util.Collections.nCopies(roles.size(), "?"));
        long count = jdbc.queryForObject("SELECT count(*) FROM app_role WHERE code IN (" + placeholders + ")",
                Long.class, roles.toArray());
        if (count != roles.stream().distinct().count()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Un ou plusieurs rôles sont inconnus ou dupliqués.");
        }
    }

    private void replaceRoles(UUID userId, List<String> roles) {
        jdbc.update("DELETE FROM user_role WHERE user_id = ?", userId);
        String placeholders = String.join(",", java.util.Collections.nCopies(roles.size(), "?"));
        String sql = "INSERT INTO user_role(user_id, role_id) SELECT ?, id FROM app_role WHERE code IN ("
                + placeholders + ")";
        Object[] args = new Object[roles.size() + 1];
        args[0] = userId;
        for (int i = 0; i < roles.size(); i++) args[i + 1] = roles.get(i);
        jdbc.update(sql, args);
    }

    private void ensureNotLastAdministrator(UUID userId) {
        boolean isAdmin = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM user_role ur JOIN app_role r ON r.id = ur.role_id
                              WHERE ur.user_id = ? AND r.code = 'ADMINISTRATEUR')
                """, Boolean.class, userId);
        if (!isAdmin) return;

        // Serialize all removals of the ADMINISTRATEUR role. Without this lock,
        // two concurrent transactions could each observe the other admin and
        // both remove their own target, leaving no active administrator.
        jdbc.queryForObject("""
                SELECT id FROM app_role WHERE code = 'ADMINISTRATEUR' FOR UPDATE
                """, UUID.class);

        // Re-check after acquiring the lock because another transaction may
        // have changed this user's roles while this transaction was waiting.
        boolean stillAdmin = jdbc.queryForObject("""
                SELECT EXISTS(SELECT 1 FROM user_role ur JOIN app_role r ON r.id = ur.role_id
                              WHERE ur.user_id = ? AND r.code = 'ADMINISTRATEUR')
                """, Boolean.class, userId);
        if (!stillAdmin) return;

        long others = jdbc.queryForObject("""
                SELECT count(DISTINCT u.id) FROM app_user u
                JOIN user_role ur ON ur.user_id = u.id JOIN app_role r ON r.id = ur.role_id
                WHERE r.code = 'ADMINISTRATEUR' AND u.is_enabled = TRUE AND u.id <> ?
        """, Long.class, userId);
        if (others == 0) throw new ResponseStatusException(HttpStatus.CONFLICT,
                "Impossible de retirer ou désactiver le dernier administrateur actif.");
    }

    private void audit(UUID actorId, String action, UUID entityId, String detail) {
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, ?, 'APP_USER', ?, jsonb_build_object('detail', ?))
                """, actorId, action, entityId.toString(), detail);
    }

    private ResponseStatusException notFound() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "Utilisateur introuvable.");
    }

    private record UserRow(UUID id, String username, String firstName, String lastName,
            String email, String phone, boolean enabled, boolean mustChangePassword,
            java.time.OffsetDateTime createdAt) {}
    public record RoleSummary(String code, String label, int permissionCount) {}
}
