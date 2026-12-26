package fr.eri.eripulse.core;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.sun.management.OperatingSystemMXBean;
import java.lang.management.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Process and logical-side measurements. No network, heap dump, or global JVM configuration mutation. */
public final class PulseCapture implements AutoCloseable {
    private static final Gson JSON = new GsonBuilder().serializeNulls().setPrettyPrinting().create();
    private final String side;
    private final Path directory;
    private final Consumer<String> logger;
    private final ScheduledExecutorService executor;
    private final AtomicBoolean stopping = new AtomicBoolean();
    private final long origin = System.nanoTime();
    private final Instant utc = Instant.now();
    private final UUID id = UUID.randomUUID();
    private final LatencyWindow tick = new LatencyWindow(4096);
    private final LatencyWindow frame = new LatencyWindow(16384);
    private final LatencyWindow render = new LatencyWindow(16384);
    private final List<Map<String,Object>> samples = new ArrayList<>();
    private final List<String> errors = new ArrayList<>();
    private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    private final Map<Long,Long> previousCpu = new HashMap<>();
    private final Map<Long,Long> previousAlloc = new HashMap<>();
    private long lastSample = origin;
    private long previousFrame = 0;
    private volatile Path result;
    private volatile boolean finished;

    public PulseCapture(String side, Path directory, int seconds, Consumer<String> logger) {
        if (!Set.of("CLIENT","SERVER").contains(side) || seconds<10 || seconds>300) throw new IllegalArgumentException("side/duration");
        this.side=side; this.directory=directory; this.logger=logger;
        executor=Executors.newSingleThreadScheduledExecutor(r -> { Thread t=new Thread(r,"EriPulse-"+side); t.setDaemon(true); return t; });
        executor.scheduleWithFixedDelay(this::safeSample, 1, 1, TimeUnit.SECONDS);
        executor.schedule(this::close, seconds, TimeUnit.SECONDS);
    }
    public boolean active() { return !stopping.get(); }
    public boolean finished() { return finished; }
    public Path result() { return result; }
    public void addTick(long duration) { if(active()) tick.add(duration); }
    public synchronized void frameStart(long now) {
        if(active() && previousFrame != 0 && now >= previousFrame) frame.add(now-previousFrame);
        previousFrame=now;
    }
    public void addRender(long duration) { if(active()) render.add(duration); }
    private void safeSample() {
        if (!active()) return;
        try { sample(); }
        catch (RuntimeException ex) { if(errors.size()<32) errors.add(ex.getClass().getName()); }
    }
    private static Map<String,Object> row(Object... pairs) {
        Map<String,Object> m = new LinkedHashMap<>();
        for(int i=0;i<pairs.length;i+=2) m.put((String)pairs[i],pairs[i+1]);
        return m;
    }
    private static Double load(double x) { return x>=0 && Double.isFinite(x) ? x : null; }
    private static Long delta(long current, Long previous) { return current>=0 && previous!=null && previous>=0 && current>=previous ? current-previous : null; }
    private void sample() {
        if(samples.size()>=301) return;
        long now=System.nanoTime();
        long interval=now-lastSample;
        var mem=ManagementFactory.getMemoryMXBean();
        var os=ManagementFactory.getOperatingSystemMXBean();
        Map<String,Object> osData=row("processors",os.getAvailableProcessors());
        if(os instanceof OperatingSystemMXBean ext) {
            osData.put("processCpuFraction",load(ext.getProcessCpuLoad()));
            osData.put("systemCpuFraction",load(ext.getCpuLoad()));
            osData.put("processCpuNs",ext.getProcessCpuTime()>=0 ? ext.getProcessCpuTime():null);
            osData.put("totalPhysicalBytes",ext.getTotalMemorySize()>=0?ext.getTotalMemorySize():null);
            osData.put("freePhysicalBytes",ext.getFreeMemorySize()>=0?ext.getFreeMemorySize():null);
        }
        List<Map<String,Object>> gc=new ArrayList<>();
        for(var bean:ManagementFactory.getGarbageCollectorMXBeans())
            gc.add(row("name",bean.getName(),"countTotal",bean.getCollectionCount(),"timeMsTotal",bean.getCollectionTime()));
        long[] all=threads.getAllThreadIds();
        // Hard cap on stack retrieval; report truncation. No config setter changes other profilers.
        long[] ids=Arrays.copyOf(all, Math.min(256,all.length));
        ThreadInfo[] infos=threads.getThreadInfo(ids,24);
        List<Map<String,Object>> threadRows=new ArrayList<>();
        Map<Long,Long> nextCpu=new HashMap<>(), nextAlloc=new HashMap<>();
        boolean cpu=threads.isThreadCpuTimeSupported() && threads.isThreadCpuTimeEnabled();
        com.sun.management.ThreadMXBean extended=threads instanceof com.sun.management.ThreadMXBean e ? e:null;
        boolean alloc=extended!=null && extended.isThreadAllocatedMemorySupported() && extended.isThreadAllocatedMemoryEnabled();
        for(ThreadInfo info:infos) {
            if(info==null) continue;
            long tid=info.getThreadId();
            long c=cpu?threads.getThreadCpuTime(tid):-1, a=alloc?extended.getThreadAllocatedBytes(tid):-1;
            nextCpu.put(tid,c); nextAlloc.put(tid,a);
            List<String> stack=new ArrayList<>();
            for(StackTraceElement e:info.getStackTrace()) stack.add(e.getClassName()+"#"+e.getMethodName()+":"+e.getLineNumber());
            // Thread names can contain user input. Do not include arbitrary names.
            String label=info.getThreadName().equals("Server thread")?"SERVER_MAIN":info.getThreadName().equals("Render thread")?"RENDER_MAIN": info.getThreadName().startsWith("EriPulse-")?"PROFILER":"OTHER";
            threadRows.add(row("id",tid,"role",label,"state",info.getThreadState().name(),"cpuDeltaNs",delta(c,previousCpu.get(tid)),
                "allocatedDeltaBytes",delta(a,previousAlloc.get(tid)),"stackSample",stack));
        }
        previousCpu.clear(); previousCpu.putAll(nextCpu); previousAlloc.clear(); previousAlloc.putAll(nextAlloc);
        samples.add(row("atMs",(now-origin)/1e6,"intervalMs",interval/1e6,"system",osData,
            "heapUsedBytes",mem.getHeapMemoryUsage().getUsed(),"heapCommittedBytes",mem.getHeapMemoryUsage().getCommitted(),
            "heapMaxBytes",mem.getHeapMemoryUsage().getMax(),"nonHeapUsedBytes",mem.getNonHeapMemoryUsage().getUsed(),
            "gc",gc,"tickWork",tick.drain(),"frameInterval",frame.drain(),"renderEventWork",render.drain(),
            "threadCount",all.length,"omittedThreads",all.length-ids.length,"threadCpuAvailable",cpu,"threadAllocationAvailable",alloc,
            "threads",threadRows,"collectorWorkMs",(System.nanoTime()-now)/1e6));
        lastSample=now;
    }
    @Override public void close() {
        if(!stopping.compareAndSet(false,true)) return;
        executor.execute(() -> {
            try {
                sample();
                Files.createDirectories(directory);
                Path dest=directory.resolve("eripulse-"+side.toLowerCase(Locale.ROOT)+"-"+id+".json");
                Path temp=directory.resolve(dest.getFileName()+".partial");
                Map<String,Object> report=row("schemaVersion",1,"id",id.toString(),"side",side,"beganUtc",utc.toString(),
                    "durationMs",(System.nanoTime()-origin)/1e6,"minecraft","1.20.1","javaFeature",Runtime.version().feature(),
                    "coverage",row("process","CAPTURED","threadStack","SAMPLED_1HZ","threadAttribution","NOT_ENABLED",
                        "gpu","NOT_ENABLED","network","NOT_ENABLED","world","NOT_ENABLED","jfr","NOT_ENABLED",
                        "tickWork",side.equals("SERVER")?"FORGE_EVENT_WINDOW":"NOT_ENABLED",
                        "frameInterval",side.equals("CLIENT")?"FORGE_RENDER_START_INTERVAL":"NOT_ENABLED"),
                    "notes",List.of("CPU fractions are 0..1. Thread CPU/allocation are counter deltas, not attributed to the sampled stack.",
                        "Wall-clock stack sampling is sparse and not a CPU call graph.", "Integrated client/server share process resource metrics; do not sum them.",
                        "Tick/render values cover Forge event windows, not the complete native GPU or loop.",
                        "Unavailable metrics are null or explicitly flagged; omittedThreads exposes thread cap."),
                    "errors",errors,"samples",samples);
                // Writer runs off game thread. No overwrite of another report.
                Files.writeString(temp,JSON.toJson(report),StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
                try { Files.move(temp,dest,StandardCopyOption.ATOMIC_MOVE); }
                catch(AtomicMoveNotSupportedException e) { Files.move(temp,dest); }
                result=dest; logger.accept("EriPulse report saved: "+dest.getFileName());
            } catch(Exception e) { logger.accept("EriPulse export failed: "+e.getClass().getSimpleName()); }
            finally { finished=true; executor.shutdown(); }
        });
    }
}
