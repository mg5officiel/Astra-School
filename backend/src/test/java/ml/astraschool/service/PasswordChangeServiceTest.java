package ml.astraschool.service;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.UUID;
import ml.astraschool.dto.auth.ChangePasswordRequest;
import ml.astraschool.security.SchoolUserDetails;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.web.server.ResponseStatusException;

class PasswordChangeServiceTest {
    private JdbcTemplate jdbc;
    private PasswordEncoder encoder;
    private PasswordChangeService service;
    private SchoolUserDetails user;

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        encoder = mock(PasswordEncoder.class);
        service = new PasswordChangeService(jdbc, encoder);
        user = new SchoolUserDetails(UUID.randomUUID(), "admin", "encoded-current",
                true, true, List.of("ADMINISTRATEUR"), List.of("USER_READ"));
    }

    @Test
    void rejectsAnIncorrectCurrentPasswordWithoutChangingAnything() {
        when(encoder.matches("wrong-password", "encoded-current")).thenReturn(false);

        assertThrows(ResponseStatusException.class, () -> service.changePassword(user,
                new ChangePasswordRequest("wrong-password", "New-Secure-Password-2026")));

        verify(jdbc, never()).update(anyString(), any(Object[].class));
        verify(encoder, never()).encode(anyString());
    }

    @Test
    void rejectsReusingTheCurrentPassword() {
        when(encoder.matches("Same-Password-2026", "encoded-current")).thenReturn(true);

        assertThrows(ResponseStatusException.class, () -> service.changePassword(user,
                new ChangePasswordRequest("Same-Password-2026", "Same-Password-2026")));

        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsPasswordsExceedingBcryptUtf8Limit() {
        String tooLong = "é".repeat(37); // 74 octets UTF-8

        assertThrows(ResponseStatusException.class, () -> service.changePassword(user,
                new ChangePasswordRequest("current-password", tooLong)));
    }

    @Test
    void changesPasswordAndWritesAuditWhenCurrentPasswordIsCorrect() {
        when(encoder.matches("Current-Password-2026", "encoded-current")).thenReturn(true);
        when(encoder.encode("New-Secure-Password-2026")).thenReturn("encoded-new");

        assertDoesNotThrow(() -> service.changePassword(user,
                new ChangePasswordRequest("Current-Password-2026", "New-Secure-Password-2026")));

        verify(encoder).encode("New-Secure-Password-2026");
        verify(jdbc, times(3)).update(anyString(), any(Object[].class));
    }
}
