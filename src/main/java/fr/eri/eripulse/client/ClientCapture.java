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
 private static PulseCapture owner,gpuOwner;
 private static OpenGlGpuProbe gpu;
 private static boolean gpuAttempted;
 private static void retireGpu(){if(gpu!=null){try{gpu.close();}catch(RuntimeException|LinkageError ignored){}gpu=null;}gpuOwner=null;gpuAttempted=false;}
 private static void gpuStart(PulseCapture c){
  if(gpuOwner!=c){retireGpu();gpuOwner=c;}
  if(c==null)return;
  if(!gpuAttempted){gpuAttempted=true;try{gpu=OpenGlGpuProbe.create();if(gpu==null)c.gpuObservation("UNSUPPORTED_OPENGL33",null);}catch(RuntimeException|LinkageError ex){c.gpuObservation("UNAVAILABLE_"+ex.getClass().getSimpleName(),null);}}
  if(gpu!=null)try{if(!gpu.sameContext()){c.gpuObservation("CONTEXT_LOST",gpu.counters());gpu.close();gpu=null;return;}gpu.begin(c::addGpu);var counts=gpu.counters();c.gpuObservation(counts.completed()>0?"CAPTURED_OPENGL_EVENT_BOUNDARY":"SUPPORTED_NO_COMPLETED_SAMPLES",counts);}catch(RuntimeException|LinkageError ex){c.gpuObservation("UNAVAILABLE_"+ex.getClass().getSimpleName(),null);retireGpu();gpuOwner=c;gpuAttempted=true;}
 }
 private static void gpuEnd(PulseCapture c){if(gpu!=null&&gpuOwner==c)try{gpu.end();var counts=gpu.counters();c.gpuObservation(counts.completed()>0?"CAPTURED_OPENGL_EVENT_BOUNDARY":"SUPPORTED_NO_COMPLETED_SAMPLES",counts);}catch(RuntimeException|LinkageError ex){c.gpuObservation("UNAVAILABLE_"+ex.getClass().getSimpleName(),null);retireGpu();gpuOwner=c;gpuAttempted=true;}}

 @SubscribeEvent public static void commands(RegisterClientCommandsEvent e){EriPulse.register(e.getDispatcher(),"eripulsec",CONTROL,false);}
 @SubscribeEvent public static void render(TickEvent.RenderTickEvent e){
  if(e.phase==TickEvent.Phase.START){owner=CONTROL.current();if(owner!=null){renderStart=System.nanoTime();owner.frameStart(renderStart);}gpuStart(owner);}
  else if(owner!=null){gpuEnd(owner);owner.addRender(System.nanoTime()-renderStart);owner=null;}
 }
 @SubscribeEvent public static void logout(ClientPlayerNetworkEvent.LoggingOut e){CONTROL.stop();}
}
