package fr.eri.eripulse.qa;
import com.google.gson.JsonParser;
import fr.eri.eripulse.EriPulse;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.AccessibilityOnboardingScreen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.client.gui.screens.PauseScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.*;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.ClientCommandHandler;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.nio.file.*;
import java.util.*;

/** QA only: isolated actual integrated client, real client command, no remote server/auth bypass. */
@Mod.EventBusSubscriber(modid="eripulse",value=Dist.CLIENT)
public final class ClientCaptureProbe {
 private static final boolean ENABLED=Boolean.getBoolean("eripulse.clientProbe"),OVERLAY=Boolean.getBoolean("eripulse.overlayProbe");
 private static final long BOOT=System.nanoTime();
 private static long ready, started, stopAt, nextDiagnostic;
 private static boolean created,done,requested,stopRequested,qaContinueClicked;
 private static Set<Path> before=Set.of();
 private static Path directory;
 private static void require(boolean value,String reason){if(!value)throw new IllegalStateException(reason);}
 @SubscribeEvent public static void tick(TickEvent.ClientTickEvent event){
  if(!ENABLED||done||event.phase!=TickEvent.Phase.END)return;
  var mc=Minecraft.getInstance();long now=System.nanoTime();
  try{
   require(now-BOOT<180_000_000_000L,"client probe deadline");
   if(!created){
    require(mc.gameDirectory.toPath().toAbsolutePath().normalize().getFileName().toString().equals(OVERLAY?"client-qa-overlay-20261228-r1":"client-qa-unified-20261227-r1"),"unexpected QA profile");
    if(mc.getOverlay()==null&&mc.screen instanceof AccessibilityOnboardingScreen screen&&!qaContinueClicked){
     require(mc.level==null&&mc.player==null,"unexpected world at accessibility screen");
     var choices=screen.children().stream().filter(x->x instanceof Button b&&b.active&&b.visible&&b.getMessage().equals(CommonComponents.GUI_CONTINUE)).map(x->(Button)x).toList();
     if(choices.size()!=1)return;var button=choices.get(0);
     // Normal UI action on the visible Vanilla Continue button, isolated QA profile only.
     require(screen.mouseClicked(button.getX()+button.getWidth()/2.0,button.getY()+button.getHeight()/2.0,0),"continue click not handled");
     qaContinueClicked=true;EriPulse.LOG.info("ERIPULSE_QA_ACCESSIBILITY_CONTINUE normalButton=true isolatedProfile=true");return;
    }
    if(mc.getOverlay()!=null||!(mc.screen instanceof TitleScreen)){if(now>=nextDiagnostic){nextDiagnostic=now+10_000_000_000L;EriPulse.LOG.info("ERIPULSE_CLIENT_WAIT overlay={} screen={}",mc.getOverlay()==null?"none":mc.getOverlay().getClass().getName(),mc.screen==null?"none":mc.screen.getClass().getName());}return;}
    require(mc.level==null,"not at isolated title");
    String id="eripulse-client-qa-"+System.currentTimeMillis();
    directory=mc.gameDirectory.toPath().resolve("eripulse-reports");
    before=reports(directory);
    var rules=new GameRules();rules.getRule(GameRules.RULE_DAYLIGHT).set(false,null);
    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false,null);rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false,null);
    var settings=new LevelSettings(id,GameType.CREATIVE,false,Difficulty.PEACEFUL,true,rules,WorldDataConfiguration.DEFAULT);
    created=true;mc.createWorldOpenFlows().createFreshLevel(id,settings,new WorldOptions(4242L,false,false),r->
      r.registryOrThrow(Registries.WORLD_PRESET).getHolderOrThrow(WorldPresets.FLAT).value().createWorldDimensions());return;
   }
   if(mc.screen instanceof PauseScreen)mc.setScreen(null);
   if(mc.level==null||mc.player==null||mc.getOverlay()!=null||mc.screen!=null||
      mc.getSingleplayerServer()==null||!mc.getSingleplayerServer().isReady())return;
   require(mc.getSingleplayerServer().isSingleplayer()&&!mc.getSingleplayerServer().isDedicatedServer()&&!mc.getSingleplayerServer().isPublished(),"not isolated local world");
   if(ready==0){ready=now;return;}
   if(now-ready<5_000_000_000L)return;
   if(!requested){
    require(ClientCommandHandler.runCommand(OVERLAY?"eripulsec deep 20":"eripulsec start 20"),"client command not handled");
    require(mc.getConnection()!=null&&mc.getConnection().getConnection().isMemoryConnection(),"not local memory channel");
    mc.getConnection().send(new net.minecraft.network.protocol.game.ServerboundSwingPacket(net.minecraft.world.InteractionHand.MAIN_HAND));
    requested=true;started=now;return;
   }
   if(!stopRequested&&now-started>=12_000_000_000L){
    require(ClientCommandHandler.runCommand("eripulsec stop"),"client stop not handled");
    stopRequested=true;stopAt=now;return;
   }
   if(!stopRequested)return;
   var added=new HashSet<>(reports(directory));added.removeAll(before);
   if(added.isEmpty()){require(now-stopAt<30_000_000_000L,"client export timeout");return;}
   require(added.size()==1,"unexpected reports");
   var root=JsonParser.parseString(Files.readString(added.iterator().next())).getAsJsonObject();
   require(root.get("side").getAsString().equals("CLIENT"),"wrong side");
   if(OVERLAY){
      var stages=root.getAsJsonObject("renderStages");var attribution=stages.getAsJsonObject("overlayAttribution");
      boolean named=false,lambda=false,namespace=false,actualGpu=false;
      for(var entry:attribution.getAsJsonArray("overlays")){
        var o=entry.getAsJsonObject();String label=o.get("label").getAsString();if(!label.startsWith("overlay_id:eripulse:qa_"))continue;
        String kind=o.get("sourceKind").getAsString();named|=label.endsWith("qa_named")&&kind.equals("OBSERVED_CLASS");
        lambda|=label.endsWith("qa_lambda")&&kind.equals("LAMBDA_ENCLOSING_CLASS");
        namespace|=o.get("declaredNamespace").getAsString().equals("eripulse");
      }
      for(var entry:stages.getAsJsonArray("rows")){var row=entry.getAsJsonObject();if(row.get("label").getAsString().startsWith("overlay_id:eripulse:qa_")){require(row.get("wallCount").getAsLong()>0&&row.get("cpuCount").getAsLong()>0,"QA overlay CPU not observed");actualGpu|=row.get("gpuCount").getAsLong()>0;}}
      require(named&&lambda&&namespace&&actualGpu,"QA overlay attribution/GPU missing");
      EriPulse.LOG.info("ERIPULSE_OVERLAY_ATTRIBUTION_PASS rows={} groups={}",attribution.getAsJsonArray("overlays").size(),attribution.getAsJsonArray("groups").size());
   }
   long frames=0,render=0,ticks=0,gpu=0;boolean renderThread=false;String gpuStatus=root.getAsJsonObject("coverage").get("gpu").getAsString();
   for(var sample:root.getAsJsonArray("samples")){
    var s=sample.getAsJsonObject();frames+=s.getAsJsonObject("frameInterval").get("count").getAsLong();
    render+=s.getAsJsonObject("renderEventWork").get("count").getAsLong();
    ticks+=s.getAsJsonObject("tickWork").get("count").getAsLong();gpu+=s.getAsJsonObject("gpuEventWork").get("count").getAsLong();
    for(var th:s.getAsJsonArray("threads"))if(th.getAsJsonObject().get("role").getAsString().equals("RENDER_MAIN"))renderThread=true;
   }
   require(frames>=20&&render>=20&&ticks==0&&renderThread,"missing frame/render or wrong side");
   require(!gpuStatus.equals("NOT_ENABLED"),"GPU provider never attempted");
   require(!gpuStatus.equals("CAPTURED_OPENGL_EVENT_BOUNDARY")||gpu>0,"GPU claimed captured without samples");
   var quality=root.getAsJsonObject("frameQuality");require(quality!=null&&quality.get("observedFrames").getAsLong()==frames&&frames>=100,"capture-wide frame count");require(quality.get("status").getAsString().equals("CAPTURED_EXACT_TAIL"),"tail not exact");require(quality.get("worstOnePercentCount").getAsLong()==(frames+99)/100,"tail count");double slow=quality.get("worstOnePercentMeanMs").getAsDouble(),low=quality.get("onePercentLowFps").getAsDouble();require(slow>=quality.get("meanIntervalMs").getAsDouble()&&Math.abs(low-1000.0/slow)<1e-8,"1pct reciprocal");EriPulse.LOG.info("ERIPULSE_NATIVE_FRAME_QUALITY frames={} worstCount={} lowFps={} p99Ms={}",frames,quality.get("worstOnePercentCount"),low,quality.get("p99IntervalMs"));
   var network=root.getAsJsonObject("network");var streams=network.getAsJsonObject("snapshot").getAsJsonArray("streams");long in=streams.get(0).getAsJsonObject().get("events").getAsLong(),out=streams.get(1).getAsJsonObject().get("events").getAsLong();
   long codecIn=streams.get(2).getAsJsonObject().get("events").getAsLong(),codecOut=streams.get(3).getAsJsonObject().get("events").getAsLong();
   require(in>0&&out>0&&codecIn==0&&codecOut==0,"expected memory connection object events without codec serialization");
   EriPulse.LOG.info("ERIPULSE_NATIVE_MEMORY_PACKETS objectIn={} objectOut={} codecIn=0 codecOut=0 wireBytes=UNAVAILABLE",in,out);
   EriPulse.LOG.info("ERIPULSE_NATIVE_GPU_CAPTURE status={} samples={}",gpuStatus,gpu);
   EriPulse.LOG.info("ERIPULSE_NATIVE_CLIENT_CAPTURE frames={} render={} serverTicks={} renderThread={} windows={}",frames,render,ticks,renderThread,root.getAsJsonArray("samples").size());
   done=true;mc.stop();
  }catch(Exception e){done=true;EriPulse.LOG.error("ERIPULSE_NATIVE_CLIENT_FAILED",e);mc.stop();}
 }
 private static Set<Path> reports(Path dir)throws Exception{
  if(!Files.isDirectory(dir))return Set.of();
  try(var stream=Files.list(dir)){return new HashSet<>(stream.filter(x->x.getFileName().toString().startsWith("eripulse-client-")&&x.getFileName().toString().endsWith(".json")).toList());}
 }
}
