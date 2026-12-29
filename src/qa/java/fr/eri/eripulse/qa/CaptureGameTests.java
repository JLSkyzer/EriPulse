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
  try{d.execute("eripulse mark rejected",low);h.fail("Non-admin added marker");return;}catch(com.mojang.brigadier.exceptions.CommandSyntaxException expected){}
  if(d.execute("eripulse mark QA inventory open",op)!=1){h.fail("Marker rejected");return;}
  int originalRandom=h.getLevel().getGameRules().getInt(net.minecraft.world.level.GameRules.RULE_RANDOMTICKING);
  if(deep)h.runAfterDelay(20,()->{try{d.execute("gamerule randomTickSpeed "+(originalRandom==1?2:1),op);}catch(Exception ex){h.fail(ex.toString());}});
  if(deep) h.runAfterDelay(100,()->{try{Thread.sleep(80);}catch(InterruptedException e){Thread.currentThread().interrupt();h.fail("QA sleep interrupted");}});
  h.runAfterDelay(deep?145:45,()->{try {d.execute("eripulse stop",op);if(deep)d.execute("gamerule randomTickSpeed "+originalRandom,op);poll(h,dir,before,0,deep);}catch(Exception x){h.fail(x.toString());}});
 }
 private static final class HeapFixture { final byte[] payload=new byte[16384]; }
 private static volatile List<HeapFixture> retainedFixture;
 @GameTest(template="test/empty",batch="heap",timeoutTicks=1200)
 public static void capturesExplicitHeapThroughRealCommand(GameTestHelper h) throws Exception {
  var d=h.getLevel().getServer().getCommands().getDispatcher();
  var op=h.getLevel().getServer().createCommandSourceStack().withPermission(2).withSuppressedOutput();
  try{d.execute("eripulse deep-heap 10",op.withPermission(0));h.fail("Non-admin requested heap");return;}catch(com.mojang.brigadier.exceptions.CommandSyntaxException expected){}
  Path dir=FMLPaths.GAMEDIR.get().resolve("eripulse-reports");Set<Path> before=reports(dir);
  if(d.execute("eripulse deep-heap 20",op)!=1){h.fail("Heap start rejected");return;}
  h.runAfterDelay(30,()->{var objects=new ArrayList<HeapFixture>();for(int i=0;i<2048;i++)objects.add(new HeapFixture());retainedFixture=objects;});
  // QA only: survive a full collection while JFR is still recording; no forced GC in production capture.
  h.runAfterDelay(90,System::gc);
  h.runAfterDelay(145,()->{try{d.execute("eripulse stop",op);pollHeap(h,dir,before,0);}catch(Exception ex){retainedFixture=null;h.fail(ex.toString());}});
 }
 private static void pollHeap(GameTestHelper h,Path dir,Set<Path> before,int attempts) throws Exception{
  var added=new HashSet<>(reports(dir));added.removeAll(before);
  if(added.isEmpty()&&attempts<90){h.runAfterDelay(10,()->{try{pollHeap(h,dir,before,attempts+1);}catch(Exception ex){retainedFixture=null;h.fail(ex.toString());}});return;}
  try{
   if(added.size()!=1){h.fail("Expected heap report");return;}
   var root=JsonParser.parseString(Files.readString(added.iterator().next())).getAsJsonObject();
   if(!root.get("heapRequested").getAsBoolean()){h.fail("Heap was not requested");return;}
   var deep=root.getAsJsonObject("deep");var heap=deep.getAsJsonObject("heapHistogram");
   if(heap==null||!heap.get("totalsConserved").getAsBoolean()||heap.get("inspectionWallNs").getAsLong()<=0){h.fail("Missing real heap histogram");return;}
   boolean found=false;for(var item:heap.getAsJsonArray("classes")){var row=item.getAsJsonObject();if(row.get("className").getAsString().endsWith("CaptureGameTests$HeapFixture")&&row.get("instances").getAsLong()>=2048&&row.get("shallowBytes").getAsLong()>0)found=true;}
   if(!found){h.fail("Retained fixture missing in live histogram");return;}
   var roots=deep.getAsJsonObject("oldObjectPaths");if(roots==null||roots.get("status").getAsString().equals("NOT_REQUESTED")||roots.get("retained").getAsInt()!=roots.getAsJsonArray("samples").size()){h.fail("Missing sampled retention status");return;}
   if(roots.get("retained").getAsInt()<=0||roots.getAsJsonArray("samples").asList().stream().noneMatch(r->r.getAsJsonObject().get("rootPresent").getAsBoolean())){h.fail("No sampled rooted reference chain in the retained fixture run");return;}
   fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_HEAP fixture=true conserved=true inspectionNs={} rows={} oldObjects={} rootsStatus={}",heap.get("inspectionWallNs"),heap.get("rowsParsed"),roots.get("retained"),roots.get("status"));
   h.succeed();
  }finally{retainedFixture=null;}
 }
 @GameTest(template="test/empty",batch="workTiming",timeoutTicks=1200)
 public static void capturesCompletedWorkInvocations(GameTestHelper h) throws Exception {
  var d=h.getLevel().getServer().getCommands().getDispatcher();
  var op=h.getLevel().getServer().createCommandSourceStack().withPermission(2).withSuppressedOutput();
  var world=h.getLevel();
  var pos=h.absolutePos(new net.minecraft.core.BlockPos(1,1,1));
  world.setBlock(pos,net.minecraft.world.level.block.Blocks.FURNACE.defaultBlockState(),3);
  Path dir=FMLPaths.GAMEDIR.get().resolve("eripulse-reports");Set<Path> before=reports(dir);
  if(d.execute("eripulse deep 20",op)!=1){h.fail("Start rejected");return;}
  h.runAfterDelay(20,()->{
   try{
    h.spawn(net.minecraft.world.entity.EntityType.ARMOR_STAND,new net.minecraft.core.BlockPos(2,1,2));
    var function=net.minecraft.commands.CommandFunction.fromLines(new net.minecraft.resources.ResourceLocation("eripulse","qa_timing"),d,op,List.of("time query gametime"));
    world.getServer().getFunctions().execute(function,op);
    // A GameTest server has no real nearby player to trigger random chunk ticks.
    // Exercise the actual vanilla method on the already-loaded fixture chunk.
    world.tickChunk(world.getChunkAt(pos),world.getGameRules().getInt(net.minecraft.world.level.GameRules.RULE_RANDOMTICKING));
   }catch(Exception ex){h.fail(ex.toString());}
  });
  h.runAfterDelay(145,()->{try{d.execute("eripulse stop",op);pollWork(h,dir,before,0);}catch(Exception ex){h.fail(ex.toString());}});
 }
 private static void pollWork(GameTestHelper h,Path dir,Set<Path> before,int attempts)throws Exception{
  var added=new HashSet<>(reports(dir));added.removeAll(before);
  if(added.isEmpty()&&attempts<90){h.runAfterDelay(10,()->{try{pollWork(h,dir,before,attempts+1);}catch(Exception ex){h.fail(ex.toString());}});return;}
  if(added.size()!=1){h.fail("Missing work report");return;}
  var root=JsonParser.parseString(Files.readString(added.iterator().next())).getAsJsonObject();
  var w=root.getAsJsonObject("workTiming");if(w==null||w.get("started").getAsLong()!=w.get("completed").getAsLong()+w.get("abandoned").getAsLong()+w.get("inFlightAtStop").getAsLong()){h.fail("Unbalanced work timing");return;}
  var kinds=w.getAsJsonObject("timing").getAsJsonArray("kinds");boolean entity=false,block=false,chunk=false,function=false;
  for(var row:kinds){var k=row.getAsJsonObject();String family=k.get("kind").getAsString();
   long n=0,wall=0;for(var item:k.getAsJsonArray("types")){var t=item.getAsJsonObject();var metrics=t.getAsJsonObject("timing");n+=metrics.get("count").getAsLong();wall+=metrics.get("wallNs").getAsLong();
    var id=t.get("id").getAsString();if(metrics.get("count").getAsLong()>0&&metrics.get("wallNs").getAsLong()>0){
     entity|=family.equals("ENTITY_TICK")&&id.equals("minecraft:armor_stand");block|=family.equals("BLOCK_ENTITY_TICK")&&id.equals("minecraft:furnace");
     chunk|=family.equals("CHUNK_TICK");function|=family.equals("DATAPACK_FUNCTION")&&id.equals("eripulse:qa_timing");
    }
   }
   var omitted=k.getAsJsonObject("omittedType");n+=omitted.get("count").getAsLong();wall+=omitted.get("wallNs").getAsLong();var total=k.getAsJsonObject("total");
   if(n!=total.get("count").getAsLong()||wall!=total.get("wallNs").getAsLong()){h.fail("Work timing totals do not conserve");return;}
  }
  if(!(entity&&block&&chunk&&function)){h.fail("Missing native work categories entity="+entity+" block="+block+" chunk="+chunk+" function="+function);return;}
  if(Boolean.getBoolean("eripulse.qaAgentServer")){
   var ag=root.getAsJsonObject("agentInstrumentation");var cov=root.getAsJsonObject("coverage");
   if(ag==null||!ag.get("status").getAsString().equals("CAPTURED_AGENT_THREAD_BOUND_CALLBACKS")||!ag.get("bridgeProbeClockScope").getAsString().equals("AFTER_THREAD_BINDING_BEFORE_ACCOUNTING")||!cov.get("eventListenerTiming").getAsString().equals("CAPTURED_AGENT_EVENTBUS_DISPATCH")||!cov.get("mixinCallbackTiming").getAsString().equals("CAPTURED_AGENT_MIXIN_CALLBACKS")||ag.getAsJsonObject("coverage").get("eventBusInstrumented").getAsLong()<1){h.fail("Missing actual server agent instrumentation");return;}
   var totals=ag.getAsJsonObject("totals");
   for(String family:List.of("listener","mixin")){
    long n=0,wall=0;boolean concrete=false;
    for(var entry:ag.getAsJsonArray("rows")){var row=entry.getAsJsonObject();if(!row.get("kind").getAsString().equals(family.equals("listener")?"EVENT_LISTENER":"MIXIN_CALLBACK"))continue;
     var timing=row.getAsJsonObject("timing");n+=timing.get("count").getAsLong();wall+=timing.get("wallNs").getAsLong();if(row.get("callback").getAsString().length()>5&&timing.get("wallNs").getAsLong()>0)concrete=true;}
    var total=totals.getAsJsonObject(family+"Total");var omitted=totals.getAsJsonObject(family+"OmittedType");
    if(n<=0||wall<=0||!concrete||n+omitted.get("count").getAsLong()!=total.get("count").getAsLong()||wall+omitted.get("wallNs").getAsLong()!=total.get("wallNs").getAsLong()){h.fail("Server agent "+family+" totals not conserved or no real callback");return;}
   }
   if(ag.get("unmatched").getAsLong()!=0||ag.get("depthDropped").getAsLong()!=0){h.fail("Agent dropped or unmatched native callback");return;}
   fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_SERVER_AGENT_PASS listener={} mixin={} scope={} coverage={}",totals.getAsJsonObject("listenerTotal").get("count"),totals.getAsJsonObject("mixinTotal").get("count"),ag.get("bridgeProbeClockScope"),ag.getAsJsonObject("coverage"));
  }else{
  var listeners=w.getAsJsonObject("timing").getAsJsonArray("kinds").asList().stream().map(x->x.getAsJsonObject()).filter(x->x.get("kind").getAsString().equals("EVENT_LISTENER")).findFirst();if(listeners.isEmpty()||!root.getAsJsonObject("coverage").get("eventListenerTiming").getAsString().equals("CAPTURED_SELECTED_FORGE_TICK_DISPATCH")||listeners.get().getAsJsonObject("total").get("wallNs").getAsLong()<=0||listeners.get().getAsJsonArray("types").asList().stream().noneMatch(x->x.getAsJsonObject().get("id").getAsString().contains("EriPulse#tick"))){h.fail("Missing actual Forge listener identity and timing");return;}
  fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_LISTENERS calls={} types={}",listeners.get().getAsJsonObject("total").get("count"),listeners.get().getAsJsonArray("types").size());
  }
  fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_WORK_TIMING entity={} block={} chunk={} function={} completed={} abandoned={} inFlight={}",entity,block,chunk,function,w.get("completed"),w.get("abandoned"),w.get("inFlightAtStop"));h.succeed();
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
  var context=root.getAsJsonObject("context");if(context==null||!context.get("modsObserved").getAsBoolean()||!context.get("settingsObserved").getAsBoolean()||context.getAsJsonArray("mods").asList().stream().noneMatch(m->m.getAsJsonObject().get("id").getAsString().equals("eripulse"))||!context.getAsJsonObject("initialSettings").has("randomTickSpeed")||context.getAsJsonArray("markers").size()!=1||!context.getAsJsonArray("markers").get(0).getAsJsonObject().get("label").getAsString().equals("QA inventory open")){h.fail("Missing actual mod inventory/settings/marker");return;}
  if(deep&&context.getAsJsonArray("settingChanges").asList().stream().noneMatch(m->m.getAsJsonObject().get("key").getAsString().equals("randomTickSpeed"))){h.fail("No observed changed game rule");return;}
  fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_CONTEXT mods={} settings={} markers={} changes={}",context.getAsJsonArray("mods").size(),context.getAsJsonObject("initialSettings").size(),context.getAsJsonArray("markers").size(),context.getAsJsonArray("settingChanges").size());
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
  if(deep){var ms=root.getAsJsonObject("mainThreadSampling");if(ms==null||!ms.get("role").getAsString().equals("SERVER_MAIN")||ms.get("retained").getAsInt()<3||ms.get("effectiveHz").isJsonNull()||ms.get("effectiveHz").getAsDouble()<=1){h.fail("Missing targeted server main stacks");return;}
    fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_MAIN_THREAD retained={} hz={}",ms.get("retained"),ms.get("effectiveHz"));
    var jfr=root.getAsJsonObject("deep");if(jfr==null||!jfr.get("status").getAsString().equals("CAPTURED")||jfr.get("eventCount").getAsLong()<=0||!jfr.get("totals").toString().contains("jdk.ThreadSleep")){h.fail("JFR did not capture required sleep event; status="+(jfr==null?"missing":jfr.get("status")));return;}var ev=jfr.getAsJsonObject("stackEvidence");if(ev==null||!ev.get("status").getAsString().equals("CAPTURED_BOUNDED_STACK_EVIDENCE")||jfr.getAsJsonObject("stackEvidenceBudget")==null||ev.get("eventStacksObserved").getAsLong()+ev.get("eventsWithoutStack").getAsLong()+jfr.getAsJsonObject("stackEvidenceBudget").get("omittedEvents").getAsLong()!=jfr.get("eventCount").getAsLong()||!ev.get("inclusiveHotspots").toString().contains("CaptureGameTests")||!ev.get("sampledCallStacks").toString().contains("SERVER_MAIN")){h.fail("Missing native inclusive stack evidence");return;}fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_STACK_EVIDENCE stacks={} inclusive={} callers={}",ev.get("eventStacksObserved"),ev.getAsJsonArray("inclusiveHotspots").size(),ev.getAsJsonArray("candidateCallerHotspots").size());var tree=jfr.getAsJsonObject("callTree");if(tree==null||tree.get("eventCount").getAsLong()!=jfr.get("eventCount").getAsLong()||!tree.get("frames").toString().contains("CaptureGameTests")){h.fail("Missing native full call tree");return;}
long rootTotal=0;boolean serverSleep=false;for(var groupRow:tree.getAsJsonArray("groups")){var group=groupRow.getAsJsonObject();var rows=group.getAsJsonArray("rows");rootTotal+=rows.get(0).getAsJsonArray().get(2).getAsLong();serverSleep|=group.get("role").getAsString().equals("SERVER_MAIN")&&group.get("type").getAsString().equals("jdk.ThreadSleep");long[][] sums=new long[rows.size()][3];for(int i=1;i<rows.size();i++){var n=rows.get(i).getAsJsonArray();int parent=n.get(0).getAsInt();if(parent<0||parent>=i){h.fail("Incorrect call tree parent");return;}for(int k=0;k<3;k++)sums[parent][k]+=n.get(2+3*k).getAsLong();}for(int i=0;i<rows.size();i++){var n=rows.get(i).getAsJsonArray();for(int k=0;k<3;k++){int col=2+3*k;if(n.get(col).getAsLong()!=sums[i][k]+n.get(col+1).getAsLong()+n.get(col+2).getAsLong()){h.fail("Nonconserving call tree");return;}}}}
if(rootTotal!=jfr.get("eventCount").getAsLong()||!serverSleep){h.fail("Missing grouped server sleep/total");return;}
fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_CALL_TREE events={} nodes={} serverSleep={}",rootTotal,tree.get("nodeCount"),serverSleep);
fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_DEEP_CAPTURE events={}",jfr.get("eventCount"));}
  fr.eri.eripulse.EriPulse.LOG.info("ERIPULSE_NATIVE_SERVER_CAPTURE ticks={} mainThread={} samples={}",ticks,main,root.getAsJsonArray("samples").size());h.succeed();
 }
}