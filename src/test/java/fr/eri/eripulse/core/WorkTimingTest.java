package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class WorkTimingTest{
 @Test void conservesBothClassAndPositionAndRetainsWorstBeyondCardinality(){
  var w=new WorkTiming();var k=WorkTiming.Kind.ENTITY_TICK;
  for(int i=0;i<5000;i++)w.add(k,"test:entity"+i,new WorkTiming.Position("minecraft:overworld",i,64,0),i+1,1);
  w.add(k,"test:entity1",null,90,2);
  var x=w.snapshot().kinds().get(0);
  assertEquals(5001,x.total().count());assertEquals(5000L*5001/2+90,x.total().wallNs());
  assertEquals(x.total().wallNs(),x.types().stream().mapToLong(t->t.timing().wallNs()).sum()+x.omittedType().wallNs());
  assertEquals(x.total().wallNs(),x.positions().stream().mapToLong(t->t.timing().wallNs()).sum()+x.noPosition().wallNs()+x.omittedPosition().wallNs());
  assertEquals(2048,x.types().size());assertEquals(4096,x.positions().size());assertEquals(5000,x.topIndividualCalls().get(0).wallNs());assertEquals(4999,x.topIndividualCalls().get(0).position().x());assertEquals(100,x.topIndividualCalls().size());
 }
 @Test void isolatesKindsAndSealsAtEnd(){
  var w=new WorkTiming();w.add(WorkTiming.Kind.ENTITY_TICK,"t:e",null,10,1);w.add(WorkTiming.Kind.BLOCK_ENTITY_TICK,"t:b",null,15,1);w.add(null,"bad",null,2,1);w.unmatched();w.seal();w.add(WorkTiming.Kind.ENTITY_TICK,"t:e",null,99,2);w.unmatched();
  var s=w.snapshot();assertEquals(2,s.kinds().size());assertEquals(1,s.invalid());assertEquals(1,s.unmatched());assertEquals(10,s.kinds().get(0).total().wallNs());assertEquals(15,s.kinds().get(1).total().wallNs());
 }
}
