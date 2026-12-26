package fr.eri.eripulse;
import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.logging.LogUtils;
import fr.eri.eripulse.core.PulseCapture;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.network.chat.Component;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.RegisterCommandsEvent;
import net.minecraftforge.event.TickEvent;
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
 private PulseCapture tickOwner;
 public EriPulse(){ MinecraftForge.EVENT_BUS.register(this); }
 @SubscribeEvent public void commands(RegisterCommandsEvent e){ register(e.getDispatcher(),"eripulse",server,true); }
 @SubscribeEvent public void tick(TickEvent.ServerTickEvent e){
  if(e.phase==TickEvent.Phase.START){ tickOwner=server.current(); tickStart=System.nanoTime(); }
  else if(tickOwner!=null){ tickOwner.addTick(System.nanoTime()-tickStart); tickOwner=null; }
 }
 @SubscribeEvent public void stop(ServerStoppingEvent e){ server.stop(); }
 public static void register(CommandDispatcher<CommandSourceStack> d,String name,Control control,boolean admin){
  d.register(Commands.literal(name).requires(s->!admin || s.hasPermission(2))
   .then(Commands.literal("start").executes(c->reply(c.getSource(),control.start(60)))
    .then(Commands.argument("seconds",IntegerArgumentType.integer(10,300)).executes(c->reply(c.getSource(),control.start(IntegerArgumentType.getInteger(c,"seconds"))))))
   .then(Commands.literal("stop").executes(c->reply(c.getSource(),control.stop())))
   .then(Commands.literal("status").executes(c->reply(c.getSource(),control.status()))));
 }
 private static int reply(CommandSourceStack s,String msg){ s.sendSuccess(()->Component.literal(msg),false); return 1; }
 public static final class Control {
  private final String side;
  private volatile PulseCapture capture;
  public Control(String side){this.side=side;}
  public PulseCapture current(){var c=capture;return c!=null&&c.active()?c:null;}
  public synchronized String start(int seconds){
   if(capture!=null&&!capture.finished()) return "EriPulse: capture or export already running.";
   capture=new PulseCapture(side,FMLPaths.GAMEDIR.get().resolve("eripulse-reports"),seconds,LOG::info);
   return "EriPulse: "+side+" capture started ("+seconds+"s).";
  }
  public synchronized String stop(){ if(capture==null || capture.finished()) return "EriPulse: no active capture."; capture.close(); return "EriPulse: exporting locally."; }
  public String status(){var c=capture;if(c==null)return "EriPulse: idle.";
   if(c.active())return "EriPulse: recording "+side;
   if(!c.finished())return "EriPulse: exporting.";
   return c.result()==null?"EriPulse: export failed.":"EriPulse: saved "+c.result().getFileName();
  }
 }
}
