package fr.eri.eripulse.core;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.lang.management.ThreadMXBean;
import java.util.*;
import java.util.concurrent.*;

/**
 * Targeted wall-clock stack observations on the actual thread registered by a Forge callback.
 * A separate worker avoids OSHI and export delaying the target cadence. No JVM flags changed.
 * Data is bounded, no list of other threads, no arbitrary names or stack arguments.
 */
final class MainThreadSampler implements AutoCloseable {
    private static final int DEPTH = 128, MAX_ROWS = 6000, MAX_STACKS = 2048, MAX_CHARS = 2_000_000;
    private static final long PERIOD_NS = TimeUnit.MILLISECONDS.toNanos(100);
    private final long origin;
    private final String role;
    private final ThreadMXBean bean = ManagementFactory.getThreadMXBean();
    private final ScheduledThreadPoolExecutor worker;
    private final Map<List<String>, Integer> stackIds = new HashMap<>();
    private final List<List<String>> stacks = new ArrayList<>();
    private final List<List<Object>> rows = new ArrayList<>();
    private volatile long target = -1;
    private boolean closed, inFlight, inFlightAtStop;
    private long attempts, missing, failures, cappedRows, cappedStacks, depthLimit, frameNamesOmitted, firstNs=-1, lastNs=-1;
    private long workerCpu, workerAlloc, cpuMeasured, allocMeasured, workerWallNs, maxProbeNs;
    private int chars;
    MainThreadSampler(String side,long origin) {
        this.origin=origin;
        this.role=switch(side){case "SERVER" -> "SERVER_MAIN";case "CLIENT" -> "RENDER_MAIN";default -> throw new IllegalArgumentException("side");};
        worker=new ScheduledThreadPoolExecutor(1,r->{Thread t=new Thread(r,"EriPulse-MainStack-"+side);t.setDaemon(true);return t;});
        worker.setRemoveOnCancelPolicy(true);
        worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);
        worker.setContinueExistingPeriodicTasksAfterShutdownPolicy(false);
        worker.scheduleWithFixedDelay(this::sample,PERIOD_NS,PERIOD_NS,TimeUnit.NANOSECONDS);
    }
    void registerCurrentThread(){target=Thread.currentThread().getId();}
    private long cpu(){try{return bean.isCurrentThreadCpuTimeSupported()&&bean.isThreadCpuTimeEnabled()?bean.getCurrentThreadCpuTime():-1;}catch(RuntimeException|LinkageError e){return -1;}}
    private long alloc(){try{return bean instanceof com.sun.management.ThreadMXBean b&&b.isThreadAllocatedMemorySupported()&&b.isThreadAllocatedMemoryEnabled()?b.getThreadAllocatedBytes(Thread.currentThread().getId()):-1;}catch(RuntimeException|LinkageError e){return -1;}}
    private void sample(){
        long id=target;
        synchronized(this){if(closed||id<0)return;inFlight=true;}
        long start=System.nanoTime(),beforeCpu=cpu(),beforeAlloc=alloc();
        ThreadInfo info=null;List<String> frames=null;boolean error=false;int omittedNames=0;
        try{
            info=bean.getThreadInfo(id,DEPTH);
            if(info!=null){
                frames=new ArrayList<>(info.getStackTrace().length);
                for(StackTraceElement f:info.getStackTrace()){
                    String s=f.getClassName()+"#"+f.getMethodName()+":"+f.getLineNumber();
                    if(s.length()>1024){frames.add("<frame name omitted>");omittedNames++;}else frames.add(s);
                }
                frames=List.copyOf(frames);
            }
        }catch(RuntimeException|LinkageError e){error=true;}
        long end=System.nanoTime(),afterCpu=cpu(),afterAlloc=alloc();
        synchronized(this){
            inFlight=false;
            if(closed)return;
            attempts++; if(firstNs<0)firstNs=start;lastNs=start;
            long wall=end-start;workerWallNs+=wall;maxProbeNs=Math.max(maxProbeNs,wall);
            if(beforeCpu>=0&&afterCpu>=beforeCpu){workerCpu+=afterCpu-beforeCpu;cpuMeasured++;}
            if(beforeAlloc>=0&&afterAlloc>=beforeAlloc){workerAlloc+=afterAlloc-beforeAlloc;allocMeasured++;}
            if(error){failures++;return;}
            if(info==null||frames==null){missing++;return;}
            if(frames.size()>=DEPTH)depthLimit++;
            frameNamesOmitted+=omittedNames;
            if(rows.size()>=MAX_ROWS){cappedRows++;return;}
            Integer stack=stackIds.get(frames);
            if(stack==null){
                int size=frames.stream().mapToInt(String::length).sum();
                if(stacks.size()>=MAX_STACKS||chars+size>MAX_CHARS){cappedStacks++;stack=-1;}
                else{stack=stacks.size();stacks.add(frames);stackIds.put(frames,stack);chars+=size;}
            }
            rows.add(List.of((start-origin)/1e6,(end-origin)/1e6,id,info.getThreadState().name(),stack));
        }
    }
    synchronized Map<String,Object> report(){
        Map<String,Object> out=new LinkedHashMap<>();
        out.put("status",target<0?"NO_TARGET_REGISTERED":attempts==0?"NO_OBSERVATIONS":(inFlight||inFlightAtStop)||failures+missing+cappedRows+cappedStacks+depthLimit+frameNamesOmitted>0?"PARTIAL_TARGETED_WALL_STACKS":"CAPTURED_TARGETED_WALL_STACKS");
        out.put("role",role);out.put("requestedPeriodMs",100);out.put("attempts",attempts);out.put("retained",rows.size());out.put("missingThread",missing);out.put("failed",failures);
        out.put("rowsOmitted",cappedRows);out.put("stackBudgetOmitted",cappedStacks);out.put("possiblyDepthLimited",depthLimit);out.put("depthLimit",DEPTH);out.put("frameNamesOmitted",frameNamesOmitted);out.put("inFlightAtStop",closed?inFlightAtStop:inFlight);
        out.put("firstAtMs",firstNs<0?null:(firstNs-origin)/1e6);out.put("lastAtMs",lastNs<0?null:(lastNs-origin)/1e6);
        out.put("effectiveHz",attempts>1&&lastNs>firstNs?(attempts-1)*1e9/(lastNs-firstNs):null);
        out.put("probeWallNsTotal",workerWallNs);out.put("maxProbeNs",maxProbeNs);
        out.put("probeCpuNsTotal",cpuMeasured>0?workerCpu:null);out.put("probeCpuMeasuredRows",cpuMeasured);
        out.put("probeAllocatedBytesTotal",allocMeasured>0?workerAlloc:null);out.put("probeAllocationMeasuredRows",allocMeasured);
        out.put("columns",List.of("startedAtMs","finishedAtMs","threadId","state","stackId"));out.put("stacksLeafFirst",List.copyOf(stacks));out.put("rows",List.copyOf(rows));
        out.put("semantics","Wall-clock ThreadMXBean observations, including waiting threads. Not CPU duration. -1 stack ID indicates explicit budget omission. Probe costs cover stack retrieval and frame string creation only, excluding dictionary/row insertion, worker waiting, and total application overhead.");
        return out;
    }
    @Override public synchronized void close(){if(!closed){inFlightAtStop=inFlight;closed=true;worker.shutdownNow();}}
}
