package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class LatencyWindowTest {
 @Test void exactPercentilesAndDrain() {
  var w=new LatencyWindow(5); for(long x:new long[]{10,1,30,20,5}) w.add(x*1_000_000);
  var s=w.drain(); assertEquals(5,s.count()); assertEquals(10,s.p50Ms()); assertEquals(30,s.p95Ms()); assertEquals(13.2,s.meanMs(),1e-9);
  assertNull(w.drain().p99Ms());
 }
 @Test void capIsExplicit() { var w=new LatencyWindow(2); w.add(1); w.add(2); w.add(3); w.add(-1); var s=w.drain(); assertEquals(2,s.count()); assertEquals(1,s.dropped()); }
}
