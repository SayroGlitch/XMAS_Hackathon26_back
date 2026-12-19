package com.volnet.backend.attendance;

import static com.volnet.backend.attendance.AttendanceService.minutes;
import static com.volnet.backend.penalty.Penalties.late;

import static org.junit.jupiter.api.Assertions.*;

import org.junit.jupiter.api.Test;

import java.time.Instant;

class RulesTest {
    final Instant a = Instant.EPOCH, b = a.plusSeconds(14400);

    @Test
    void worked() {
        assertEquals(240, minutes(a, b, a.minusSeconds(1), b.plusSeconds(1)));
        assertEquals(210, minutes(a, b, a.plusSeconds(1800), b));
        assertEquals(150, minutes(a, b, a.plusSeconds(3600), b.minusSeconds(1800)));
        assertEquals(0, minutes(a, b, a, null));
        assertEquals(0, minutes(a, b, null, null));
        assertEquals(0, minutes(a, b, b, b.plusSeconds(10)));
    }

    @Test
    void boundary() {
        assertTrue(late(a, a.plusSeconds(72 * 3600), 72));
        assertFalse(late(a, a.plusSeconds(73 * 3600), 72));
    }
}
