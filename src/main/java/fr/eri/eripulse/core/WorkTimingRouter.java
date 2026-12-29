package fr.eri.eripulse.core;
/** Capture generation routing. Locks are held only for accounting, never while
 * running game work. Complete observations and abandoned/in-flight invocations
 * are distinct. Standard captures never create these runs.
 */
public final class WorkTimingRouter {
 public enum Side {CLIENT,SERVER}
 public static final class Run {
  private final long token,originNs;private final Side side;private final WorkTiming timing=new WorkTiming();
  private long started,completed,abandoned,inFlight,stopInFlight;private boolean sealed;
  private final java.util.IdentityHashMap<Object,String> listenerLabels=new java.util.IdentityHashMap<>();
  private Run(long token,Side side,long originNs){this.token=token;this.side=side;this.originNs=originNs;}
  synchronized String listenerLabel(Object key,java.util.function.Supplier<String> resolve){if(sealed)return resolve.get();String known=listenerLabels.get(key);if(known!=null)return known;String label=resolve.get();if(listenerLabels.size()<4096)listenerLabels.put(key,label);return label;}
  synchronized Start start(WorkTiming.Kind kind){
   if(sealed)return null;started++;inFlight++;return new Start(this,kind,System.nanoTime());
  }
  synchronized void finish(Start s,String type,WorkTiming.Position pos,long end){
   if(sealed)return;
   timing.add(s.kind(),type,pos,end-s.startNs(),Math.max(0,(s.startNs()-originNs)/1_000_000));completed++;inFlight--;
  }
  synchronized void unmatched(){
   if(sealed)return;timing.unmatched();abandoned++;inFlight--;
  }
  synchronized void seal(){if(sealed)return;sealed=true;stopInFlight=inFlight;listenerLabels.clear();timing.seal();}
  synchronized Snapshot report(){return new Snapshot(started,completed,abandoned,sealed?stopInFlight:inFlight,timing.snapshot());}
 }
 public record Start(Run run,WorkTiming.Kind kind,long startNs){}
 public record Snapshot(long started,long completed,long abandoned,long inFlightAtStop,WorkTiming.Snapshot timing){}
 private static volatile Run client,server;
 private static long next;
 private WorkTimingRouter(){}
 private static Run current(Side s){return s==Side.SERVER?server:client;}
 public static synchronized Run begin(Side side,long originNs){
  if(current(side)!=null)return null;if(next==Long.MAX_VALUE)throw new IllegalStateException("generation exhausted");
  var run=new Run(++next,side,originNs);if(side==Side.SERVER)server=run;else client=run;return run;
 }
 public static boolean active(Side side){return current(side)!=null;}
 public static String listenerLabel(Side side,Object key,java.util.function.Supplier<String> resolve){var r=current(side);return r==null?resolve.get():r.listenerLabel(key,resolve);}
 public static Start start(Side side,WorkTiming.Kind kind){var r=current(side);return r==null?null:r.start(kind);}
 public static void finish(Start s,String type,WorkTiming.Position pos){if(s!=null)s.run().finish(s,type,pos,System.nanoTime());}
 public static void unmatched(Start s){if(s!=null)s.run().unmatched();}
 public static synchronized void detach(Run r){if(r==null)return;if(current(r.side)==r){if(r.side==Side.SERVER)server=null;else client=null;}r.seal();}
 public static Snapshot end(Run r){if(r==null)return null;detach(r);return r.report();}
}
