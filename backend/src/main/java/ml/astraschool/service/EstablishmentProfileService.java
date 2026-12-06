package ml.astraschool.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import java.util.UUID;
import ml.astraschool.dto.admin.EstablishmentProfileRequest;
import ml.astraschool.dto.admin.EstablishmentProfileSummary;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
public class EstablishmentProfileService {
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};
    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public EstablishmentProfileService(JdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public EstablishmentProfileSummary get() {
        return jdbc.query("""
                SELECT name, slogan, logo_path, address, phone, email, academy_name, cap_name,
                       country, additional_information
                  FROM establishment_profile WHERE id = 1
                """, rs -> {
            if (!rs.next()) return new EstablishmentProfileSummary("", null, null, null, null,
                    null, null, null, "Mali", Map.of());
            Map<String, Object> additional;
            try {
                additional = objectMapper.readValue(rs.getString("additional_information"), MAP_TYPE);
            } catch (Exception ex) {
                additional = Map.of();
            }
            return new EstablishmentProfileSummary(rs.getString("name"), rs.getString("slogan"),
                    rs.getString("logo_path"), rs.getString("address"), rs.getString("phone"),
                    rs.getString("email"), rs.getString("academy_name"), rs.getString("cap_name"),
                    rs.getString("country"), additional == null ? Map.of() : additional);
        });
    }

    @Transactional
    public void update(EstablishmentProfileRequest request, UUID actorId) {
        String additional;
        try {
            additional = objectMapper.writeValueAsString(
                    request.additionalInformation() == null ? Map.of() : request.additionalInformation());
        } catch (JsonProcessingException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Les informations complémentaires ne sont pas valides.");
        }
        jdbc.update("""
                INSERT INTO establishment_profile(
                    id, name, slogan, logo_path, address, phone, email,
                    academy_name, cap_name, country, additional_information, updated_at
                ) VALUES (1, ?, nullif(trim(?), ''), nullif(trim(?), ''),
                          nullif(trim(?), ''), nullif(trim(?), ''), nullif(trim(?), ''),
                          nullif(trim(?), ''), nullif(trim(?), ''), trim(?), ?::jsonb, now())
                ON CONFLICT (id) DO UPDATE SET
                    name = EXCLUDED.name, slogan = EXCLUDED.slogan, logo_path = EXCLUDED.logo_path,
                    address = EXCLUDED.address, phone = EXCLUDED.phone, email = EXCLUDED.email,
                    academy_name = EXCLUDED.academy_name, cap_name = EXCLUDED.cap_name,
                    country = EXCLUDED.country, additional_information = EXCLUDED.additional_information,
                    updated_at = now()
                """, request.name(), request.slogan(), request.logoPath(), request.address(),
                request.phone(), request.email(), request.academyName(), request.capName(),
                request.country(), additional);
        jdbc.update("""
                INSERT INTO audit_log(actor_user_id, action, entity_type, entity_id, details)
                VALUES (?, 'ESTABLISHMENT_PROFILE_UPDATED', 'ESTABLISHMENT_PROFILE', '1',
                        jsonb_build_object('name', ?))
                """, actorId, request.name());
    }
}
