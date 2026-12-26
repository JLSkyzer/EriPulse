package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class GpuQueryRingTest {
 static final class Fake implements GpuQueryRing.Backend{
  int next=1,del=0,resultCalls=0;boolean ready=false;long clock=100;
  Map<Integer,Long> values=new HashMap<>();
  public int create(){return next++;}
  public void timestamp(int q){values.put(q,clock);clock+=10;}
  public boolean available(int q){return ready;}
  public long resultNs(int q){assertTrue(ready,"pending query read");resultCalls++;return values.get(q);}
  public void delete(int q){del++;}
 }
 @Test void boundedWithoutBlockingAndReused(){
  var f=new Fake();var got=new ArrayList<Long>();try(var ring=new GpuQueryRing(f,2)){
   ring.begin(got::add);ring.end();ring.begin(got::add);ring.end();ring.begin(got::add);ring.end();
   assertEquals(2,ring.counters().issued());assertEquals(1,ring.counters().missedBusy());assertEquals(0,f.resultCalls);
   f.ready=true;ring.poll(got::add);assertEquals(List.of(10L,10L),got);assertEquals(0,ring.counters().pending());
   f.ready=false;ring.begin(got::add);ring.end();assertEquals(3,ring.counters().issued());
  }assertEquals(4,f.del);
 }
 @Test void contextLossDoesNotDeleteObjectsInNewContext(){
  var f=new Fake();var ring=new GpuQueryRing(f,2);ring.begin(n->{});ring.end();ring.abandonContext();ring.close();
  assertEquals(0,f.del);assertEquals(1,ring.counters().discardedOnClose());assertEquals(0,f.resultCalls);
 }
}
