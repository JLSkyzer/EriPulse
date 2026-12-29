package fr.eri.eripulse.core;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class OriginRankingTest {
 private static Map<String,Object> f(String status,String... ids){return Map.of("origin",new ModOriginIndex.Origin(status,List.of(ids)));}
 private static long[] n(int parent,int frame,long incl,long self,long omit){return new long[]{parent,frame,incl,self,omit,incl*7,self*7,omit*7,incl*13,self*13,omit*13};}
 @SuppressWarnings("unchecked") @Test void recursionReentryAmbiguousAndOmissionsConserve(){
  var result=OriginRanking.group(List.of(n(-1,-1,5,0,1),n(0,0,4,0,0),n(1,1,4,1,0),n(2,0,3,1,0),n(3,2,2,1,1)),List.of(f("UNIQUE","a"),f("UNIQUE","b"),f("AMBIGUOUS","c","a")));
  var rows=(List<Map<String,Object>>)result.get("rows");assertEquals(3,rows.size());var a=rows.stream().filter(r->r.get("modIds").equals(List.of("a"))).findFirst().orElseThrow();assertEquals(4L,a.get("inclusiveCount"));assertEquals(1L,a.get("selfCount"));assertEquals(28L,a.get("inclusiveDurationNs"));assertEquals(52L,a.get("inclusiveWeightBytes"));assertEquals(2L,result.get("unattributedOmittedCount"));assertEquals(3L,rows.stream().mapToLong(r->(long)r.get("selfCount")).sum());assertTrue(rows.stream().anyMatch(r->r.get("modIds").equals(List.of("a","c"))));
 }
}