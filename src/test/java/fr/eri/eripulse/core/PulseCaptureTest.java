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
  assertEquals("NOT_ENABLED",root.getAsJsonObject("coverage").get("gpu").getAsString());
  var row=root.getAsJsonArray("samples").get(0).getAsJsonObject();
  assertEquals(2,row.getAsJsonObject("tickWork").get("count").getAsInt());
  assertEquals(51,row.getAsJsonObject("tickWork").get("maxMs").getAsDouble());
  assertTrue(row.get("heapUsedBytes").getAsLong()>0); assertTrue(row.getAsJsonArray("threads").size()>0);
  try(var paths=Files.list(temp)){assertEquals(1,paths.count());}
 }
 @Test void rejectsBadDuration(){ assertThrows(IllegalArgumentException.class,()->new PulseCapture("CLIENT",temp,9,msg->{})); }
}