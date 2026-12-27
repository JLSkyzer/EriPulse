package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class DimensionTimingTest {
 @Test void boundedSeparateAndDrain(){
  var x=new DimensionTiming();x.add("minecraft:overworld",50_000_000);x.add("minecraft:overworld",5_000_000);x.add("minecraft:the_nether",10_000_000);x.unmatched();
  var a=x.drain();assertEquals(1,a.rejectedEntries());assertEquals(2,a.dimensions().size());assertEquals(2,a.dimensions().get(0).timing().count());assertEquals(50,a.dimensions().get(0).timing().maxMs());assertEquals(10,a.dimensions().get(1).timing().maxMs());assertEquals(0,x.drain().dimensions().size());
  for(int i=0;i<32;i++)x.add("new:"+i,1);var b=x.drain();assertEquals(30,b.dimensions().size());assertEquals(2,b.rejectedEntries());assertEquals(0,x.drain().rejectedEntries());
 }
}
