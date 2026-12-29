package fr.eri.eripulse.core;

import com.sun.jna.Native;
import com.sun.jna.Structure;
import com.sun.jna.platform.win32.BaseTSD.SIZE_T;
import com.sun.jna.platform.win32.Kernel32;
import com.sun.jna.platform.win32.WinBase.FILETIME;
import com.sun.jna.platform.win32.WinNT.HANDLE;
import com.sun.jna.platform.win32.WinNT.IO_COUNTERS;
import com.sun.jna.win32.StdCallLibrary;
import java.util.LinkedHashMap;
import java.util.Map;

/** Current-process-only counters; no WMI enumeration, elevation or background service. */
public final class WindowsOwnProcessProbe {
    public interface MemoryApi extends StdCallLibrary {
        boolean GetProcessMemoryInfo(HANDLE process, MemoryCounters counters, int size);
    }

    @Structure.FieldOrder({"cb", "pageFaultCount", "peakWorkingSetSize", "workingSetSize", "quotaPeakPagedPoolUsage",
            "quotaPagedPoolUsage", "quotaPeakNonPagedPoolUsage", "quotaNonPagedPoolUsage", "pagefileUsage", "peakPagefileUsage", "privateUsage"})
    public static final class MemoryCounters extends Structure {
        public int cb, pageFaultCount;
        public SIZE_T peakWorkingSetSize = new SIZE_T(), workingSetSize = new SIZE_T();
        public SIZE_T quotaPeakPagedPoolUsage = new SIZE_T(), quotaPagedPoolUsage = new SIZE_T();
        public SIZE_T quotaPeakNonPagedPoolUsage = new SIZE_T(), quotaNonPagedPoolUsage = new SIZE_T();
        public SIZE_T pagefileUsage = new SIZE_T(), peakPagefileUsage = new SIZE_T(), privateUsage = new SIZE_T();
    }

    private final Kernel32 kernel = Kernel32.INSTANCE;
    private final MemoryApi memory = Native.load("psapi", MemoryApi.class);
    // GetCurrentProcess returns a pseudohandle: never CloseHandle it or accept an arbitrary PID.
    private final HANDLE current = kernel.GetCurrentProcess();
    private final MemoryCounters memoryCounters = new MemoryCounters();
    private final IO_COUNTERS io = new IO_COUNTERS();
    private final FILETIME creation = new FILETIME(), exit = new FILETIME(), user = new FILETIME(), system = new FILETIME();
    private Long priorRead, priorWrite;

    static Long millis(int high, int low) {
        long ticks = (Integer.toUnsignedLong(high) << 32) | Integer.toUnsignedLong(low);
        return ticks < 0 ? null : ticks / 10_000L;
    }
    private static Long positive(long value) { return value < 0 ? null : value; }
    private static Long delta(Long value, Long prior) { return value == null || prior == null || value < prior ? null : value-prior; }

    public Map<String,Object> sample() {
        Map<String,Object> result = new LinkedHashMap<>();
        result.put("source", "WIN32_CURRENT_PROCESS_NATIVE");
        memoryCounters.cb = memoryCounters.size();
        boolean memoryOk = memory.GetProcessMemoryInfo(current, memoryCounters, memoryCounters.cb);
        result.put("memoryStatus", memoryOk ? "CAPTURED" : "UNAVAILABLE_NATIVE_ERROR");
        result.put("residentBytes", memoryOk ? positive(memoryCounters.workingSetSize.longValue()) : null);
        result.put("privateCommitBytes", memoryOk ? positive(memoryCounters.privateUsage.longValue()) : null);
        result.put("virtualBytes", null);
        result.put("virtualBytesStatus", "UNAVAILABLE_ADDRESS_SPACE_SIZE_NOT_PRIVATE_COMMIT");
        result.put("pageFaultCountTotal", memoryOk ? Integer.toUnsignedLong(memoryCounters.pageFaultCount) : null);
        boolean ioOk = kernel.GetProcessIoCounters(current, io);
        Long read = ioOk ? positive(io.ReadTransferCount) : null, write = ioOk ? positive(io.WriteTransferCount) : null;
        result.put("ioStatus", ioOk ? "CAPTURED" : "UNAVAILABLE_NATIVE_ERROR");
        result.put("ioReadBytesTotal", read); result.put("ioWriteBytesTotal", write);
        result.put("ioReadDeltaBytes", delta(read, priorRead)); result.put("ioWriteDeltaBytes", delta(write, priorWrite));
        // Missing observations break the delta chain, so it cannot impersonate one interval.
        priorRead = read; priorWrite = write;
        boolean timeOk = kernel.GetProcessTimes(current, creation, exit, system, user);
        result.put("cpuTimesStatus", timeOk ? "CAPTURED" : "UNAVAILABLE_NATIVE_ERROR");
        result.put("osKernelTimeMsTotal", timeOk ? millis(system.dwHighDateTime, system.dwLowDateTime) : null);
        result.put("osUserTimeMsTotal", timeOk ? millis(user.dwHighDateTime, user.dwLowDateTime) : null);
        return result;
    }
}
