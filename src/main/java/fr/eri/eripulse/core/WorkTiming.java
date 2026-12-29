package fr.eri.eripulse.core;
import java.util.*;
/** Deep-only completed invocation wall times. Categories overlap and are not additive CPU time.
 * Type totals remain exact for every observed call, including an explicit overflow bucket.
 * Position sums are exact for admitted coordinates only; top individual calls include all observed coordinates.
 */
public final class WorkTiming {
 public enum Kind {ENTITY_TICK,BLOCK_ENTITY_TICK,CHUNK_TICK,DATAPACK_FUNCTION,EVENT_LISTENER,MIXIN_CALLBACK}
 public record Position(String dimension,int x,int y,int z){public Position{Objects.requireNonNull(dimension);if(dimension.length()>256)throw new IllegalArgumentException("dimension");}}
 public record Counter(long count,long wallNs,long maxNs){}
 public record TypeRow(String id,Counter timing){}
 public record PositionRow(Position position,Counter timing){}
 public record Spike(String id,Position position,long atMs,long wallNs){}
 public record KindReport(Kind kind,Counter total,List<TypeRow> types,Counter omittedType, List<PositionRow> positions,
                          Counter omittedPosition,Counter noPosition,List<Spike> topIndividualCalls){}
 public record Snapshot(String scope,int typeLimitPerKind,int positionLimitPerKind,int spikeLimitPerKind,long invalid,long unmatched,List<KindReport> kinds){}
 private static final int TYPE_LIMIT=2048,POSITION_LIMIT=4096,SPIKE_LIMIT=100;
 private static final class Acc {
  long count,sum,max;
  void add(long ns){count++;sum=Math.addExact(sum,ns);max=Math.max(max,ns);}
  Counter freeze(){return new Counter(count,sum,max);}
 }
 private static final Comparator<Spike> SPIKE_ORDER=Comparator.comparingLong(Spike::wallNs).thenComparingLong(Spike::atMs).thenComparing(Spike::id);
 private static final class Bucket {
  final Acc total=new Acc(),omittedType=new Acc(),omittedPosition=new Acc(),noPosition=new Acc();
  final Map<String,Acc> types=new HashMap<>();
  final Map<Position,Acc> positions=new HashMap<>();
  final PriorityQueue<Spike> spikes=new PriorityQueue<>(SPIKE_LIMIT,SPIKE_ORDER);
  void add(String id,Position pos,long ns,long atMs){
   total.add(ns);
   Acc t=types.get(id);if(t==null&&types.size()<TYPE_LIMIT){t=new Acc();types.put(id,t);}if(t==null)omittedType.add(ns);else t.add(ns);
   if(pos==null)noPosition.add(ns);else{Acc p=positions.get(pos);if(p==null&&positions.size()<POSITION_LIMIT){p=new Acc();positions.put(pos,p);}if(p==null)omittedPosition.add(ns);else p.add(ns);}
   if(spikes.size()<SPIKE_LIMIT||ns>spikes.peek().wallNs()){if(spikes.size()==SPIKE_LIMIT)spikes.remove();spikes.add(new Spike(id,pos,atMs,ns));}
  }
  KindReport snapshot(Kind kind){
   var ts=types.entrySet().stream().map(e->new TypeRow(e.getKey(),e.getValue().freeze())).sorted(Comparator.comparingLong((TypeRow x)->x.timing().wallNs()).reversed().thenComparing(TypeRow::id)).toList();
   var ps=positions.entrySet().stream().map(e->new PositionRow(e.getKey(),e.getValue().freeze())).sorted(Comparator.comparingLong((PositionRow x)->x.timing().wallNs()).reversed().thenComparing(x->x.position().dimension()).thenComparingInt(x->x.position().x()).thenComparingInt(x->x.position().y()).thenComparingInt(x->x.position().z())).toList();
   return new KindReport(kind,total.freeze(),ts,omittedType.freeze(),ps,omittedPosition.freeze(),noPosition.freeze(),spikes.stream().sorted(SPIKE_ORDER.reversed()).toList());
  }
 }
 private final EnumMap<Kind,Bucket> buckets=new EnumMap<>(Kind.class);
 private long invalid,unmatched;
 private boolean sealed;
 public synchronized void add(Kind kind,String id,Position position,long wallNs,long elapsedMs){
  if(sealed)return;
  if(kind==null||id==null||id.isBlank()||id.length()>1024||wallNs<0||elapsedMs<0){invalid++;return;}
  buckets.computeIfAbsent(kind,k->new Bucket()).add(id,position,wallNs,elapsedMs);
 }
 public synchronized void unmatched(){if(!sealed)unmatched++;}
 public synchronized void seal(){sealed=true;}
 public synchronized Snapshot snapshot(){
  return new Snapshot("COMPLETED_INVOCATION_WALL_TIME_OVERLAPPING_KINDS_NOT_EXCLUSIVE_CPU",TYPE_LIMIT,POSITION_LIMIT,SPIKE_LIMIT,invalid,unmatched,
   buckets.entrySet().stream().map(e->e.getValue().snapshot(e.getKey())).toList());
 }
}
