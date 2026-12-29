package fr.eri.eripulse;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import fr.eri.eripulse.core.CaptureContext;
import com.mojang.logging.LogUtils;
import fr.eri.eripulse.core.PulseCapture;
import fr.eri.eripulse.core.ModOriginIndex;
import net.minecraftforge.fml.ModList;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.level.ChunkEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.EntityLeaveLevelEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraftforge.event.server.ServerStoppingEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.loading.FMLPaths;
import org.slf4j.Logger;
@Mod("eripulse")
public final class EriPulse {
 public static final Logger LOG=LogUtils.getLogger();
 private final Control server=new Control("SERVER");
 private long tickStart;
 private PulseCapture tickOwner,worldOwner;
 private long lastWorldNs,lastContextNs; private PulseCapture contextOwner;
 // A single logical-server LevelTickEvent bracket; never retain a Level or chunk.
 private PulseCapture dimensionOwner;
 private String dimensionId;
 private long dimensionStart;
 public EriPulse(){ MinecraftForge.EVENT_BUS.register(this); }
 @SubscribeEvent public void commands(RegisterCommandsEvent e){ register(e.getDispatcher(),"eripulse",server,true); }
 @SubscribeEvent public void tick(TickEvent.ServerTickEvent e){
  if(e.phase==TickEvent.Phase.START){fr.eri.eripulse.core.WorkTimingBrackets.clearThread(); tickOwner=server.current(); if(tickOwner!=null){tickOwner.observeMainThread();tickStart=System.nanoTime();}else worldOwner=null; }
  else if(tickOwner!=null){
   long now=System.nanoTime();tickOwner.addTick(tickStart,now);
   if(tickOwner.active()&&(contextOwner!=tickOwner||now-lastContextNs>=1_000_000_000L)){
    contextOwner=tickOwner;lastContextNs=now;var srv=e.getServer();
    tickOwner.contextSettings(java.util.Map.of("serverViewDistance",srv.getPlayerList().getViewDistance(),"serverSimulationDistance",srv.getPlayerList().getSimulationDistance(),"difficulty",srv.getWorldData().getDifficulty().name(),"randomTickSpeed",srv.getGameRules().getInt(net.minecraft.world.level.GameRules.RULE_RANDOMTICKING)));
   }
   if(tickOwner.active()&&(worldOwner!=tickOwner||now-lastWorldNs>=1_000_000_000L)){
    worldOwner=tickOwner;lastWorldNs=now;
    try{tickOwner.world(ForgeWorldCollector.capture(e.getServer(),tickOwner.elapsedMs()));}catch(RuntimeException ex){LOG.warn("EriPulse world snapshot unavailable: {}",ex.getClass().getSimpleName());}
   }
   tickOwner=null;
  }
 }
 @SubscribeEvent public void dimensionTick(TickEvent.LevelTickEvent e){
  if(!(e.level instanceof ServerLevel level)||!level.getServer().isSameThread())return;
  var current=server.current();
  if(e.phase==TickEvent.Phase.START){
   if(dimensionOwner!=null&&dimensionOwner==current)dimensionOwner.unmatchedDimensionTick();
   dimensionOwner=current;dimensionId=null;
   if(current!=null){dimensionId=level.dimension().location().toString();dimensionStart=System.nanoTime();}
   return;
  }
  if(e.phase!=TickEvent.Phase.END)return;
  var owner=dimensionOwner;var id=dimensionId;long start=dimensionStart;
  dimensionOwner=null;dimensionId=null;
  if(current==null)return; // A capture stopped mid-bracket: no completed observation.
  if(owner!=current||id==null||!id.equals(level.dimension().location().toString())){current.unmatchedDimensionTick();return;}
  owner.addDimensionTick(id,System.nanoTime()-start);
 }
 @SubscribeEvent public void chunkLoad(ChunkEvent.Load e){var c=server.current();if(c!=null&&e.getLevel() instanceof ServerLevel)c.chunkEvent(true);}
 @SubscribeEvent public void chunkUnload(ChunkEvent.Unload e){var c=server.current();if(c!=null&&e.getLevel() instanceof ServerLevel)c.chunkEvent(false);}
 @SubscribeEvent public void entityJoin(EntityJoinLevelEvent e){var c=server.current();if(c!=null&&e.getLevel() instanceof ServerLevel)c.entityEvent(true);}
 @SubscribeEvent public void entityLeave(EntityLeaveLevelEvent e){var c=server.current();if(c!=null&&e.getLevel() instanceof ServerLevel)c.entityEvent(false);}
 @SubscribeEvent public void stop(ServerStoppingEvent e){ fr.eri.eripulse.core.WorkTimingBrackets.clearThread(); server.stop();worldOwner=null;contextOwner=null;dimensionOwner=null;dimensionId=null; }
 public static void register(CommandDispatcher<CommandSourceStack> d,String name,Control control,boolean admin){
  d.register(Commands.literal(name).requires(s->!admin || s.hasPermission(2))
   .then(Commands.literal("start").executes(c->reply(c.getSource(),control.start(60)))
    .then(Commands.argument("seconds",IntegerArgumentType.integer(10,300)).executes(c->reply(c.getSource(),control.start(IntegerArgumentType.getInteger(c,"seconds"))))))
   .then(Commands.literal("deep").executes(c->reply(c.getSource(),control.startDeep(60)))
    .then(Commands.argument("seconds",IntegerArgumentType.integer(10,300)).executes(c->reply(c.getSource(),control.startDeep(IntegerArgumentType.getInteger(c,"seconds"))))))
   .then(Commands.literal("deep-heap").executes(c->reply(c.getSource(),control.startDeepHeap(60)))
    .then(Commands.argument("seconds",IntegerArgumentType.integer(10,300)).executes(c->reply(c.getSource(),control.startDeepHeap(IntegerArgumentType.getInteger(c,"seconds"))))))
   .then(Commands.literal("mark").then(Commands.argument("label",StringArgumentType.greedyString()).executes(c->control.mark(c.getSource(),StringArgumentType.getString(c,"label")))))
   .then(Commands.literal("stop").executes(c->reply(c.getSource(),control.stop())))
   .then(Commands.literal("status").executes(c->reply(c.getSource(),control.status()))));
 }
 private static int reply(CommandSourceStack s,Component msg){ s.sendSuccess(()->msg,false); return 1; }
 public static final class Control {
  private final String side;
  private volatile PulseCapture capture;
  public Control(String side){this.side=side;}
  public PulseCapture current(){var c=capture;return c!=null&&c.active()?c:null;}
  public synchronized Component start(int seconds){
   if(capture!=null&&!capture.finished()) return Component.translatable("eripulse.command.busy");
   capture=new PulseCapture(side,FMLPaths.GAMEDIR.get().resolve("eripulse-reports"),seconds,LOG::info);
   inventory(capture);return Component.translatable("eripulse.command.started",sideLabel(),seconds);
  }
  public synchronized Component startDeep(int seconds){return startDeep(seconds,false);}
  public synchronized Component startDeepHeap(int seconds){return startDeep(seconds,true);}
  private Component startDeep(int seconds,boolean heap){
   if(capture!=null&&!capture.finished())return Component.translatable("eripulse.command.busy");
   capture=new PulseCapture(side,FMLPaths.GAMEDIR.get().resolve("eripulse-reports"),seconds,LOG::info,true,()->ModList.get().getModFiles().stream()
    .map(f->new ModOriginIndex.Archive(f.getFile().getFilePath(),f.getMods().stream().map(m->m.getModId()).toList())).toList(),heap);
   inventory(capture);return Component.translatable(heap?"eripulse.command.deepHeapStarted":"eripulse.command.deepStarted",sideLabel(),seconds);
  }
  private static void inventory(PulseCapture c){c.contextMods(ModList.get().getMods().stream().map(m->new CaptureContext.ModVersion(m.getModId(),m.getVersion().toString())).toList());}
  public int mark(CommandSourceStack src,String label){var c=current();if(c==null){src.sendFailure(Component.translatable("eripulse.command.idle"));return 0;}if(!c.markContext(label)){src.sendFailure(Component.translatable("eripulse.command.markerRejected"));return 0;}src.sendSuccess(()->Component.translatable("eripulse.command.markerAdded"),false);return 1;}
  public synchronized Component stop(){ if(capture==null || capture.finished()) return Component.translatable("eripulse.command.idle"); capture.close(); return Component.translatable("eripulse.command.exporting"); }
  private Component sideLabel(){return Component.translatable("eripulse.side."+side.toLowerCase(java.util.Locale.ROOT));}
  public Component status(){var c=capture;if(c==null)return Component.translatable("eripulse.command.idle");
   if(c.active())return Component.translatable("eripulse.command.recording",sideLabel());
   if(!c.finished())return Component.translatable("eripulse.command.exporting");
   return c.result()==null?Component.translatable("eripulse.command.failed"):Component.translatable("eripulse.command.saved",c.result().getFileName().toString());
  }
 }
}
