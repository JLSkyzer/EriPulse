package fr.eri.eripulse.core;
import java.util.*;

/** Exact observed event windows, correlated to existing targeted wall stack samples at export.
 * Nothing samples a stack on the hot event path. */
final class WorstEventEvidence {
 private static final int CAP=16;
 private record Window(long start,long end){long duration(){return end-start;}}
 private final long origin;private final String kind;
 private final PriorityQueue<Window> top=new PriorityQueue<>(Comparator.<Window>comparingLong(Window::duration).thenComparingLong(Window::start));
 private long observations;
 WorstEventEvidence(long origin,String kind){this.origin=origin;this.kind=kind;}
 synchronized void observe(long start,long end){
  if(start<origin||end<start)return;observations++;
  if(top.size()>=CAP&&end-start<=top.peek().duration())return;
  if(top.size()>=CAP)top.remove();top.add(new Window(start,end));
 }
 synchronized Map<String,Object> report(Map<String,Object> main){return report(main,MojangMethodNames.load());}
 synchronized Map<String,Object> report(Map<String,Object> main,MojangMethodNames names){
  List<?> sr=main!=null&&main.get("rows") instanceof List<?> a?a:List.of();
  List<?> stacks=main!=null&&main.get("stacksLeafFirst") instanceof List<?> a?a:List.of();
  var ordered=top.stream().sorted(Comparator.<Window>comparingLong(Window::duration).reversed().thenComparingLong(Window::start)).toList();
  var out=new ArrayList<Map<String,Object>>();
  for(Window w:ordered){double start=(w.start-origin)/1e6,end=(w.end-origin)/1e6;double best=Double.POSITIVE_INFINITY;int ix=-1,stack=-1;List<?> bestRow=null;
   for(int i=0;i<sr.size();i++){if(!(sr.get(i) instanceof List<?> row)||row.size()!=5||!(row.get(0) instanceof Number a)||!(row.get(1) instanceof Number b)||!(row.get(4) instanceof Number id))continue;int sid=id.intValue();if(sid<0||sid>=stacks.size()||!(stacks.get(sid) instanceof List<?> frames)||frames.isEmpty())continue;double lo=a.doubleValue(),hi=b.doubleValue();if(!Double.isFinite(lo)||!Double.isFinite(hi)||hi<lo)continue;double distance=Math.max(0,Math.max(start-hi,lo-end));if(distance<best){best=distance;ix=i;stack=sid;bestRow=row;if(best==0)break;}}
   Map<String,Object> r=new LinkedHashMap<>();r.put("startMs",start);r.put("endMs",end);r.put("durationNs",w.duration());
   if(ix>=0&&best<=100){r.put("stackStatus",best==0?"OBSERVATION_OVERLAPS_EVENT":"NEARBY_OBSERVATION_WITHIN_100MS");r.put("distanceMs",best);r.put("sampleRow",ix);r.put("stackId",stack);r.put("sampleStartedAtMs",bestRow.get(0));r.put("sampleFinishedAtMs",bestRow.get(1));r.put("sampleState",bestRow.get(3));r.put("stackLeafFirst",stacks.get(stack));List<?> raw=(List<?>)stacks.get(stack);r.put("stackDisplayLeafFirst",raw.stream().map(f->displayFrame(String.valueOf(f),names)).toList());}
   else{r.put("stackStatus",main==null?"DEEP_NOT_REQUESTED":"NO_RETAINED_STACK_WITHIN_100MS");r.put("stackLeafFirst",List.of());r.put("stackDisplayLeafFirst",List.of());}
   out.add(r);
  }
  return Map.of("scope","OBSERVED_WINDOWS_AND_WALL_STACK_NEIGHBOR_NOT_CAUSAL","kind",kind,"observations",observations,"retained",out.size(),"limit",CAP,"rows",out,"note","Frame start intervals and Forge tick event brackets are observed wall time, not exclusive code CPU time. A stack is a nearby wall observation, even if it overlaps; it is not proof of cause.");
 }
 static String displayFrame(String frame,MojangMethodNames names){int hash=frame.indexOf('#'),colon=frame.lastIndexOf(':');if(hash<=0||colon<=hash+1)return frame;var d=names.display(frame.substring(0,hash),frame.substring(hash+1,colon));return frame.substring(0,hash+1)+d.name()+frame.substring(colon);}
}