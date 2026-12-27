package fr.eri.eripulse.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Capture-local packet metadata only: no endpoint, payload, channel object,
 * player identity, or packet instance retained. Object and codec observations
 * are separate, never added or equated to transport/wire bytes.
 */
public final class PacketLedger {
    public enum Stream { OBJECT_IN, OBJECT_OUT, CODEC_IN, CODEC_OUT }
    public static final int TYPE_LIMIT = 1024, SECONDS = 301;
    private static final int MAX_NAME = 256;
    private final long originNs;
    private final int typeLimit;
    private final Counter[] streams = new Counter[Stream.values().length];
    private final long[][] counts = new long[SECONDS][streams.length];
    private final long[][] bytes = new long[SECONDS][streams.length];
    private boolean sealed;
    private long rejected;

    private static final class Counter {
        long events, encodedBytes, untypedEvents, untypedBytes;
        final Map<String, long[]> types = new LinkedHashMap<>();
    }

    public PacketLedger(long originNs) { this(originNs, TYPE_LIMIT); }
    PacketLedger(long originNs, int typeLimit) {
        if (typeLimit < 1 || typeLimit > TYPE_LIMIT) throw new IllegalArgumentException("type limit");
        this.originNs = originNs;
        this.typeLimit = typeLimit;
        for (int i=0; i<streams.length; i++) streams[i] = new Counter();
    }

    /** Caller passes the observation timestamp, not a later scheduled task time. */
    public synchronized boolean observe(Stream stream, Class<?> packetType, int encodedBytes, long nowNs) {
        if (sealed) return false;
        long elapsed = nowNs-originNs;
        if (stream == null || packetType == null || elapsed < 0 ||
            elapsed/1_000_000_000L >= SECONDS ||
            (isCodec(stream) ? encodedBytes < 0 : encodedBytes != -1)) {
            rejected++;
            return false;
        }
        int index = stream.ordinal(), second = (int)(elapsed/1_000_000_000L);
        long amount = isCodec(stream) ? encodedBytes : 0;
        Counter c = streams[index];
        c.events++; c.encodedBytes += amount;
        counts[second][index]++; bytes[second][index] += amount;
        String name = packetType.getName();
        long[] type = c.types.get(name);
        if (type == null && name.length() <= MAX_NAME && c.types.size() < typeLimit) {
            type = new long[2]; c.types.put(name,type);
        }
        if (type == null) { c.untypedEvents++; c.untypedBytes += amount; }
        else { type[0]++; type[1] += amount; }
        return true;
    }

    private static boolean isCodec(Stream stream) {
        return stream == Stream.CODEC_IN || stream == Stream.CODEC_OUT;
    }

    public synchronized void seal() { sealed=true; }

    public synchronized Snapshot closeAndSnapshot() {
        sealed = true;
        List<StreamSummary> summaries = new ArrayList<>();
        List<Bucket> timeline = new ArrayList<>();
        for (Stream s : Stream.values()) {
            Counter c = streams[s.ordinal()];
            List<TypeRow> rows = new ArrayList<>();
            c.types.forEach((name, v) -> rows.add(new TypeRow(name,v[0],isCodec(s)?v[1]:null)));
            rows.sort(java.util.Comparator.comparingLong(TypeRow::events).reversed().thenComparing(TypeRow::className));
            summaries.add(new StreamSummary(s,c.events,isCodec(s)?c.encodedBytes:null,
                c.untypedEvents,isCodec(s)?c.untypedBytes:null,List.copyOf(rows)));
            for (int i=0;i<SECONDS;i++) if (counts[i][s.ordinal()] != 0)
                timeline.add(new Bucket(i,s,counts[i][s.ordinal()],isCodec(s)?bytes[i][s.ordinal()]:null));
        }
        timeline.sort(java.util.Comparator.comparingInt(Bucket::second).thenComparing(Bucket::stream));
        return new Snapshot(typeLimit,rejected,List.copyOf(summaries),List.copyOf(timeline));
    }

    public record TypeRow(String className,long events,Long encodedBytes) {}
    public record StreamSummary(Stream stream,long events,Long encodedBytes,
                                long untypedEvents,Long untypedEncodedBytes,List<TypeRow> types) {}
    public record Bucket(int second,Stream stream,long events,Long encodedBytes) {}
    public record Snapshot(int typeLimit,long rejectedEvents,List<StreamSummary> streams,List<Bucket> timeline) {}
}
