package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;
class WindowsOwnProcessProbeTest {
    @Test void convertsNativeDurationWithoutEpochSubtraction() {
        assertEquals(1L, WindowsOwnProcessProbe.millis(0, 10000));
        assertEquals(429496L, WindowsOwnProcessProbe.millis(1, 0));
        assertNull(WindowsOwnProcessProbe.millis(Integer.MIN_VALUE, 0));
    }
    @Test void realWindowsCurrentProcessCounters() {
        assumeTrue(System.getProperty("os.name", "").startsWith("Windows"));
        var probe = new WindowsOwnProcessProbe(); var first = probe.sample(); var second = probe.sample();
        assertEquals("WIN32_CURRENT_PROCESS_NATIVE", first.get("source"));
        assertEquals("CAPTURED", first.get("memoryStatus"));
        assertEquals("CAPTURED", first.get("ioStatus"));
        assertEquals("CAPTURED", first.get("cpuTimesStatus"));
        assertTrue(((Number)first.get("residentBytes")).longValue()>0);
        assertTrue(((Number)first.get("privateCommitBytes")).longValue()>0);
        assertNull(first.get("virtualBytes")); assertNull(first.get("ioReadDeltaBytes"));
        assertTrue(((Number)second.get("ioReadDeltaBytes")).longValue()>=0);
        assertTrue(((Number)second.get("ioWriteDeltaBytes")).longValue()>=0);
        assertTrue(((Number)second.get("osUserTimeMsTotal")).longValue()>=((Number)first.get("osUserTimeMsTotal")).longValue());
    }
}
