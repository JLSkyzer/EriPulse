package fr.eri.eripulse.core;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/** A bounded single worker for slow OS calls; never delays the JVM sampler or game threads. */
public final class AsyncSystemSampler implements AutoCloseable {
 private record Snapshot(String status,Map<String,Object> data,long started,long ended,long sequence){}
 private final ScheduledThreadPoolExecutor worker;
 private final Supplier<Supplier<Map<String,Object>>> factory;
 private Supplier<Map<String,Object>> provider;
 private final AtomicBoolean closed=new AtomicBoolean();
 private volatile Snapshot latest=new Snapshot("NOT_SAMPLED",null,0,0,0);
 private volatile boolean inFlight;
 public AsyncSystemSampler(String side,int seconds,Supplier<Supplier<Map<String,Object>>> factory){
  if(seconds<1||seconds>30)throw new IllegalArgumentException("cadence");
  this.factory=Objects.requireNonNull(factory);
  worker=new ScheduledThreadPoolExecutor(1,r->{Thread t=new Thread(r,"EriPulse-OS-"+side);t.setDaemon(true);return t;});
  worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);worker.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);worker.setRemoveOnCancelPolicy(true);
  worker.scheduleWithFixedDelay(this::sample,0,seconds,TimeUnit.SECONDS);
 }
 private void sample(){
  if(closed.get())return;inFlight=true;long start=System.nanoTime();
  try{
   if(provider==null)provider=factory.get();
   Map<String,Object> data=Objects.requireNonNull(provider.get());
   if(!closed.get())latest=new Snapshot("OSHI_ACTIVE",data,start,System.nanoTime(),latest.sequence+1);
  }catch(RuntimeException|LinkageError ex){
   if(!closed.get())latest=new Snapshot("UNAVAILABLE_"+ex.getClass().getSimpleName(),null,start,System.nanoTime(),latest.sequence+1);
   worker.shutdown();
  }finally{inFlight=false;}
 }
 public Map<String,Object> observation(long origin){
  Snapshot s=latest;boolean busy=inFlight;
  Map<String,Object> result=new LinkedHashMap<>();
  result.put("status",s.data==null&&busy?(closed.get()?"IN_FLIGHT_AT_STOP":"SAMPLING"):s.status);
  result.put("sampleStartedAtMs",s.started==0?null:(s.started-origin)/1e6);
  result.put("sampleAtMs",s.ended==0?null:(s.ended-origin)/1e6);
  result.put("workerCostMs",s.started==0?null:(s.ended-s.started)/1e6);
  result.put("sampleSequence",s.sequence);result.put("inFlight",busy);result.put("data",s.data);
  return result;
 }
 @Override public void close(){if(closed.compareAndSet(false,true))worker.shutdownNow();}
}