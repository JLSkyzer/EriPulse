package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class JfrCallTreeTest {
 private static JfrCallTree.FrameKey f(String name){return new JfrCallTree.FrameKey("java.test",name,"()V");}
 @SuppressWarnings("unchecked") private static List<Map<String,Object>> groups(Map<String,Object> r){return (List<Map<String,Object>>)r.get("groups");}
 @SuppressWarnings("unchecked") private static List<long[]> rows(Map<String,Object> g){return (List<long[]>)g.get("rows");}
 private static void conserved(Map<String,Object> r){for(var g:groups(r)){var rows=rows(g);for(int i=0;i<rows.size();i++){long[] n=rows.get(i);for(int off:new int[]{2,5,8}){long sum=n[off+1]+n[off+2];for(var c:rows)if(c[0]==i)sum+=c[off];assertEquals(n[off],sum,"node="+i+" column="+off);}}}}
 private static Map<String,Object> report(JfrCallTree t){try(var o=ModOriginIndex.scan(List.of())){return t.report(o);}}
 @Test void prefixBranchesRecursionAndAllThreeMetricConservation(){var t=new JfrCallTree();String e="jdk.ExecutionSample",r="SERVER_MAIN";t.observeFrames(e,r,List.of(f("leafA"),f("common"),f("root")),false,0,0);t.observeFrames(e,r,List.of(f("leafB"),f("common"),f("root")),false,7,9);t.observeFrames(e,r,List.of(f("common"),f("common"),f("root")),false,4,12);var x=report(t);assertEquals(3L,x.get("eventCount"));assertEquals(6,rows(groups(x).get(0)).size());conserved(x);assertEquals("CAPTURED_RETAINED_CALL_TREE",x.get("status"));}
 @Test void noArtificialSixteenFrameLimitAndTruncatedAncestorMarked(){var t=new JfrCallTree();var longStack=new ArrayList<JfrCallTree.FrameKey>();for(int i=0;i<70;i++)longStack.add(f("m"+i));t.observeFrames("jdk.ExecutionSample","RENDER_MAIN",longStack,true,0,0);var x=report(t);assertEquals(72,rows(groups(x).get(0)).size());assertEquals(1L,x.get("sourceTruncatedEvents"));assertTrue(x.get("frames").toString().contains("JFR omitted ancestors"));conserved(x);}
 @Test void waitFloodCannotEvictCpuOrAllocationAndMissingExplicit(){var t=new JfrCallTree(4);for(int i=0;i<300000;i++)t.observeFrames("jdk.ThreadPark","OTHER",List.of(f("wait"+(i%32)),f("root")),false,20_000_000,0);t.observeFrames("jdk.ExecutionSample","SERVER_MAIN",List.of(f("lateCpu")),false,0,0);t.observeFrames("jdk.ObjectAllocationSample","SERVER_MAIN",List.of(f("allocation")),false,0,4096);t.observeFrames("jdk.ThreadPark","OTHER",List.of(),false,5,0);var x=report(t);assertEquals(300003L,x.get("eventCount"));assertEquals(1L,x.get("missingStackEvents"));assertTrue((long)x.get("nodeBudgetOmittedEvents")>0);assertEquals(1L,rows(groups(x).get(1)).get(0)[2]);assertEquals(4096,rows(groups(x).get(2)).get(0)[8]);conserved(x);}
}
