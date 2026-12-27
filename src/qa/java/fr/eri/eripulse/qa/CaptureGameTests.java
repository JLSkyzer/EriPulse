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
 @GameTest(template="test/empty", timeoutTicks=1000)
 public static void capturesServerEventsThroughRealCommands(GameTestHelper h) throws Exception {capture(h,false); }
 @GameTest(template="test/empty",batch="deep",timeoutTicks=1000)
 public static void capturesDeepJfrThroughRealCommand(GameTestHelper h) throws Exception {capture(h,true); }
 private static void capture(GameTestHelper h,boolean deep) throws Exception {
  var d=h.getLevel().getServer().getCommands().getDispatcher();
  var op=h.getLevel().getServer().createCommandSourceStack().withPermission(2).withSuppressedOutput();
  var low=op.withPermission(0);
  try { d.execute("eripulse start 10",low); h.fail("Non-admin started capture"); return; } catch(com.mojang.brigadier.exceptions.CommandSyntaxException expected) {}
  Path dir=FMLPaths.GAMEDIR.get().resolve("eripulse-reports");
  Set<Path> before=reports(dir);
  if(d.execute(deep?"eripulse deep 20":"eripulse start 10",op)!=1){h.fail("Start rejected");return;}
  if(deep) h.runAfterDelay(100,()->{try{Thread.sleep(80);}catch(InterruptedException e){Thread.currentThread().interrupt();h.fail("QA sleep interrupted");}});
  h.runAfterDelay(deep?145:45,()->{try {d.execute("eripulse stop",op);poll(h,dir,before,0,deep);}catch(Exception x){h.fail(x.toString());}});
 }
 private static Set<Path> reports(Path dir) throws Exception {
  if(!Files.isDirectory(dir))return Set.of();
  try(var stream=Files.list(dir)){return new HashSet<>(stream.filter(x->x.getFileName().toString().startsWith("eripulse-server-")&&x.getFileName().toString().endsWith(".json")).toList());}
 }
 private static void poll(GameTestHelper h,Path dir,Set<Path> before,int attempts,boolean deep) throws Exception {
  var added=new HashSet<>(reports(dir)); added.removeAll(before);
  if(added.isEmpty()&&attempts<70){h.runAfterDelay(10,()->{try{poll(h,dir,before,attempts+1,deep);}catch(Exception ex){h.fail(ex.toString());}});return;}
  if(added.size()!=1){h.fail("Expected one report, found "+added.size());return;}
  var root=JsonParser.parseString(Files.readString(added.iterator().next())).getAsJsonObject();
  if(!root.get("side").getAsString().equals("SERVER")){h.fail("Wrong side");return;}
  long ticks=0;boolean main=false,world=false,system=false;
  Map<String,Long> dimensionCounts=new TreeMap<>();long dimensionRejected=0,dimensionDropped=0;
  for(var sample:root.getAsJsonArray("samples")){
    var s=sample.getAsJsonObject();ticks+=s.getAsJsonObject("tickWork").get("count").getAsLong();
    var dw=s.getAsJsonObject("dimensionTickEventWork");
    if(dw==null||dw.get("dimensionLimit").getAsInt()!=32){h.fail("Missing dimension timing coverage");return;}
    dimensionRejected+=dw.get("rejectedEntries").getAsLong();
    for(var item:dw.getAsJsonArray("dimensions")){
     var dim=item.getAsJsonObject();var timing=dim.getAsJsonObject("timing");String id=dim.get("dimension").getAsString();long count=timing.get("count").getAsLong();
     dimensionDropped+=timing.get("dropped").getAsLong();
     if(count<=0||timing.get("maxMs").isJsonNull()||timing.get("maxMs").getAsDouble()<0){h.fail("Invalid dimension timing: "+id);return;}
     dimensionCounts.merge(id,count,Long::sum);
    }
    if(s.has("world")&&!s.get("world").isJsonNull()&&s.getAsJsonObject("world").get("dimensionsObserved").getAsInt()>0)world=true;
    if(s.has("extendedSystem")&&s.getAsJsonObject("extendedSystem").has("status"))system=true;
    for(var thread:s.getAsJsonArray("threads")) if(thread.getAsJsonObject().get("role").getAsString().equals("SERVER_MAIN"))main=true;
  }
  if(!"FORGE_LEVEL_EVENT_WINDOW_BOUNDED".equals(root.getAsJsonObject("coverage").get("dimensionTickEventWork").getAsString())||dimensionCounts.getOrDefault("minecraft:overworld",0L)<20||dimensionCounts.getOrDefault("minecraft:the_nether",0L)<20||dimensionCounts.getOrDefault("minecraft:the_end",0L)<20||dimensionDropped!=0){h.fail("Missing real per-dimension windows: "+dimensionCounts+" rejected="+dimensionRejected+" dropped="+dimensionDropped);return;}
  fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_DIMENSION_TIMING dimensions={} rejected={} dropped={}",dimensionCounts,dimensionRejected,dimensionDropped);
  if(!world||!system){h.fail("Missing world/system coverage: "+world+" "+system);return;}
  fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_WORLD_SYSTEM_CAPTURE world={} system={}",world,system);
  if(ticks<20||!main){h.fail("Missing native ticks/server thread: "+ticks+" "+main);return;}
  if(deep){var jfr=root.getAsJsonObject("deep");if(jfr==null||!jfr.get("status").getAsString().equals("CAPTURED")||jfr.get("eventCount").getAsLong()<=0||!jfr.get("totals").toString().contains("jdk.ThreadSleep")){h.fail("JFR did not capture required sleep event; status="+(jfr==null?"missing":jfr.get("status")));return;}var ev=jfr.getAsJsonObject("stackEvidence");if(ev==null||!ev.get("status").getAsString().equals("CAPTURED_BOUNDED_STACK_EVIDENCE")||jfr.getAsJsonObject("stackEvidenceBudget")==null||ev.get("eventStacksObserved").getAsLong()+ev.get("eventsWithoutStack").getAsLong()+jfr.getAsJsonObject("stackEvidenceBudget").get("omittedEvents").getAsLong()!=jfr.get("eventCount").getAsLong()||!ev.get("inclusiveHotspots").toString().contains("CaptureGameTests")||!ev.get("sampledCallStacks").toString().contains("SERVER_MAIN")){h.fail("Missing native inclusive stack evidence");return;}fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_STACK_EVIDENCE stacks={} inclusive={} callers={}",ev.get("eventStacksObserved"),ev.getAsJsonArray("inclusiveHotspots").size(),ev.getAsJsonArray("candidateCallerHotspots").size());var tree=jfr.getAsJsonObject("callTree");if(tree==null||tree.get("eventCount").getAsLong()!=jfr.get("eventCount").getAsLong()||!tree.get("frames").toString().contains("CaptureGameTests")){h.fail("Missing native full call tree");return;}
long rootTotal=0;boolean serverSleep=false;for(var groupRow:tree.getAsJsonArray("groups")){var group=groupRow.getAsJsonObject();var rows=group.getAsJsonArray("rows");rootTotal+=rows.get(0).getAsJsonArray().get(2).getAsLong();serverSleep|=group.get("role").getAsString().equals("SERVER_MAIN")&&group.get("type").getAsString().equals("jdk.ThreadSleep");long[][] sums=new long[rows.size()][3];for(int i=1;i<rows.size();i++){var n=rows.get(i).getAsJsonArray();int parent=n.get(0).getAsInt();if(parent<0||parent>=i){h.fail("Incorrect call tree parent");return;}for(int k=0;k<3;k++)sums[parent][k]+=n.get(2+3*k).getAsLong();}for(int i=0;i<rows.size();i++){var n=rows.get(i).getAsJsonArray();for(int k=0;k<3;k++){int col=2+3*k;if(n.get(col).getAsLong()!=sums[i][k]+n.get(col+1).getAsLong()+n.get(col+2).getAsLong()){h.fail("Nonconserving call tree");return;}}}}
if(rootTotal!=jfr.get("eventCount").getAsLong()||!serverSleep){h.fail("Missing grouped server sleep/total");return;}
fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_CALL_TREE events={} nodes={} serverSleep={}",rootTotal,tree.get("nodeCount"),serverSleep);
fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_DEEP_CAPTURE events={}",jfr.get("eventCount"));}
  fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_SERVER_CAPTURE ticks={} mainThread={} samples={}",ticks,main,root.getAsJsonArray("samples").size());h.succeed();
 }
}