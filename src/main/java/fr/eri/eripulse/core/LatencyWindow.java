package fr.eri.eripulse.core;
import java.util.Arrays;

/** Bounded exact observations; overflow is explicit, never silently approximated. */
public final class LatencyWindow {
    public record Summary(long count, long dropped, double meanMs, Double p50Ms, Double p95Ms, Double p99Ms, Double maxMs) {}
    private final long[] values;
    private int size;
    private long dropped;
    public LatencyWindow(int capacity) {
        if (capacity < 1 || capacity > 100_000) throw new IllegalArgumentException("capacity");
        values = new long[capacity];
    }
    public synchronized void add(long ns) {
        if (ns < 0) return;
        if (size == values.length) { dropped++; return; }
        values[size++] = ns;
    }
    public synchronized Summary drain() {
        long[] sorted = Arrays.copyOf(values, size);
        Arrays.sort(sorted);
        double total = 0;
        for (long d : sorted) total += d / 1e6;
        Summary result = new Summary(size, dropped, size == 0 ? 0 : total / size,
            percentile(sorted, .50), percentile(sorted, .95), percentile(sorted, .99), percentile(sorted, 1));
        size = 0; dropped = 0;
        return result;
    }
    private static Double percentile(long[] a, double p) {
        return a.length == 0 ? null : a[Math.max(0, (int)Math.ceil(a.length*p)-1)] / 1e6;
    }
}
