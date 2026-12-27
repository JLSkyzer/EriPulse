package fr.eri.eripulse.core;
import jdk.jfr.FlightRecorder;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class DeepRecordingTest {
 @TempDir Path temp;
 @Test void actualJfrWithKnownSleepAndRawCleanup()throws Exception{
  assertTrue(FlightRecorder.isAvailable());
  Path raw=temp.resolve("owned.jfr");
  Map<String,Object> report;
  try(var r=new DeepRecording(Instant.now(),10,ModOriginIndex.scan(List.of()))){
   Thread.sleep(80);report=r.finish(raw);
  }
  assertFalse(Files.exists(raw));assertEquals("CAPTURED",report.get("status"));
  assertTrue(((Number)report.get("eventCount")).longValue()>0);
  assertTrue(report.get("totals").toString().contains("jdk.ThreadSleep"),report.toString());
  assertTrue(report.get("durationEvents").toString().contains("actualJfrWithKnownSleepAndRawCleanup"));
  var evidence=(Map<?,?>)report.get("stackEvidence");assertEquals("CAPTURED_BOUNDED_STACK_EVIDENCE",evidence.get("status"));assertEquals(((Number)report.get("eventCount")).longValue(),((Number)evidence.get("eventStacksObserved")).longValue()+((Number)evidence.get("eventsWithoutStack")).longValue()+((Number)((Map<?,?>)report.get("stackEvidenceBudget")).get("omittedEvents")).longValue());assertTrue(evidence.get("inclusiveHotspots").toString().contains("actualJfrWithKnownSleepAndRawCleanup"));assertTrue(evidence.get("sampledCallStacks").toString().contains("actualJfrWithKnownSleepAndRawCleanup"));
  var tree=(Map<?,?>)report.get("callTree");assertEquals(report.get("eventCount"),tree.get("eventCount"));assertTrue(tree.get("frames").toString().contains("actualJfrWithKnownSleepAndRawCleanup"));
  assertFalse(report.toString().contains(temp.toString()));
 }
 @Test void refusesExistingRawFileWithoutTouchingIt()throws Exception{
  Path raw=temp.resolve("owned.jfr");Files.writeString(raw,"sentinel");
  try(var r=new DeepRecording(Instant.now(),10,ModOriginIndex.scan(List.of()))){assertThrows(java.io.IOException.class,()->r.finish(raw));}
  assertEquals("sentinel",Files.readString(raw));
 }
}
