package cn.edu.club.time;

import static org.junit.jupiter.api.Assertions.*;
import java.time.*;
import org.junit.jupiter.api.Test;

class BusinessTimeTest {
    @Test
    void truncatesRatherThanRoundsAndUsesTheInjectedInstant() {
        Instant instant = Instant.parse("2026-11-08T01:30:00.123999Z");
        BusinessTime time = new BusinessTime(Clock.fixed(instant, ZoneId.of("Asia/Shanghai")));
        assertEquals(Instant.parse("2026-11-08T01:30:00.123Z"), time.now());
        assertFalse(time.now().isBefore(Instant.parse("2026-11-08T01:30:00.123Z")));
    }
}
