package fr.eri.eripulse.core;
import com.google.gson.JsonParser;
import java.nio.file.Files;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;
class PulseCaptureTest {
 @TempDir Path temp;
 @Test void exportsActualCountersAndExplicitCoverage() throws Exception {
  var c=new PulseCapture("SERVER",temp,10,msg->{});
  c.addTick(51_000_000L); c.addTick(5_000_000L); c.close(); c.close();
  for(int i=0;i<200&&!c.finished();i++) Thread.sleep(25);
  assertTrue(c.finished()); assertNotNull(c.result()); assertFalse(c.active());
  var root=JsonParser.parseString(Files.readString(c.result())).getAsJsonObject();
  assertEquals(1,root.get("schemaVersion").getAsInt());
  var quality=root.getAsJsonObject("reliability");assertNotNull(quality);
  assertEquals(1,quality.get("schema").getAsInt());
  assertEquals(root.get("sampleCount").getAsLong()+root.get("sampleRowsDroppedForByteBudget").getAsLong(),quality.get("sampleWindows").getAsLong());
  assertTrue(quality.get("memoryWindows").getAsLong()<=quality.get("sampleWindows").getAsLong());
  assertEquals("HEURISTIC_QUALITY_FLAGS_NOT_CAUSAL_ATTRIBUTION",quality.get("scope").getAsString());
  assertNotEquals("NO_CONFIGURED_WARNING_OBSERVED",quality.get("status").getAsString(),"single/short sample cannot certify CPU conditions");
  assertEquals("NOT_ENABLED",root.getAsJsonObject("coverage").get("gpu").getAsString());
  var row=root.getAsJsonArray("samples").get(0).getAsJsonObject();
  assertEquals(2,row.getAsJsonObject("tickWork").get("count").getAsInt());
  assertEquals(51,row.getAsJsonObject("tickWork").get("maxMs").getAsDouble());
  assertTrue(row.get("heapUsedBytes").getAsLong()>0); assertTrue(row.getAsJsonArray("threads").size()>0);
  var stages=row.getAsJsonObject("collectorStagesMs");for(String name:java.util.List.of("osMxBean","processCounter","physicalMemory","gcAndIds","threadInfo","threadCounters","threadRows")) assertTrue(stages.get(name).getAsDouble()>=0);
  var costs=root.getAsJsonObject("samplerCosts");assertTrue(costs.get("encodeWallNsTotal").getAsLong()>=0);assertTrue(costs.get("writeWallNsTotal").getAsLong()>=0);
  assertEquals("PROCESS_CPU_NS_DELTA_DIVIDED_BY_WALL_AND_AVAILABLE_PROCESSORS",row.getAsJsonObject("system").get("processCpuFractionSource").getAsString());
  assertTrue(row.getAsJsonObject("system").get("processCpuFraction").isJsonNull());
  try(var paths=Files.list(temp)){assertEquals(1,paths.count());}
 }
 @Test void cpuFractionRejectsUnknownAndChangedCapacity(){
  assertEquals(.25,PulseCapture.processFraction(200,100,200,100,4,4));
  assertNull(PulseCapture.processFraction(1,2,200,100,4,4));
  assertNull(PulseCapture.processFraction(200,100,200,100,4,8));
  assertNull(PulseCapture.processFraction(200,100,100,100,4,4));
  assertNull(PulseCapture.processFraction(1000,100,200,100,4,4));
  assertEquals(.5,PulseCapture.systemFraction(java.util.Map.of("cpuOmitted",0,"logicalCpuBusyFractions",java.util.List.of(.25,.75))));
  assertNull(PulseCapture.systemFraction(java.util.Map.of("cpuOmitted",1,"logicalCpuBusyFractions",java.util.List.of(.5))));
  assertNull(PulseCapture.systemFraction(java.util.Map.of("cpuOmitted",0,"logicalCpuBusyFractions",java.util.Arrays.asList(.5,null))));
 }
 @Test void rejectsBadDuration(){ assertThrows(IllegalArgumentException.class,()->new PulseCapture("CLIENT",temp,9,msg->{})); }
}