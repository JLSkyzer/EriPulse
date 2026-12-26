package fr.eri.eripulse.client;
import fr.eri.eripulse.EriPulse;
import fr.eri.eripulse.core.PulseCapture;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RegisterClientCommandsEvent;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
@Mod.EventBusSubscriber(modid="eripulse",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class ClientCapture {
 private static final EriPulse.Control CONTROL=new EriPulse.Control("CLIENT");
 private static long renderStart;
 private static PulseCapture owner;
 @SubscribeEvent public static void commands(RegisterClientCommandsEvent e){EriPulse.register(e.getDispatcher(),"eripulsec",CONTROL,false);}
 @SubscribeEvent public static void render(TickEvent.RenderTickEvent e){
  if(e.phase==TickEvent.Phase.START){owner=CONTROL.current();if(owner!=null){renderStart=System.nanoTime();owner.frameStart(renderStart);}}
  else if(owner!=null){owner.addRender(System.nanoTime()-renderStart);owner=null;}
 }
 @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){CONTROL.stop();}
}
