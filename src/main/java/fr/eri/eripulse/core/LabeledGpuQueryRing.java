package fr.eri.eripulse.core;

import java.util.*;
import java.util.function.BiConsumer;

/** Bounded asynchronous labeled timestamp pairs, including nested intervals. All GL calls stay on the render thread. */
public final class LabeledGpuQueryRing implements AutoCloseable {
 public record Counts(long issued,long completed,long missedBusy,long invalid,long discardedIssued,long discardedOpen,int open,int pending){}
 public record Token(int slot,long generation){}
 private static final class Slot {int start,end;long generation;String label;boolean open,waiting;}
 private final GpuQueryRing.Backend backend;private final Slot[] slots;private int cursor;private long generation,issued,completed,busy,invalid,discardedIssued,discardedOpen;private boolean closed;
 public LabeledGpuQueryRing(GpuQueryRing.Backend backend,int capacity){this.backend=Objects.requireNonNull(backend);if(capacity<2||capacity>64)throw new IllegalArgumentException("capacity");slots=new Slot[capacity];try{for(int i=0;i<capacity;i++){Slot s=new Slot();slots[i]=s;s.start=backend.create();s.end=backend.create();if(s.start<=0||s.end<=0)throw new IllegalStateException("query allocation");}}catch(RuntimeException|Error e){close();throw e;}}
 public Token begin(String label){if(closed)return null;Objects.requireNonNull(label);if(label.length()>256)throw new IllegalArgumentException("label");for(int k=0;k<slots.length;k++){int i=(cursor+k)%slots.length;Slot s=slots[i];if(s.open||s.waiting)continue;backend.timestamp(s.start);s.open=true;s.label=label;s.generation=++generation;cursor=(i+1)%slots.length;return new Token(i,s.generation);}busy++;return null;}
 public void end(Token token){if(closed||token==null)return;Slot s=checked(token);if(s==null)return;backend.timestamp(s.end);s.open=false;s.waiting=true;issued++;}
 /** An unmatched bracket may leave a timestamp pending; never reuse it until a matching end timestamp becomes ready. */
 public void abandon(Token token){if(closed||token==null)return;Slot s=checked(token);if(s==null)return;s.label=null;backend.timestamp(s.end);s.open=false;s.waiting=true;issued++;}
 private Slot checked(Token token){if(token.slot()<0||token.slot()>=slots.length)return null;Slot s=slots[token.slot()];return s.open&&s.generation==token.generation()?s:null;}
 public void poll(BiConsumer<String,Long> sink){if(closed)return;for(Slot s:slots){if(!s.waiting||!backend.available(s.start)||!backend.available(s.end))continue;long start=backend.resultNs(s.start),end=backend.resultNs(s.end),ns=end-start;String label=s.label;s.waiting=false;s.label=null;if(label==null||ns<0||ns>60_000_000_000L){invalid++;continue;}completed++;sink.accept(label,ns);}}
 public Counts counts(){int p=0,o=0;for(Slot s:slots)if(s!=null){if(s.open)o++;if(s.waiting)p++;}return new Counts(issued,completed,busy,invalid,discardedIssued,discardedOpen,o,p);}
 public void abandonContext(){if(closed)return;var c=counts();discardedIssued+=c.pending();discardedOpen+=c.open();closed=true;for(Slot s:slots)if(s!=null){s.open=false;s.waiting=false;s.label=null;}}
 @Override public void close(){if(closed)return;abandonContext();for(Slot s:slots)if(s!=null){if(s.start>0)backend.delete(s.start);if(s.end>0)backend.delete(s.end);}}
}
