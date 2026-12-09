package ml.astraschool.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

import java.util.UUID;
import ml.astraschool.dto.students.EnrollmentRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.ResultSetExtractor;
import org.springframework.web.server.ResponseStatusException;

class StudentEnrollmentServiceTest {
    private JdbcTemplate jdbc;
    private StudentEnrollmentService service;
    private final UUID studentId = UUID.randomUUID();
    private final UUID yearId = UUID.randomUUID();
    private final UUID classId = UUID.randomUUID();
    private final UUID actorId = UUID.randomUUID();

    @BeforeEach
    void setUp() {
        jdbc = mock(JdbcTemplate.class);
        service = new StudentEnrollmentService(jdbc);
    }

    @Test
    void rejectsOrdinaryInitialAdmissionOutsideTenthGrade() {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), any(Object[].class)))
                .thenReturn(true, true, true, false);
        when(jdbc.queryForObject(anyString(), eq(String.class), any(Object[].class)))
                .thenReturn("11E");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.createEnrollment(request(null), actorId));

        assertEquals(409, error.getStatusCode().value());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsReenrollmentThroughInitialAdmissionEndpoint() {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), any(Object[].class)))
                .thenReturn(true, true, true, true);
        when(jdbc.queryForObject(anyString(), eq(String.class), any(Object[].class)))
                .thenReturn("10E");

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.createEnrollment(request(null), actorId));

        assertEquals(409, error.getStatusCode().value());
        assertTrue(error.getReason().contains("parcours"));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void rejectsAnOverCapacityClassBeforeCreatingEnrollment() throws Exception {
        when(jdbc.queryForObject(anyString(), eq(Boolean.class), any(Object[].class)))
                .thenReturn(true, true, true, false);
        when(jdbc.queryForObject(anyString(), eq(String.class), any(Object[].class)))
                .thenReturn("10E");
        doAnswer(invocation -> {
            ResultSetExtractor<Integer> extractor = invocation.getArgument(1);
            java.sql.ResultSet rs = mock(java.sql.ResultSet.class);
            when(rs.next()).thenReturn(true);
            when(rs.getInt("capacity")).thenReturn(35);
            when(rs.wasNull()).thenReturn(false);
            return extractor.extractData(rs);
        }).when(jdbc).query(anyString(),
                org.mockito.ArgumentMatchers.<ResultSetExtractor<Integer>>any(),
                any(Object[].class));
        when(jdbc.queryForObject(anyString(), eq(Integer.class), any(Object[].class)))
                .thenReturn(35);

        ResponseStatusException error = assertThrows(ResponseStatusException.class,
                () -> service.createEnrollment(request(null), actorId));

        assertEquals(409, error.getStatusCode().value());
        assertTrue(error.getReason().contains("35/35"));
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    private EnrollmentRequest request(String previousSchool) {
        return new EnrollmentRequest(studentId, yearId, classId, "REGULIER",
                "INS-2026-0001", null, previousSchool, null);
    }
}
