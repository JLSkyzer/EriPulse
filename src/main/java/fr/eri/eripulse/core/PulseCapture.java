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
import java.util.function.Supplier;
import com.google.gson.stream.JsonWriter;
import java.io.IOException;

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
    private final FrameTailStats frameQuality;
    private final LatencyWindow render = new LatencyWindow(16384);
    private final LatencyWindow gpu = new LatencyWindow(16384);
    private volatile GpuQueryRing.Counters gpuCounters;
    private volatile String gpuStatus="NOT_ENABLED";
    private volatile WorldSnapshot worldSnapshot;
    private final java.util.concurrent.atomic.AtomicLong chunkLoads=new java.util.concurrent.atomic.AtomicLong(),chunkUnloads=new java.util.concurrent.atomic.AtomicLong(),entityJoins=new java.util.concurrent.atomic.AtomicLong(),entityLeaves=new java.util.concurrent.atomic.AtomicLong();
    private final AsyncSystemSampler systemSampler;

        private static final AtomicBoolean DEEP_ACTIVE=new AtomicBoolean();
    private static final long SAMPLE_BYTE_BUDGET=32L*1024*1024;
    private final boolean deepRequested;
    private final int requestedSeconds;
    private final Supplier<List<ModOriginIndex.Archive>> archiveSupplier;
    private DeepRecording deep;
    private boolean ownsDeep;
    private String deepUnavailable="STOPPED_BEFORE_DEEP_START";
    private JsonWriter writer;
    private Path partial, destination;
    private boolean ownsPartial, writerBroken;
    private long sampleBytesUsed, sampleRowsDroppedForByteBudget;
    private int samplesWritten;
    private long stackCharsRemaining=2_000_000;
    private volatile long stopRequestedNs;
    private final List<String> errors = new ArrayList<>();
    private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    private final Map<Long,Long> previousCpu = new HashMap<>();
    private final Map<Long,Long> previousAlloc = new HashMap<>();
    private long lastSample = origin;
    private long previousFrame = 0;
    private volatile Path result;
    private volatile boolean finished;

    public PulseCapture(String side, Path directory, int seconds, Consumer<String> logger) {
                this(side,directory,seconds,logger,false,List::of);
    }
    public PulseCapture(String side, Path directory, int seconds, Consumer<String> logger, boolean deepRequested, Supplier<List<ModOriginIndex.Archive>> archiveSupplier) {
        if (!Set.of("CLIENT","SERVER").contains(side) || seconds<10 || seconds>300) throw new IllegalArgumentException("side/duration");
        this.deepRequested=deepRequested;this.requestedSeconds=seconds;this.archiveSupplier=Objects.requireNonNull(archiveSupplier);
        this.side=side; this.directory=directory; this.logger=logger;
        frameQuality=side.equals("CLIENT")?new FrameTailStats():null;
                var worker=new ScheduledThreadPoolExecutor(1,r -> { Thread t=new Thread(r,"EriPulse-"+side); t.setDaemon(true); return t; });
        worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);worker.setRemoveOnCancelPolicy(true);
        executor=worker;
        systemSampler=new AsyncSystemSampler(side,deepRequested?2:5,()->{var c=new OshiSystemCollector();return c::sample;});
        executor.execute(this::initialize);
        executor.scheduleWithFixedDelay(this::safeSample, 1, 1, TimeUnit.SECONDS);
        executor.schedule(this::close, seconds, TimeUnit.SECONDS);
    }
    public boolean active() { return !stopping.get(); }
    public boolean finished() { return finished; }
    public Path result() { return result; }
    public void addTick(long duration) { if(active()) tick.add(duration); }
    public synchronized void frameStart(long now) {
        if(active() && previousFrame != 0 && now >= previousFrame){long ns=now-previousFrame;frame.add(ns);if(frameQuality!=null)frameQuality.add(ns);}
        previousFrame=now;
    }
    public void addRender(long duration) { if(active()) render.add(duration); }
    public void addGpu(long duration){if(active())gpu.add(duration);}
    public void gpuObservation(String status,GpuQueryRing.Counters counters){if(active()){gpuStatus=status;gpuCounters=counters;}}
    public long elapsedMs(){return (System.nanoTime()-origin)/1_000_000L;}
    public void world(WorldSnapshot snapshot){if(active())worldSnapshot=snapshot;}
    public void chunkEvent(boolean load){if(active())(load?chunkLoads:chunkUnloads).incrementAndGet();}
    public void entityEvent(boolean join){if(active())(join?entityJoins:entityLeaves).incrementAndGet();}
    private Map<String,Object> extendedSystem(long now){return systemSampler.observation(origin);}

        private void initialize(){
        try {
            Files.createDirectories(directory);
            destination=directory.resolve("eripulse-"+side.toLowerCase(Locale.ROOT)+"-"+id+".json");
            partial=directory.resolve(destination.getFileName()+".partial");
            var out=Files.newBufferedWriter(partial,StandardCharsets.UTF_8,StandardOpenOption.CREATE_NEW,StandardOpenOption.WRITE);
            ownsPartial=true;writer=JSON.newJsonWriter(out);
            writer.beginObject();writer.name("schemaVersion").value(1);writer.name("id").value(id.toString());writer.name("side").value(side);
            writer.name("beganUtc").value(utc.toString());writer.name("minecraft").value("1.20.1");writer.name("javaFeature").value(Runtime.version().feature());
            writer.name("mode").value(deepRequested?"DEEP":"STANDARD");writer.name("samples").beginArray();
            if(deepRequested&&!stopping.get()){
                if(!DEEP_ACTIVE.compareAndSet(false,true)){deepUnavailable="PROCESS_DEEP_CAPTURE_BUSY";return;}
                ownsDeep=true;
                try{deep=new DeepRecording(utc,requestedSeconds,ModOriginIndex.scan(archiveSupplier.get()));}
                catch(RuntimeException|LinkageError ex){deepUnavailable="DEEP_INIT_UNAVAILABLE_"+ex.getClass().getSimpleName();DEEP_ACTIVE.set(false);ownsDeep=false;}
            }
        }catch(Exception ex){writerBroken=true;errors.add(ex.getClass().getSimpleName());}
    }
    private void safeSample() {
        if (!active()) return;
        try { sample(); }
        catch (IOException ex) { writerBroken=true; if(errors.size()<32)errors.add(ex.getClass().getSimpleName()); }
        catch (RuntimeException ex) { if(errors.size()<32) errors.add(ex.getClass().getName()); }
    }
    private static Map<String,Object> row(Object... pairs) {
        Map<String,Object> m = new LinkedHashMap<>();
        for(int i=0;i<pairs.length;i+=2) m.put((String)pairs[i],pairs[i+1]);
        return m;
    }
    private static Double load(double x) { return x>=0 && Double.isFinite(x) ? x : null; }
    private static Long delta(long current, Long previous) { return current>=0 && previous!=null && previous>=0 && current>=previous ? current-previous : null; }
    private void sample() throws IOException {
        if(writerBroken||writer==null||samplesWritten>=301) return;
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
                        int omittedFrames=0;
            for(StackTraceElement e:info.getStackTrace()){
                String value=e.getClassName()+"#"+e.getMethodName()+":"+e.getLineNumber();
                if(value.length()>1024||stackCharsRemaining<value.length()){omittedFrames++;continue;}
                stack.add(value);stackCharsRemaining-=value.length();
            }
            // Thread names can contain user input. Do not include arbitrary names.
            String label=info.getThreadName().equals("Server thread")?"SERVER_MAIN":info.getThreadName().equals("Render thread")?"RENDER_MAIN": info.getThreadName().startsWith("EriPulse-")?"PROFILER":"OTHER";
            threadRows.add(row("id",tid,"role",label,"state",info.getThreadState().name(),"cpuDeltaNs",delta(c,previousCpu.get(tid)),
                "allocatedDeltaBytes",delta(a,previousAlloc.get(tid)),"stackSample",stack,"stackFramesOmitted",omittedFrames));
        }
        previousCpu.clear(); previousCpu.putAll(nextCpu); previousAlloc.clear(); previousAlloc.putAll(nextAlloc);
        Map<String,Object> observation=row("atMs",(now-origin)/1e6,"intervalMs",interval/1e6,"system",osData,
            "heapUsedBytes",mem.getHeapMemoryUsage().getUsed(),"heapCommittedBytes",mem.getHeapMemoryUsage().getCommitted(),
            "heapMaxBytes",mem.getHeapMemoryUsage().getMax(),"nonHeapUsedBytes",mem.getNonHeapMemoryUsage().getUsed(),
            "gc",gc,"tickWork",tick.drain(),"frameInterval",frame.drain(),"renderEventWork",render.drain(),
            "gpuEventWork",gpu.drain(),"gpuStatus",gpuStatus,"gpuCounters",gpuCounters,
            "world",worldSnapshot,"worldEventsTotal",row("chunkLoad",chunkLoads.get(),"chunkUnload",chunkUnloads.get(),"entityJoin",entityJoins.get(),"entityLeave",entityLeaves.get()),
            "extendedSystem",extendedSystem(now),
            "threadCount",all.length,"omittedThreads",all.length-ids.length,"threadCpuAvailable",cpu,"threadAllocationAvailable",alloc,
            "threads",threadRows,"collectorWorkMs",(System.nanoTime()-now)/1e6);
        String encoded=JSON.toJson(observation);long bytes=encoded.getBytes(StandardCharsets.UTF_8).length;
        if(sampleBytesUsed+bytes>SAMPLE_BYTE_BUDGET){sampleRowsDroppedForByteBudget++;}else{writer.jsonValue(encoded);sampleBytesUsed+=bytes;samplesWritten++;}
        lastSample=now;
    }
    @Override public void close() {
        if(!stopping.compareAndSet(false,true)) return;
        stopRequestedNs=System.nanoTime();systemSampler.close();
        executor.execute(() -> {
            try {
                sample();
                if(writerBroken||writer==null)throw new IOException("report stream unavailable");
                Map<String,Object> deepReport=null;
                if(deep!=null){
                    try{deepReport=deep.finish(directory.resolve("eripulse-"+id+".temporary.jfr"));}
                    catch(Exception ex){deepReport=row("status","UNAVAILABLE","reason",ex.getClass().getSimpleName());}
                }else if(deepRequested){deepReport=row("status","UNAVAILABLE","reason",deepUnavailable);}
                writer.endArray();writer.name("durationMs").value((stopRequestedNs-origin)/1e6);
                writer.name("exportStartedAtMs").value((System.nanoTime()-origin)/1e6);
                writer.name("frameQuality"); if(frameQuality==null)writer.nullValue();else JSON.toJson(frameQuality.snapshot(),FrameTailStats.Summary.class,writer);
                writer.name("sampleCount").value(samplesWritten);writer.name("sampleByteBudget").value(SAMPLE_BYTE_BUDGET);
                writer.name("sampleRowsDroppedForByteBudget").value(sampleRowsDroppedForByteBudget);
                writer.name("stackCharacterBudgetRemaining").value(stackCharsRemaining);
                writer.name("coverage");JSON.toJson(row("process","CAPTURED","threadStack","SAMPLED_1HZ_BOUNDED","threadAttribution",deepReport!=null&&"CAPTURED".equals(deepReport.get("status"))?"JFR_DECLARED_ARCHIVE_CLASS_EVIDENCE":"NOT_ENABLED",
                    "gpu",gpuStatus,"network",deepReport!=null&&"CAPTURED".equals(deepReport.get("status"))?"JFR_SOCKET_EVENTS_ONLY":"NOT_ENABLED","world",worldSnapshot==null?"NOT_ENABLED_OR_NO_SNAPSHOT":"BOUNDED_SERVER_THREAD_SNAPSHOT","extendedSystem",systemSampler.observation(origin).get("status"),"jfr",deepReport==null?"NOT_ENABLED":deepReport.get("status"),
                    "tickWork",side.equals("SERVER")?"FORGE_EVENT_WINDOW":"NOT_ENABLED","frameInterval",side.equals("CLIENT")?"FORGE_RENDER_START_INTERVAL":"NOT_ENABLED"),Map.class,writer);
                writer.name("notes");JSON.toJson(List.of("CPU fractions are 0..1. Thread CPU/allocation are counter deltas, not attributed to the sampled stack.",
                    "Wall-clock stack sampling is sparse and not a CPU call graph.","Integrated client/server share process resource metrics; do not sum them.",
                    "Tick/render values cover Forge event windows, not the complete native GPU or loop.","Unavailable metrics are null or explicitly flagged; omittedThreads exposes thread cap.","GPU timestamp pairs cover only render event boundaries; pending results at stop may be discarded, not driver-wide utilization.","World snapshot counts are bounded and event counters are observed event counts, not a loaded-world census. OSHI process IO is not physical disk throughput."),List.class,writer);
                writer.name("notesFr");JSON.toJson(List.of("CPU : fraction de 0 à 1. Les deltas CPU/allocations par thread ne sont pas attribués à la pile échantillonnée.",
                    "Les piles espacées ne sont pas un graphe CPU.","Le client et le serveur intégré partagent le processus : ne pas additionner leurs ressources.",
                    "Les durées tick/rendu couvrent la fenêtre d'événement Forge, pas la boucle entière ni le GPU.","Les données indisponibles sont nulles ou signalées ; omittedThreads décrit le plafond de threads.","Les timestamps GPU couvrent la fenêtre d’événement rendu ; les requêtes en vol à l’arrêt peuvent être abandonnées. Pas une mesure de charge GPU globale.","Le monde est échantillonné et borné ; les événements sont des compteurs observés, pas un recensement. Les E/S processus OSHI ne sont pas un débit disque physique."),List.class,writer);
                writer.name("errors");JSON.toJson(errors,List.class,writer);
                writer.name("deep");if(deepReport==null)writer.nullValue();else JSON.toJson(deepReport,Map.class,writer);
                writer.endObject();writer.close();writer=null;
                try { Files.move(partial,destination,StandardCopyOption.ATOMIC_MOVE); }
                catch(AtomicMoveNotSupportedException e) { Files.move(partial,destination); }
                ownsPartial=false;result=destination;logger.accept("EriPulse report saved: "+destination.getFileName());
            } catch(Exception e) { logger.accept("EriPulse export failed: "+e.getClass().getSimpleName()); }
            finally {
                try{if(deep!=null)deep.close();}catch(RuntimeException ignored){}finally{if(ownsDeep)DEEP_ACTIVE.set(false);}
                if(writer!=null)try{writer.close();}catch(IOException ignored){}
                if(ownsPartial)try{Files.deleteIfExists(partial);}catch(IOException ignored){}
                finished=true;executor.shutdown();
            }
        });
    }
}