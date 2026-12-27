package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
class JfrEvidenceBudgetTest {
 @Test void floodOfWaitsDoesNotStarveOtherTypesOrLateSeconds(){
  var b=new JfrEvidenceBudget();
  for(int i=0;i<300000;i++)assertEquals(i<16,b.accept("jdk.ThreadSleep",1000));
  assertEquals(299984,b.dropped());
  assertTrue(b.accept("jdk.ExecutionSample",1000));assertTrue(b.accept("jdk.ObjectAllocationSample",1000));
  assertTrue(b.accept("jdk.ExecutionSample",179999));assertTrue(b.accept("jdk.ThreadSleep",179999));
  assertEquals(299984L,((Map<?,?>)b.report().get("omittedByType")).get("jdk.ThreadSleep"));
  assertEquals(2L,((Map<?,?>)b.report().get("acceptedByType")).get("jdk.ExecutionSample"));
 }
}
