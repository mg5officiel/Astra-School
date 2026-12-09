package ml.astraschool.service;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

@ExtendWith(MockitoExtension.class)
class LoginAttemptServiceTest {
    @Mock
    private JdbcTemplate jdbc;

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void recordsFailedAttemptUsingConfiguredThresholdAndDuration() {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(5), eq(15), eq("unknown")))
                .thenReturn(List.of());

        new LoginAttemptService(jdbc, 5, 15).recordFailure("unknown");

        verify(jdbc).query(anyString(), any(RowMapper.class), eq(5), eq(15), eq("unknown"));
    }

    @Test
    void successfulLoginResetsCounterAndRecordsTimestamp() {
        UUID userId = UUID.randomUUID();

        new LoginAttemptService(jdbc, 5, 15).recordSuccess(userId);

        verify(jdbc).update(
                org.mockito.ArgumentMatchers.contains("failed_login_attempts = 0"),
                eq(userId));
    }

    @Test
    @SuppressWarnings({"rawtypes", "unchecked"})
    void enforcesMinimumPositiveConfiguration() {
        when(jdbc.query(anyString(), any(RowMapper.class), eq(1), eq(1), eq("user")))
                .thenReturn(List.of());

        new LoginAttemptService(jdbc, 0, 0).recordFailure("user");

        verify(jdbc).query(anyString(), any(RowMapper.class), eq(1), eq(1), eq("user"));
    }
}
