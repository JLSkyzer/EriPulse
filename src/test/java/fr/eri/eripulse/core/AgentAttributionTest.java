package fr.eri.eripulse.core;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
final class AgentAttributionTest {
 @org.junit.jupiter.api.Test void sourceClassAndQuality(@org.junit.jupiter.api.io.TempDir Path tmp) throws Exception {
  Path zip=tmp.resolve("fixture.jar");
  try(var z=new ZipOutputStream(Files.newOutputStream(zip))){for(String cls:List.of("fixture/Mixin.class","fixture/Listener.class")){z.putNextEntry(new ZipEntry(cls));z.write(1);z.closeEntry();}}
  var a=new LinkedHashMap<String,Object>();a.put("status","CAPTURED_AGENT_THREAD_BOUND_CALLBACKS");
  a.put("rows",List.of(Map.of("kind","MIXIN_CALLBACK","callback","fixture.Mixin | net.minecraft.Target#handler$x()V","timing",Map.of("count",1)),Map.of("kind","EVENT_LISTENER","callback","FORGE_LISTENER | event.Type | DECLARED_CLASS_METHOD:fixture.Listener#call","timing",Map.of("count",1)),Map.of("kind","EVENT_LISTENER","callback","FORGE_LISTENER | event.Type | UNRESOLVED_ASM_WRAPPER","timing",Map.of("count",1))));
  try(var idx=ModOriginIndex.scan(List.of(new ModOriginIndex.Archive(zip,List.of("fixturemod"))))){
   AgentCaptureBridge.attribute(a,idx);var rows=(List<?>)a.get("rows");org.junit.jupiter.api.Assertions.assertEquals(new ModOriginIndex.Origin("DECLARED_ARCHIVE_CLASS",List.of("fixturemod")),((Map<?,?>)rows.get(0)).get("origin"));
   org.junit.jupiter.api.Assertions.assertEquals("fixture.Listener",((Map<?,?>)rows.get(1)).get("sourceClass"));
   org.junit.jupiter.api.Assertions.assertNull(((Map<?,?>)rows.get(2)).get("sourceClass"));
   org.junit.jupiter.api.Assertions.assertEquals(2,idx.coverage().get("uniqueClassQueries"));
  }
  var flags=(List<?>)new CaptureReliability().report(0,100,0,Map.of("status","CAPTURED"),Map.of("status","CAPTURED_TARGETED_WALL_STACKS"),true,Map.of("status","CAPTURED_AGENT_THREAD_BOUND_CALLBACKS","coverage",Map.of("transformFailures",1),"totals",Map.of("omittedType",Map.of("count",4)))).get("warnings");
  org.junit.jupiter.api.Assertions.assertTrue(flags.containsAll(List.of("AGENT_INSTRUMENTATION_PARTIAL","AGENT_CALLBACK_BUDGET_REACHED")));
  org.junit.jupiter.api.Assertions.assertFalse(((List<?>)new CaptureReliability().report(0,100,0,Map.of("status","CAPTURED"),Map.of("status","CAPTURED_TARGETED_WALL_STACKS"),true,Map.of("status","NOT_ENABLED_NO_LAUNCH_AGENT")).get("warnings")).contains("AGENT_INSTRUMENTATION_PARTIAL"));
 }
}
