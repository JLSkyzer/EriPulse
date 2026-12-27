package fr.eri.eripulse.core;
import java.util.*;

/** Bounded, role-separated caller, inclusive and call-stack evidence. No causal inference or class loading. */
public final class JfrStackEvidence {
 public record Frame(String name, ModOriginIndex.Origin origin) {
  public Frame { Objects.requireNonNull(name);Objects.requireNonNull(origin); }
 }
 private record Key(String event,String role,Frame frame){}
 private record StackKey(String event,String role,List<Frame> frames){}
 private static final class Metrics {
  long count,durationNsSum,durationNsMax,bytesOrAllocationWeightSum;
  long firstAtMs=Long.MAX_VALUE,lastAtMs=Long.MIN_VALUE;
  void add(long at,long dur,long bytes){count++;durationNsSum=sat(durationNsSum,dur);durationNsMax=Math.max(durationNsMax,dur);
   bytesOrAllocationWeightSum=sat(bytesOrAllocationWeightSum,bytes);firstAtMs=Math.min(firstAtMs,at);lastAtMs=Math.max(lastAtMs,at);}
  private static long sat(long a,long b){return b<=0?a:a>Long.MAX_VALUE-b?Long.MAX_VALUE:a+b;}
  Map<String,Object> row(){return Map.of("count",count,"durationNsSum",durationNsSum,"durationNsMax",durationNsMax,
    "bytesOrAllocationWeightSum",bytesOrAllocationWeightSum,"firstAtMs",firstAtMs,"lastAtMs",lastAtMs);}
 }
 private final int maxInclusive,maxCaller,maxStacks,maxFrames;
 private final Map<Key,Metrics> inclusive=new HashMap<>(),caller=new HashMap<>();
 private final Map<StackKey,Metrics> stacks=new HashMap<>();
 private long eventsWithStack,eventsWithoutStack,eventsWithoutCandidate,droppedInclusive,droppedCaller,droppedStacks,truncatedFrames,sourceTruncatedStackEvents;
 public JfrStackEvidence(){this(4096,2048,512,16);}
 JfrStackEvidence(int maxInclusive,int maxCaller,int maxStacks,int maxFrames){
  if(maxInclusive<1||maxCaller<1||maxStacks<1||maxFrames<1||maxFrames>32)throw new IllegalArgumentException("limits");
  this.maxInclusive=maxInclusive;this.maxCaller=maxCaller;this.maxStacks=maxStacks;this.maxFrames=maxFrames;
 }
 private static <K> boolean add(Map<K,Metrics> map,K key,int cap,long at,long dur,long bytes){
  if(!map.containsKey(key)&&map.size()>=cap)return false;
  map.computeIfAbsent(key,k->new Metrics()).add(at,dur,bytes);return true;
 }
 public void observe(String event,String role,List<Frame> full,long at,long dur,long bytes){
  Objects.requireNonNull(full);observeRetained(event,role,List.copyOf(full.subList(0,Math.min(maxFrames,full.size()))),full.size(),false,at,dur,bytes);
 }
 public void observeRetained(String event,String role,List<Frame> frames,int sourceCount,boolean sourceTruncated,long at,long dur,long bytes){
  Objects.requireNonNull(event);Objects.requireNonNull(role);Objects.requireNonNull(frames);if(frames.size()>maxFrames||sourceCount<frames.size())throw new IllegalArgumentException("stack bound");
  if(sourceTruncated)sourceTruncatedStackEvents++;truncatedFrames+=sourceCount-frames.size();
  if(frames.isEmpty()){eventsWithoutStack++;return;}
  eventsWithStack++;frames=List.copyOf(frames);
  // Count each unique frame once per event: recursive frames must not inflate inclusive sample count.
  for(Frame f:new LinkedHashSet<>(frames))if(!add(inclusive,new Key(event,role,f),maxInclusive,at,dur,bytes))droppedInclusive++;
  // Closest declared archive frame is a candidate caller. Do not skip ambiguous first archive to claim a deeper exact owner.
  Frame candidate=null;
  for(Frame f:frames)if(!f.origin.modIds().isEmpty()){candidate=f;break;}
  if(candidate==null)eventsWithoutCandidate++;
  else if(!add(caller,new Key(event,role,candidate),maxCaller,at,dur,bytes))droppedCaller++;
  if(!add(stacks,new StackKey(event,role,frames),maxStacks,at,dur,bytes))droppedStacks++;
 }
 private static List<Map<String,Object>> rows(Map<Key,Metrics> source){
  return source.entrySet().stream().sorted(Comparator.<Map.Entry<Key,Metrics>>comparingLong(x->x.getValue().count).reversed()
    .thenComparing(x->x.getKey().event).thenComparing(x->x.getKey().role).thenComparing(x->x.getKey().frame.name))
    .map(x->Map.<String,Object>of("type",x.getKey().event,"role",x.getKey().role,"frame",x.getKey().frame.name,"origin",x.getKey().frame.origin,"metrics",x.getValue().row())).toList();
 }
 public Map<String,Object> report(){
  var stackRows=stacks.entrySet().stream().sorted(Comparator.<Map.Entry<StackKey,Metrics>>comparingLong(x->x.getValue().count).reversed()
    .thenComparing(x->x.getKey().event).thenComparing(x->x.getKey().role).thenComparing(x->x.getKey().frames.toString()))
    .map(x->Map.<String,Object>of("type",x.getKey().event,"role",x.getKey().role,"frames",x.getKey().frames,"metrics",x.getValue().row())).toList();
  Map<String,Object> result=new LinkedHashMap<>();
  result.put("eventStacksObserved",eventsWithStack);result.put("eventsWithoutStack",eventsWithoutStack);result.put("eventsWithoutCandidate",eventsWithoutCandidate);
  result.put("truncatedFrames",truncatedFrames);result.put("sourceTruncatedStackEvents",sourceTruncatedStackEvents);result.put("droppedInclusiveObservations",droppedInclusive);result.put("droppedCallerEvents",droppedCaller);result.put("droppedStackEvents",droppedStacks);
  result.put("status","CAPTURED_BOUNDED_STACK_EVIDENCE");result.put("inclusiveHotspots",rows(inclusive));result.put("candidateCallerHotspots",rows(caller));result.put("sampledCallStacks",stackRows);
  result.put("notes",List.of("Inclusive metrics may count one event at multiple frames, not additive. Recursive duplicate frames within one retained stack counted once.",
      "Candidate caller = closest retained frame with declared archive class evidence; ambiguity retained, not exclusive time or proof of injection ownership.",
      "Role identifies server/render/profiler or other; arbitrary thread names omitted. Stack depth and rows bounded; missing candidate is not vanilla proof."));
  return result;
 }
}
