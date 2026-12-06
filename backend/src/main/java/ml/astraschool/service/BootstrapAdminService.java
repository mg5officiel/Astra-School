package ml.astraschool.service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.UUID;
import ml.astraschool.dto.admin.BootstrapAdminRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class BootstrapAdminService {
    private final JdbcTemplate jdbc;
    private final PasswordEncoder passwordEncoder;
    private final String bootstrapToken;

    public BootstrapAdminService(JdbcTemplate jdbc, PasswordEncoder passwordEncoder,
            @Value("${app.security.bootstrap-token:}") String bootstrapToken) {
        this.jdbc = jdbc;
        this.passwordEncoder = passwordEncoder;
        this.bootstrapToken = bootstrapToken;
    }

    @Transactional
    public UUID createFirstAdministrator(String suppliedToken, BootstrapAdminRequest request) {
        jdbc.execute("SELECT pg_advisory_xact_lock(728194031)");
        if (bootstrapToken == null || bootstrapToken.isBlank()) {
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "La configuration initiale n'est pas activée.");
        }
        if (suppliedToken == null || !MessageDigest.isEqual(
                bootstrapToken.getBytes(StandardCharsets.UTF_8),
                suppliedToken.getBytes(StandardCharsets.UTF_8))) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Jeton d'initialisation invalide.");
        }
        if (jdbc.queryForObject("SELECT count(*) FROM app_user", Long.class) > 0) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Le compte administrateur initial existe déjà.");
        }
        ensureBcryptLength(request.password());
        UUID id = jdbc.queryForObject("""
                INSERT INTO app_user(username, password_hash, first_name, last_name, email, phone,
                                     is_enabled, must_change_password)
                VALUES (lower(trim(?)), ?, trim(?), trim(?), nullif(trim(?), ''), nullif(trim(?), ''),
                        TRUE, FALSE)
                RETURNING id
                """, UUID.class, request.username(), passwordEncoder.encode(request.password()),
                request.firstName(), request.lastName(), request.email(), request.phone());
        jdbc.update("""
                INSERT INTO user_role(user_id, role_id)
                SELECT ?, id FROM app_role WHERE code = 'ADMINISTRATEUR'
                """, id);
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, 'BOOTSTRAP_ADMIN_CREATED', 'APP_USER', ?, jsonb_build_object('username', ?))
                """, id, id.toString(), request.username());
        return id;
    }

    static void ensureBcryptLength(String password) {
        if (password.getBytes(StandardCharsets.UTF_8).length > 72) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Le mot de passe dépasse la limite de sécurité BCrypt (72 octets UTF-8).");
        }
    }
}
