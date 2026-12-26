package fr.eri.eripulse.core;
import java.util.Objects;
import java.util.function.LongConsumer;

/** Asynchronous timestamp pair ring. The backend is used only on the owning render thread. */
public final class GpuQueryRing implements AutoCloseable {
 public interface Backend {
  int create();
  void timestamp(int query);
  boolean available(int query);
  long resultNs(int query);
  void delete(int query);
 }
 public record Counters(long issued,long completed,long missedBusy,long invalid,long discardedOnClose,int pending){}
 private static final class Slot {int start,end;boolean inFlight;}
 private final Backend backend;
 private final Slot[] ring;
 private int cursor,open=-1;
 private long issued,completed,missedBusy,invalid,discarded;
 private boolean closed;
 public GpuQueryRing(Backend backend,int capacity){
  this.backend=Objects.requireNonNull(backend);
  if(capacity<2||capacity>32)throw new IllegalArgumentException("capacity");
  ring=new Slot[capacity];
  try{for(int i=0;i<capacity;i++){var s=new Slot();ring[i]=s;s.start=backend.create();s.end=backend.create();if(s.start<=0||s.end<=0)throw new IllegalStateException("query allocation");}}
  catch(RuntimeException|Error x){close();throw x;}
 }
 public void poll(LongConsumer sink){
  if(closed)return;
  for(Slot s:ring){
   if(!s.inFlight)continue;
   // Both queries must be available; never fetch a pending timestamp.
   if(!backend.available(s.start)||!backend.available(s.end))continue;
   long start=backend.resultNs(s.start),end=backend.resultNs(s.end);
   s.inFlight=false;
   // Nano timestamps may overflow signed around centuries; reject invalid or implausible windows.
   long duration=end-start;
   if(duration<0||duration>60_000_000_000L){invalid++;continue;}
   completed++;sink.accept(duration);
  }
 }
 public void begin(LongConsumer sink){
  if(closed)return;
  if(open>=0){invalid++;return;}
  poll(sink);
  for(int n=0;n<ring.length;n++){int i=(cursor+n)%ring.length;Slot s=ring[i];if(s.inFlight)continue;backend.timestamp(s.start);open=i;cursor=(i+1)%ring.length;return;}
  missedBusy++;
 }
 public void end(){
  if(closed||open<0)return;
  Slot s=ring[open];backend.timestamp(s.end);s.inFlight=true;issued++;open=-1;
 }
 public Counters counters(){
  int pending=open>=0?1:0;for(Slot s:ring)if(s!=null&&s.inFlight)pending++;
  return new Counters(issued,completed,missedBusy,invalid,discarded,pending);
 }
 /** Context disappeared: no GL calls are valid. Driver owns cleanup of the destroyed context. */
 public void abandonContext(){if(closed)return;discarded+=counters().pending();closed=true;open=-1;for(Slot s:ring)if(s!=null)s.inFlight=false;}
 @Override public void close(){
  if(closed)return;discarded+=counters().pending();closed=true;open=-1;for(Slot s:ring)if(s!=null)s.inFlight=false;
  for(Slot s:ring)if(s!=null){if(s.start>0)backend.delete(s.start);if(s.end>0)backend.delete(s.end);}
 }
}
