package fr.eri.eripulse.core;
import java.util.ArrayDeque;
/** Per-game-thread balanced invocation brackets. Identity is only held during one
 * tick, never exported, and abandoned calls are explicitly counted, not invented.
 */
public final class WorkTimingBrackets {
 public enum Hook {ENTITY_ROOT,ENTITY_PASSENGER,BLOCK_ENTITY,CHUNK,ROOT_FUNCTION}
 private record Frame(Hook hook,Object identity,WorkTimingRouter.Start start,String type,WorkTiming.Position pos){}
 private static final ThreadLocal<ArrayDeque<Frame>> FRAMES=new ThreadLocal<>();
 private static final int LIMIT=256;
 private WorkTimingBrackets(){}
 public static void begin(Hook hook,Object identity,WorkTimingRouter.Side side,WorkTiming.Kind kind,String type,WorkTiming.Position pos){
  var start=WorkTimingRouter.start(side,kind);if(start==null)return;
  var frames=FRAMES.get();if(frames==null){frames=new ArrayDeque<>();FRAMES.set(frames);}
  if(frames.size()>=LIMIT){WorkTimingRouter.unmatched(start);return;}
  frames.push(new Frame(hook,identity,start,type,pos));
 }
 public static void end(Hook hook,Object identity){
  var frames=FRAMES.get();if(frames==null)return;
  // No matching start (capture began/stopped mid-call or bound reached) must
  // not pop a parent. If a caught exception abandoned a nested call, count it.
  boolean found=false;for(var f:frames)if(f.hook()==hook&&f.identity()==identity){found=true;break;}
  if(!found)return;
  while(!frames.isEmpty()){
   var f=frames.pop();
   if(f.hook()==hook&&f.identity()==identity){WorkTimingRouter.finish(f.start(),f.type(),f.pos());break;}
   WorkTimingRouter.unmatched(f.start());
  }
  if(frames.isEmpty())FRAMES.remove();
 }
 public static void clearThread(){
  var frames=FRAMES.get();if(frames==null)return;
  for(var f:frames)WorkTimingRouter.unmatched(f.start());FRAMES.remove();
 }
}
