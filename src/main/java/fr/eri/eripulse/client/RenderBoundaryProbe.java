package fr.eri.eripulse.client;

import fr.eri.eripulse.core.*;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.*;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.RenderGuiEvent;
import net.minecraftforge.client.event.RenderGuiOverlayEvent;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.opengl.*;

/** Sample actual observed world-stage, HUD/overlay and named PostChain boundaries. No GPU wait or global timer setting. */
@Mod.EventBusSubscriber(modid="eripulse",value=Dist.CLIENT,bus=Mod.EventBusSubscriber.Bus.FORGE)
public final class RenderBoundaryProbe {
 private static final long PERIOD_NS=100_000_000L;private static final int FRAME_BRACKET_CAP=48;
 private static final ThreadMXBean CPU=ManagementFactory.getThreadMXBean();
 private record Bracket(String label,long wall,long cpu,LabeledGpuQueryRing.Token gpu){}
 private static RenderStageStats stats;private static LabeledGpuQueryRing ring;private static GLCapabilities context;private static boolean attempted,sampled;private static long lastSample;private static int budget;
 private static Bracket frame,world,hud;private static final Map<String,Bracket> overlays=new HashMap<>();private record ShaderFrame(String label,Bracket bracket){} private static final Deque<ShaderFrame> shaders=new ArrayDeque<>();private static int shaderOverflow;private static String gpuStatus="NOT_ATTEMPTED";
 private RenderBoundaryProbe(){}
 private static long cpu(){try{return CPU.isCurrentThreadCpuTimeSupported()&&CPU.isThreadCpuTimeEnabled()?CPU.getCurrentThreadCpuTime():-1;}catch(RuntimeException e){return -1;}}
 private static boolean sameContext(){try{return context!=null&&GL.getCapabilities()==context;}catch(RuntimeException|LinkageError e){return false;}}
 private static void publish(){if(stats!=null)stats.gpuObservation(gpuStatus,ring==null?null:ring.counts());}
 private static void retire(){if(ring==null)return;try{if(sameContext())ring.close();else ring.abandonContext();}catch(RuntimeException|LinkageError e){ring.abandonContext();}publish();ring=null;context=null;}
 private static void failGpu(Throwable e){gpuStatus="UNAVAILABLE_"+e.getClass().getSimpleName();retire();}
 private static void ensureGpu(){if(attempted)return;attempted=true;try{context=GL.getCapabilities();if(!context.OpenGL33){gpuStatus="UNSUPPORTED_OPENGL33";publish();return;}ring=new LabeledGpuQueryRing(new GpuQueryRing.Backend(){public int create(){return GL15C.glGenQueries();}public void timestamp(int query){GL33C.glQueryCounter(query,GL33C.GL_TIMESTAMP);}public boolean available(int query){return GL15C.glGetQueryObjecti(query,GL15C.GL_QUERY_RESULT_AVAILABLE)!=0;}public long resultNs(int query){return GL33C.glGetQueryObjectui64(query,GL15C.GL_QUERY_RESULT);}public void delete(int query){GL15C.glDeleteQueries(query);}},64);gpuStatus="SUPPORTED_NO_COMPLETED_STAGE_SAMPLES";}catch(RuntimeException|LinkageError e){failGpu(e);}}
 private static void poll(){if(ring==null)return;if(!sameContext()){gpuStatus="CONTEXT_LOST";retire();return;}try{ring.poll(stats::gpu);if(ring.counts().completed()>0)gpuStatus="CAPTURED_OPENGL_STAGE_TIMESTAMPS";}catch(RuntimeException|LinkageError e){failGpu(e);}}
 private static Bracket begin(String label){if(!sampled||stats==null)return null;long cost=System.nanoTime();if(budget--<=0){stats.unmatched();return null;}if(!stats.acceptLabel(label))return null;LabeledGpuQueryRing.Token t=null;if(ring!=null)try{t=ring.begin(label);}catch(RuntimeException|LinkageError e){failGpu(e);}long c=cpu(),wall=System.nanoTime();stats.probeCost(wall-cost);return new Bracket(label,wall,c,t);}
 private static void end(Bracket b){if(b==null||stats==null)return;long wall=System.nanoTime(),c=cpu();stats.cpu(b.label(),wall-b.wall(),c>=0&&b.cpu()>=0&&c>=b.cpu()?c-b.cpu():-1);if(ring!=null)try{ring.end(b.gpu());}catch(RuntimeException|LinkageError e){failGpu(e);}stats.probeCost(System.nanoTime()-wall);}
 private static void abandon(Bracket b){if(b==null||stats==null)return;stats.unmatched();if(ring!=null)try{ring.abandon(b.gpu());}catch(RuntimeException|LinkageError e){failGpu(e);}}
 private static void clearOpen(){abandon(frame);abandon(world);abandon(hud);for(var b:overlays.values())abandon(b);for(var b:shaders)abandon(b.bracket());shaderOverflow=0;frame=world=hud=null;overlays.clear();shaders.clear();sampled=false;}
 public static void frameStart(PulseCapture capture){RenderStageStats next=capture==null?null:capture.renderStageStats();if(stats!=next){clearOpen();retire();stats=next;attempted=false;lastSample=0;gpuStatus="NOT_ATTEMPTED";}if(stats==null)return;long now=System.nanoTime();if(sampled)clearOpen();sampled=lastSample==0||now-lastSample>=PERIOD_NS;stats.frame(sampled);if(!sampled)return;lastSample=now;budget=FRAME_BRACKET_CAP;ensureGpu();poll();stats.probeCost(System.nanoTime()-now);frame=begin("frame:forge_render_event_window");publish();}
 public static void frameEnd(){if(!sampled||stats==null)return;end(frame);frame=null;long cost=System.nanoTime();clearOpen();poll();publish();stats.probeCost(System.nanoTime()-cost);}
 public static boolean active(){return sampled&&stats!=null;}
 public static void worldStart(){if(!active())return;if(world!=null)abandon(world);world=begin("world:renderLevel_start_to_first_observed_boundary");}
 public static void worldEnd(){if(!active())return;end(world);world=null;}
 @SubscribeEvent(priority=EventPriority.HIGHEST) public static void stage(RenderLevelStageEvent e){if(!active()||world==null)return;end(world);world=null;if(e.getStage()!=RenderLevelStageEvent.Stage.AFTER_LEVEL)world=begin("world:after_"+stageName(e.getStage())+"_to_next_observed_boundary");}
 private static String stageName(RenderLevelStageEvent.Stage s){if(s==RenderLevelStageEvent.Stage.AFTER_SKY)return "sky";if(s==RenderLevelStageEvent.Stage.AFTER_SOLID_BLOCKS)return "solid_blocks";if(s==RenderLevelStageEvent.Stage.AFTER_CUTOUT_MIPPED_BLOCKS_BLOCKS)return "cutout_mipped_blocks";if(s==RenderLevelStageEvent.Stage.AFTER_CUTOUT_BLOCKS)return "cutout_blocks";if(s==RenderLevelStageEvent.Stage.AFTER_ENTITIES)return "entities";if(s==RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)return "block_entities";if(s==RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS)return "translucent_blocks";if(s==RenderLevelStageEvent.Stage.AFTER_TRIPWIRE_BLOCKS)return "tripwire_blocks";if(s==RenderLevelStageEvent.Stage.AFTER_PARTICLES)return "particles";if(s==RenderLevelStageEvent.Stage.AFTER_WEATHER)return "weather";return "custom_stage";}
 @SubscribeEvent(priority=EventPriority.LOWEST) public static void guiPre(RenderGuiEvent.Pre e){if(active()){abandon(hud);hud=begin("hud:forge_gui_event_window");}}
 @SubscribeEvent(priority=EventPriority.HIGHEST) public static void guiPost(RenderGuiEvent.Post e){if(active()){end(hud);hud=null;}}
 @SubscribeEvent(priority=EventPriority.LOWEST) public static void overlayPre(RenderGuiOverlayEvent.Pre e){if(!active())return;String key=e.getOverlay().id().toString();abandon(overlays.remove(key));Bracket b=begin("overlay_id:"+key);if(b!=null){
   long cost=System.nanoTime();stats.observeOverlay(b.label(),e.getOverlay().id().getNamespace(),e.getOverlay().overlay().getClass().getName());stats.probeCost(System.nanoTime()-cost);overlays.put(key,b);
 }}
 @SubscribeEvent(priority=EventPriority.HIGHEST) public static void overlayPost(RenderGuiOverlayEvent.Post e){if(active())end(overlays.remove(e.getOverlay().id().toString()));}
 public static void shaderBegin(String name){if(!active())return;String label="post_chain:"+(name==null?"unknown":name);if(shaders.size()>=FRAME_BRACKET_CAP){shaderOverflow++;stats.unmatched();return;}shaders.push(new ShaderFrame(label,begin(label)));}
 public static void shaderEnd(String name){if(!active())return;if(shaderOverflow>0){shaderOverflow--;return;}if(shaders.isEmpty())return;String expected="post_chain:"+(name==null?"unknown":name);ShaderFrame b=shaders.peek();if(b.label().equals(expected)){shaders.pop();end(b.bracket());}}
}
