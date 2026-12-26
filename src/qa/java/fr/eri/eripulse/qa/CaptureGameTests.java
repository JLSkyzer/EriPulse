package fr.eri.eripulse.qa;
import com.google.gson.JsonParser;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.fml.loading.FMLPaths;
import java.nio.file.*;
import java.util.*;
@GameTestHolder("eripulse")
@PrefixGameTestTemplate(false)
public final class CaptureGameTests {
 @GameTest(template="test/empty", timeoutTicks=250)
 public static void capturesServerEventsThroughRealCommands(GameTestHelper h) throws Exception {
  var d=h.getLevel().getServer().getCommands().getDispatcher();
  var op=h.getLevel().getServer().createCommandSourceStack().withPermission(2).withSuppressedOutput();
  var low=op.withPermission(0);
  try { d.execute("eripulse start 10",low); h.fail("Non-admin started capture"); return; } catch(com.mojang.brigadier.exceptions.CommandSyntaxException expected) {}
  Path dir=FMLPaths.GAMEDIR.get().resolve("eripulse-reports");
  Set<Path> before=reports(dir);
  if(d.execute("eripulse start 10",op)!=1){h.fail("Start rejected");return;}
  h.runAfterDelay(45,()->{try {d.execute("eripulse stop",op);poll(h,dir,before,0);}catch(Exception x){h.fail(x.toString());}});
 }
 private static Set<Path> reports(Path dir) throws Exception {
  if(!Files.isDirectory(dir))return Set.of();
  try(var stream=Files.list(dir)){return new HashSet<>(stream.filter(x->x.getFileName().toString().startsWith("eripulse-server-")&&x.getFileName().toString().endsWith(".json")).toList());}
 }
 private static void poll(GameTestHelper h,Path dir,Set<Path> before,int attempts) throws Exception {
  var added=new HashSet<>(reports(dir)); added.removeAll(before);
  if(added.isEmpty()&&attempts<18){h.runAfterDelay(10,()->{try{poll(h,dir,before,attempts+1);}catch(Exception ex){h.fail(ex.toString());}});return;}
  if(added.size()!=1){h.fail("Expected one report, found "+added.size());return;}
  var root=JsonParser.parseString(Files.readString(added.iterator().next())).getAsJsonObject();
  if(!root.get("side").getAsString().equals("SERVER")){h.fail("Wrong side");return;}
  long ticks=0;boolean main=false;
  for(var sample:root.getAsJsonArray("samples")){
    var s=sample.getAsJsonObject();ticks+=s.getAsJsonObject("tickWork").get("count").getAsLong();
    for(var thread:s.getAsJsonArray("threads")) if(thread.getAsJsonObject().get("role").getAsString().equals("SERVER_MAIN"))main=true;
  }
  if(ticks<20||!main){h.fail("Missing native ticks/server thread: "+ticks+" "+main);return;}
  fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_SERVER_CAPTURE ticks={} mainThread={} samples={}",ticks,main,root.getAsJsonArray("samples").size());h.succeed();
 }
}