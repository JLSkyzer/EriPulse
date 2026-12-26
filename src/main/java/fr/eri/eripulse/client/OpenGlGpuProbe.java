package fr.eri.eripulse.client;
import fr.eri.eripulse.core.GpuQueryRing;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GLCapabilities;
import org.lwjgl.opengl.GL15C;
import org.lwjgl.opengl.GL33C;
import java.util.function.LongConsumer;

/** Actual GPU timestamp duration between render event boundaries, not whole GPU duty cycle or utilization. */
final class OpenGlGpuProbe implements AutoCloseable {
 private final GLCapabilities context;
 private final GpuQueryRing ring;
 private OpenGlGpuProbe(GLCapabilities context){
  this.context=context;
  ring=new GpuQueryRing(new GpuQueryRing.Backend(){
   public int create(){return GL15C.glGenQueries();}
   public void timestamp(int q){GL33C.glQueryCounter(q,GL33C.GL_TIMESTAMP);}
   public boolean available(int q){return GL15C.glGetQueryObjecti(q,GL15C.GL_QUERY_RESULT_AVAILABLE)!=0;}
   public long resultNs(int q){return GL33C.glGetQueryObjectui64(q,GL15C.GL_QUERY_RESULT);}
   public void delete(int q){GL15C.glDeleteQueries(q);}
  },8);
 }
 static OpenGlGpuProbe create(){
  GLCapabilities cap=GL.getCapabilities();
  return cap.OpenGL33?new OpenGlGpuProbe(cap):null;
 }
 boolean sameContext(){try{return GL.getCapabilities()==context;}catch(IllegalStateException ex){return false;}}
 void begin(LongConsumer accept){if(sameContext())ring.begin(accept);else ring.abandonContext();}
 void end(){if(sameContext())ring.end();else ring.abandonContext();}
 GpuQueryRing.Counters counters(){return ring.counters();}
 @Override public void close(){if(sameContext())ring.close();else ring.abandonContext();}
}
