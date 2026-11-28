package dev.jxstaff;

import dev.jxstaff.util.DurationUtil;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DurationUtilTest {

    @Test
    void parsesAndFormatsDurations() {
        assertEquals(1_800_000L, DurationUtil.parseMillis("30m"));
        assertEquals(5_400_000L, DurationUtil.parseMillis("1h30m"));
        assertEquals(604_800_000L, DurationUtil.parseMillis("7d"));
        assertEquals(0L, DurationUtil.parseMillis("perm"));
        assertEquals(-1L, DurationUtil.parseMillis("invalid"));
        assertEquals("1d 1h", DurationUtil.formatRemaining(90_000_000L, "Permanent"));
    }
}
