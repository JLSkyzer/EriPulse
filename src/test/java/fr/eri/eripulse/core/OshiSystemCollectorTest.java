package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import oshi.hardware.CentralProcessor;
import static org.junit.jupiter.api.Assertions.*;
class OshiSystemCollectorTest {
 @Test void perCoreDeltasRejectFirstResetAndZero(){
  int n=CentralProcessor.TickType.values().length;
  long[] a=new long[n],b=new long[n];
  assertNull(OshiSystemCollector.fraction(null,b));
  assertNull(OshiSystemCollector.fraction(a,b));
  b[CentralProcessor.TickType.USER.getIndex()]=75;b[CentralProcessor.TickType.IDLE.getIndex()]=25;
  assertEquals(.75,OshiSystemCollector.fraction(a,b),.0001);
  assertNull(OshiSystemCollector.fraction(b,a));
  assertEquals(5L,OshiSystemCollector.delta(12,7).longValue());assertNull(OshiSystemCollector.delta(7,12));
 }
 @Test void currentProcessActualNoPath(){
  var report=new OshiSystemCollector().sample();
  assertEquals("OSHI_6_2_2_LOCAL",report.get("provider"));assertNotNull(report.get("coverage"));
  // Provider availability varies; require explicit observed status, not invented nonzero data.
  assertTrue(report.get("coverage").toString().contains("ownProcess"));
  assertFalse(report.toString().contains(System.getProperty("user.home")));
  if(System.getProperty("os.name", "").startsWith("Windows")) {
   assertTrue(report.get("coverage").toString().contains("WIN32_CURRENT_PROCESS_NATIVE"));
   assertTrue(report.get("ownProcess") instanceof java.util.Map);
   assertEquals("WIN32_CURRENT_PROCESS_NATIVE", ((java.util.Map<?,?>)report.get("ownProcess")).get("source"));
  }
 }
}
