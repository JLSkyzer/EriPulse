package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class JfrStackEvidenceTest {
 private static JfrStackEvidence.Frame frame(String n,String status,String... mods){return new JfrStackEvidence.Frame(n,new ModOriginIndex.Origin(status,List.of(mods)));}
 @SuppressWarnings("unchecked") private static List<Map<String,Object>> rows(Map<String,Object> r,String k){return (List<Map<String,Object>>)r.get(k);}
 @SuppressWarnings("unchecked") private static long count(Map<String,Object> r){return ((Number)((Map<String,Object>)r.get("metrics")).get("count")).longValue();}
 @Test void recursiveInclusiveDeduplicatedAndAmbiguousCallerNotHidden(){
  var e=new JfrStackEvidence(10,10,10,16);var j=frame("java.Thread#sleep:1","JVM_CLASS");
  var a=frame("a.Parent#run:3","AMBIGUOUS_ARCHIVE_CLASS","a","b");var b=frame("b.Mod#tick:4","DECLARED_ARCHIVE_CLASS","b");
  e.observe("jdk.ThreadSleep","SERVER_MAIN",List.of(j,a,a,b),10,5,0);
  e.observe("jdk.ThreadSleep","PROFILER",List.of(j),12,2,0);
  var r=e.report();var callers=rows(r,"candidateCallerHotspots");
  assertEquals(1,callers.size());assertEquals("a.Parent#run:3",callers.get(0).get("frame"));assertEquals("SERVER_MAIN",callers.get(0).get("role"));assertEquals(1L,count(callers.get(0)));
  assertEquals(1L,count(rows(r,"inclusiveHotspots").stream().filter(x->x.get("frame").equals("a.Parent#run:3")).findFirst().orElseThrow()));
  assertEquals(2,rows(r,"sampledCallStacks").size());assertEquals(1L,r.get("eventsWithoutCandidate"));
 }
 @Test void limitsAndMissingStacksExplicit(){
  var e=new JfrStackEvidence(1,1,1,2);var a=frame("a.A#r:1","DECLARED_ARCHIVE_CLASS","a");var b=frame("b.B#r:1","DECLARED_ARCHIVE_CLASS","b");
  e.observe("jdk.ExecutionSample","OTHER",List.of(a,b,b),1,0,0);e.observe("jdk.ExecutionSample","OTHER",List.of(b),2,0,0);e.observe("jdk.ExecutionSample","OTHER",List.of(),3,0,0);
  var r=e.report();assertEquals(1L,r.get("truncatedFrames"));assertEquals(2L,r.get("droppedInclusiveObservations"));assertEquals(1L,r.get("droppedCallerEvents"));assertEquals(1L,r.get("droppedStackEvents"));assertEquals(1L,r.get("eventsWithoutStack"));
 }
}
