package fr.eri.eripulse.core;
import java.util.*;

/** Fixed independent type and second quotas for expensive stack aggregation, not event totals. */
final class JfrEvidenceBudget {
 private static final int BUCKETS=307;
 private static final Map<String,Integer> LIMITS=Map.ofEntries(
  Map.entry("jdk.ExecutionSample",256),Map.entry("jdk.NativeMethodSample",128),Map.entry("jdk.ObjectAllocationSample",192),
  Map.entry("jdk.ThreadPark",16),Map.entry("jdk.ThreadSleep",16),Map.entry("jdk.JavaMonitorEnter",32),
  Map.entry("jdk.GarbageCollection",32),Map.entry("jdk.GCPhasePause",32),Map.entry("jdk.FileRead",32),Map.entry("jdk.FileWrite",32),
  Map.entry("jdk.SocketRead",32),Map.entry("jdk.SocketWrite",32),Map.entry("jdk.OldObjectSample",32));
 private final Map<String,int[]> perSecond=new HashMap<>();
 private final Map<String,Long> kept=new TreeMap<>(),omitted=new TreeMap<>();
 private long dropped;
 boolean accept(String type,long atMs){
  Integer limit=LIMITS.get(type);if(limit==null)throw new IllegalArgumentException("event type");
  int second=(int)Math.max(0,Math.min(BUCKETS-1,Math.floorDiv(atMs,1000L)+1));
  int[] count=perSecond.computeIfAbsent(type,k->new int[BUCKETS]);
  if(count[second]>=limit){dropped++;omitted.merge(type,1L,Long::sum);return false;}
  count[second]++;kept.merge(type,1L,Long::sum);return true;
 }
 long dropped(){return dropped;}
 Map<String,Object> report(){return Map.of("strategy","TYPE_SECOND_QUOTA_FIRST_OBSERVED", "bucketCount",BUCKETS,
  "limitsPerSecond",LIMITS,"acceptedByType",Map.copyOf(kept),"omittedByType",Map.copyOf(omitted),"omittedEvents",dropped,
  "note","Quota applies to stack/leaf/detail evidence only; totals and available timeline are aggregated over retained recording events. Counts in sampled stacks are not scaled.");}
}
