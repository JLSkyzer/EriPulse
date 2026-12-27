package fr.eri.eripulse.core;
import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Supplier;

/** Single bounded worker; costly OS probes adapt their cadence and expose their own work. */
public final class AsyncSystemSampler implements AutoCloseable {
 private record Snapshot(String status,Map<String,Object> data,long started,long ended,long sequence,Long cpuNs,Long allocatedBytes,long cpuTotal,long allocationTotal,long cpuRows,long allocationRows,long nextDelayNs){}
 private final ScheduledThreadPoolExecutor worker;
 private final Supplier<Supplier<Map<String,Object>>> factory;
 private final long baseDelayNs;
 private Supplier<Map<String,Object>> provider;
 private final AtomicBoolean closed=new AtomicBoolean();
 private volatile Snapshot latest=new Snapshot("NOT_SAMPLED",null,0,0,0,null,null,0,0,0,0,0);
 private volatile boolean inFlight;
 public AsyncSystemSampler(String side,int seconds,Supplier<Supplier<Map<String,Object>>> factory){
  if(seconds<1||seconds>30)throw new IllegalArgumentException("cadence");
  this.factory=Objects.requireNonNull(factory);baseDelayNs=TimeUnit.SECONDS.toNanos(seconds);
  worker=new ScheduledThreadPoolExecutor(1,r->{Thread t=new Thread(r,"EriPulse-OS-"+side);t.setDaemon(true);return t;});
  worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);worker.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);worker.setRemoveOnCancelPolicy(true);
  worker.schedule(this::sample,0,TimeUnit.NANOSECONDS);
 }
 /** Keep scheduling delay >= base; aim <=8% of one core and <=20% wall duty, capped at 60s. */
 static long recommendedDelayNs(long base,long wall,Long cpu){
  double byCpu=cpu==null?0:Math.max(0,cpu/0.08-wall);double byWall=Math.max(0,wall*4.0);
  return (long)Math.min(TimeUnit.SECONDS.toNanos(60),Math.max(base,Math.max(byCpu,byWall)));
 }
 private static Long delta(long before,long after){return before>=0&&after>=before?after-before:null;}
 private static long cpu(){try{var b=ManagementFactory.getThreadMXBean();return b.isCurrentThreadCpuTimeSupported()&&b.isThreadCpuTimeEnabled()?b.getCurrentThreadCpuTime():-1;}catch(RuntimeException|LinkageError e){return -1;}}
 private static long allocated(){try{var b=ManagementFactory.getThreadMXBean();return b instanceof com.sun.management.ThreadMXBean c&&c.isThreadAllocatedMemorySupported()&&c.isThreadAllocatedMemoryEnabled()?c.getThreadAllocatedBytes(Thread.currentThread().getId()):-1;}catch(RuntimeException|LinkageError e){return -1;}}
 private static long add(long a,Long b){return b==null?a:a>Long.MAX_VALUE-b?Long.MAX_VALUE:a+b;}
 private void sample(){
  if(closed.get())return;inFlight=true;long start=System.nanoTime(),beforeCpu=cpu(),beforeAlloc=allocated();
  Map<String,Object> data=null;String status="OSHI_ACTIVE";boolean ok=false;
  try{if(provider==null)provider=factory.get();data=Objects.requireNonNull(provider.get());ok=true;}
  catch(RuntimeException|LinkageError ex){status="UNAVAILABLE_"+ex.getClass().getSimpleName();}
  finally{
   long end=System.nanoTime();Long c=delta(beforeCpu,cpu()),a=delta(beforeAlloc,allocated());long delay=recommendedDelayNs(baseDelayNs,end-start,c);Snapshot old=latest;
   if(!closed.get())latest=new Snapshot(status,data,start,end,old.sequence+1,c,a,add(old.cpuTotal,c),add(old.allocationTotal,a),old.cpuRows+(c==null?0:1),old.allocationRows+(a==null?0:1),delay);
   inFlight=false;
   if(!ok)worker.shutdown();else if(!closed.get())try{worker.schedule(this::sample,delay,TimeUnit.NANOSECONDS);}catch(RejectedExecutionException ignored){}
  }
 }
 public Map<String,Object> observation(long origin){
  Snapshot s=latest;boolean busy=inFlight;Map<String,Object> result=new LinkedHashMap<>();
  result.put("status",s.data==null&&busy?(closed.get()?"IN_FLIGHT_AT_STOP":"SAMPLING"):s.status);
  result.put("sampleStartedAtMs",s.started==0?null:(s.started-origin)/1e6);result.put("sampleAtMs",s.ended==0?null:(s.ended-origin)/1e6);
  result.put("workerCostMs",s.started==0?null:(s.ended-s.started)/1e6);result.put("workerCpuNs",s.cpuNs);result.put("workerAllocatedBytes",s.allocatedBytes);
  result.put("workerCpuNsTotal",s.cpuRows==0?null:s.cpuTotal);result.put("workerAllocatedBytesTotal",s.allocationRows==0?null:s.allocationTotal);
  result.put("workerCpuMeasuredRows",s.cpuRows);result.put("workerAllocationMeasuredRows",s.allocationRows);
  result.put("nextDelayMs",s.sequence==0?null:s.nextDelayNs/1e6);result.put("cadenceStrategy","ADAPTIVE_BOUNDED_CPU_AND_WALL_DUTY");
  result.put("sampleSequence",s.sequence);result.put("inFlight",busy);result.put("data",s.data);return result;
 }
 @Override public void close(){if(closed.compareAndSet(false,true))worker.shutdownNow();}
}
