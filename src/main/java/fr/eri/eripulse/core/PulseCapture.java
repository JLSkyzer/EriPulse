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
    private final CaptureReliability reliability=new CaptureReliability();
    private final String side;
    private final Path directory;
    private final Consumer<String> logger;
    private final ScheduledExecutorService executor;
    private final AtomicBoolean stopping = new AtomicBoolean();
    private final long origin = System.nanoTime();
    private final Instant utc = Instant.now();
    private final UUID id = UUID.randomUUID();
    private final LatencyWindow tick = new LatencyWindow(4096);
    private final WorstEventEvidence worstEvents;
    private final CaptureContext context=new CaptureContext();
    private final DimensionTiming dimensionTiming;
    private final LatencyWindow frame = new LatencyWindow(16384);
    private final FrameTailStats frameQuality;
    private final LatencyWindow render = new LatencyWindow(16384);
    private final LatencyWindow gpu = new LatencyWindow(16384);
    private volatile GpuQueryRing.Counters gpuCounters;
    private volatile String gpuStatus="NOT_ENABLED";
    private volatile WorldSnapshot worldSnapshot;
    private final java.util.concurrent.atomic.AtomicLong chunkLoads=new java.util.concurrent.atomic.AtomicLong(),chunkUnloads=new java.util.concurrent.atomic.AtomicLong(),entityJoins=new java.util.concurrent.atomic.AtomicLong(),entityLeaves=new java.util.concurrent.atomic.AtomicLong();
    private final AsyncSystemSampler systemSampler;
    private final MainThreadSampler mainThreadSampler;
    private final PacketCaptureRouter.Run networkRun;
    private final WorkTimingRouter.Run workTimingRun;
    private final AgentCaptureBridge agentBridge;
    private final RenderStageStats renderStageStats;

        private static final AtomicBoolean DEEP_ACTIVE=new AtomicBoolean();
    private static final long SAMPLE_BYTE_BUDGET=32L*1024*1024;
    private final boolean deepRequested,heapRequested;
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
    private long samplerEncodeNs,samplerWriteNs,samplerCpuNs,samplerCpuMeasuredRows,samplerAllocBytes,samplerAllocMeasuredRows;
    private Long deepExportCpuNs,deepExportAllocatedBytes,deepExportWallNs;
    private long stackCharsRemaining=2_000_000;
    private volatile long stopRequestedNs;
    private final List<String> errors = new ArrayList<>();
    private final ThreadMXBean threads = ManagementFactory.getThreadMXBean();
    private final Map<Long,Long> previousCpu = new HashMap<>();
    private final Map<Long,Long> previousAlloc = new HashMap<>();
    private long lastSample = origin;
    private long previousProcessCpu=-1,previousProcessCpuAt;
    private int previousProcessorCount;
    private long previousFrame = 0;
    private volatile Path result;
    private volatile boolean finished;

    public PulseCapture(String side, Path directory, int seconds, Consumer<String> logger) {
                this(side,directory,seconds,logger,false,List::of);
    }
    public PulseCapture(String side, Path directory, int seconds, Consumer<String> logger, boolean deepRequested, Supplier<List<ModOriginIndex.Archive>> archiveSupplier) {this(side,directory,seconds,logger,deepRequested,archiveSupplier,false);}
    public PulseCapture(String side, Path directory, int seconds, Consumer<String> logger, boolean deepRequested, Supplier<List<ModOriginIndex.Archive>> archiveSupplier, boolean heapRequested) {
        if (!Set.of("CLIENT","SERVER").contains(side) || seconds<10 || seconds>300) throw new IllegalArgumentException("side/duration");
        if(heapRequested&&!deepRequested)throw new IllegalArgumentException("heap requires deep");
        this.heapRequested=heapRequested;this.deepRequested=deepRequested;this.requestedSeconds=seconds;this.archiveSupplier=Objects.requireNonNull(archiveSupplier);
        this.side=side; this.directory=directory; this.logger=logger;
        worstEvents=new WorstEventEvidence(origin,side.equals("SERVER")?"FORGE_SERVER_TICK_WINDOW":"FRAME_START_INTERVAL");
        frameQuality=side.equals("CLIENT")?new FrameTailStats():null;
        dimensionTiming=side.equals("SERVER")?new DimensionTiming():null;
        networkRun=PacketCaptureRouter.begin(PacketCaptureRouter.Side.valueOf(side),origin);
        workTimingRun=deepRequested?WorkTimingRouter.begin(WorkTimingRouter.Side.valueOf(side),origin):null;
        agentBridge=deepRequested?new AgentCaptureBridge():null;
        renderStageStats=deepRequested&&side.equals("CLIENT")?new RenderStageStats():null;
                var worker=new ScheduledThreadPoolExecutor(1,r -> { Thread t=new Thread(r,"EriPulse-"+side); t.setDaemon(true); return t; });
        worker.setExecuteExistingDelayedTasksAfterShutdownPolicy(false);worker.setRemoveOnCancelPolicy(true);
        executor=worker;
        systemSampler=new AsyncSystemSampler(side,deepRequested?2:5,()->{var c=new OshiSystemCollector();return c::sample;});
        mainThreadSampler=deepRequested?new MainThreadSampler(side,origin):null;
        executor.execute(this::initialize);
        executor.scheduleWithFixedDelay(this::safeSample, 1, 1, TimeUnit.SECONDS);
        executor.schedule(this::close, seconds, TimeUnit.SECONDS);
    }
    public boolean active() { return !stopping.get(); }
    public boolean finished() { return finished; }
    public Path result() { return result; }
    public void contextMods(java.util.Collection<CaptureContext.ModVersion> mods){if(active())context.mods(mods);}
    public void contextSettings(java.util.Map<String,?> settings){if(active())context.settings(elapsedMs(),settings);}
    public boolean markContext(String label){return active()&&context.mark(elapsedMs(),label);}
    public void observeMainThread(){if(!active())return;if(mainThreadSampler!=null)mainThreadSampler.registerCurrentThread();if(agentBridge!=null)agentBridge.bindIfNeeded();}
    public void addTick(long duration) { long end=System.nanoTime();addTick(end-duration,end); }
    public void addTick(long start,long end) { if(active()&&end>=start){tick.add(end-start);if(side.equals("SERVER"))worstEvents.observe(start,end);} }
    public void addDimensionTick(String id,long duration){if(active()&&dimensionTiming!=null)dimensionTiming.add(id,duration);}
    public void unmatchedDimensionTick(){if(active()&&dimensionTiming!=null)dimensionTiming.unmatched();}
    public synchronized void frameStart(long now) {
        if(active() && previousFrame != 0 && now >= previousFrame){long ns=now-previousFrame;frame.add(ns);if(frameQuality!=null){frameQuality.add(ns);worstEvents.observe(previousFrame,now);}}
        previousFrame=now;
    }
    public RenderStageStats renderStageStats(){return active()?renderStageStats:null;}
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
            writer.name("mode").value(deepRequested?"DEEP":"STANDARD");writer.name("heapRequested").value(heapRequested);writer.name("samples").beginArray();
            if(deepRequested&&!stopping.get()){
                if(!DEEP_ACTIVE.compareAndSet(false,true)){deepUnavailable="PROCESS_DEEP_CAPTURE_BUSY";return;}
                ownsDeep=true;
                try{deep=new DeepRecording(utc,requestedSeconds,ModOriginIndex.scan(archiveSupplier.get()),heapRequested);}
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
    static Double processFraction(long cpu,long oldCpu,long at,long oldAt,int processors,int oldProcessors){
        if(cpu<0||oldCpu<0||cpu<oldCpu||at<=oldAt||processors<=0||processors!=oldProcessors)return null;
        double v=(cpu-oldCpu)/((double)(at-oldAt)*processors);
        return Double.isFinite(v)&&v>=0&&v<=1?v:null;
    }
    static Double systemFraction(Object data){
        if(!(data instanceof Map<?,?> m)||!(m.get("cpuOmitted") instanceof Number n)||n.intValue()!=0
                ||!(m.get("logicalCpuBusyFractions") instanceof List<?> list)||list.isEmpty())return null;
        double total=0;
        for(Object value:list){if(!(value instanceof Number x))return null;double v=x.doubleValue();if(!Double.isFinite(v)||v<0||v>1)return null;total+=v;}
        return total/list.size();
    }
    private static Long delta(long current, Long previous) { return current>=0 && previous!=null && previous>=0 && current>=previous ? current-previous : null; }
    private void sample() throws IOException {
        if(writerBroken||writer==null||samplesWritten>=301) return;
        long now=System.nanoTime();
        long interval=now-lastSample;
        long workerCpuBefore=currentThreadCpu();long workerAllocBefore=currentThreadAllocated();
        var mem=ManagementFactory.getMemoryMXBean();
        var os=ManagementFactory.getOperatingSystemMXBean();
        int processors=os.getAvailableProcessors();
        Map<String,Object> osData=row("processors",processors);
        Map<String,Object> extendedSystem=extendedSystem(now);
        long processCounterDone=System.nanoTime(), memoryDone=processCounterDone;
        if(os instanceof OperatingSystemMXBean ext) {
            long cpuTime=ext.getProcessCpuTime(),cpuAt=System.nanoTime();
            osData.put("processCpuFraction",processFraction(cpuTime,previousProcessCpu,cpuAt,previousProcessCpuAt,processors,previousProcessorCount));
            osData.put("processCpuFractionSource","PROCESS_CPU_NS_DELTA_DIVIDED_BY_WALL_AND_AVAILABLE_PROCESSORS");
            osData.put("processCpuIntervalMs",previousProcessCpuAt>0?(cpuAt-previousProcessCpuAt)/1e6:null);
            osData.put("processCpuNs",cpuTime>=0?cpuTime:null);
            previousProcessCpu=cpuTime;previousProcessCpuAt=cpuAt;previousProcessorCount=processors;
            processCounterDone=System.nanoTime();
            long total=ext.getTotalMemorySize(),free=ext.getFreeMemorySize();
            osData.put("totalPhysicalBytes",total>=0?total:null);osData.put("freePhysicalBytes",free>=0?free:null);
            memoryDone=System.nanoTime();
        }
        osData.put("systemCpuFraction",systemFraction(extendedSystem.get("data")));
        osData.put("systemCpuFractionSource","OSHI_COMPLETE_LOGICAL_CPU_MEAN");
        osData.put("systemCpuSampleAtMs",extendedSystem.get("sampleAtMs"));
        osData.put("systemCpuSampleSequence",extendedSystem.get("sampleSequence"));
        long osDone=System.nanoTime();
        List<Map<String,Object>> gc=new ArrayList<>();
        for(var bean:ManagementFactory.getGarbageCollectorMXBeans())
            gc.add(row("name",bean.getName(),"countTotal",bean.getCollectionCount(),"timeMsTotal",bean.getCollectionTime()));
        long[] all=threads.getAllThreadIds();
        // Hard cap on stack retrieval; report truncation. No config setter changes other profilers.
        long[] ids=Arrays.copyOf(all, Math.min(256,all.length));
        long idsDone=System.nanoTime();
        ThreadInfo[] infos=threads.getThreadInfo(ids,24);
        long infosDone=System.nanoTime();
        List<Map<String,Object>> threadRows=new ArrayList<>();
        Map<Long,Long> nextCpu=new HashMap<>(), nextAlloc=new HashMap<>();
        boolean cpu=threads.isThreadCpuTimeSupported() && threads.isThreadCpuTimeEnabled();
        com.sun.management.ThreadMXBean extended=threads instanceof com.sun.management.ThreadMXBean e ? e:null;
        boolean alloc=extended!=null && extended.isThreadAllocatedMemorySupported() && extended.isThreadAllocatedMemoryEnabled();
        // HotSpot bulk methods preserve the same per-thread counters without repeated MXBean calls.
        long[] cpuValues=cpu&&extended!=null?extended.getThreadCpuTime(ids):null;
        long[] allocValues=alloc?extended.getThreadAllocatedBytes(ids):null;
        long countersDone=System.nanoTime();
        for(int i=0;i<infos.length;i++) {
            ThreadInfo info=infos[i];
            if(info==null) continue;
            long tid=info.getThreadId();
            long c=cpu?(cpuValues==null?threads.getThreadCpuTime(tid):cpuValues[i]):-1, a=alloc?allocValues[i]:-1;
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
        long rowsDone=System.nanoTime();
        Map<String,Object> observation=row("atMs",(now-origin)/1e6,"intervalMs",interval/1e6,"system",osData,
            "heapUsedBytes",mem.getHeapMemoryUsage().getUsed(),"heapCommittedBytes",mem.getHeapMemoryUsage().getCommitted(),
            "heapMaxBytes",mem.getHeapMemoryUsage().getMax(),"nonHeapUsedBytes",mem.getNonHeapMemoryUsage().getUsed(),
            "gc",gc,"tickWork",tick.drain(),"dimensionTickEventWork",dimensionTiming==null?null:dimensionTiming.drain(),"frameInterval",frame.drain(),"renderEventWork",render.drain(),
            "gpuEventWork",gpu.drain(),"gpuStatus",gpuStatus,"gpuCounters",gpuCounters,
            "world",worldSnapshot,"worldEventsTotal",row("chunkLoad",chunkLoads.get(),"chunkUnload",chunkUnloads.get(),"entityJoin",entityJoins.get(),"entityLeave",entityLeaves.get()),
            "extendedSystem",extendedSystem,
            "threadCount",all.length,"omittedThreads",all.length-ids.length,"threadCpuAvailable",cpu,"threadAllocationAvailable",alloc,
            "threads",threadRows,"collectorWorkMs",(System.nanoTime()-now)/1e6,
            "collectorStagesMs",row("osMxBean",(osDone-now)/1e6,"processCounter",(processCounterDone-now)/1e6,"physicalMemory",(memoryDone-processCounterDone)/1e6,"gcAndIds",(idsDone-osDone)/1e6,
                "threadInfo",(infosDone-idsDone)/1e6,"threadCounters",(countersDone-infosDone)/1e6,
                "threadRows",(rowsDone-countersDone)/1e6));
        reliability.observe(observation);
        long encodeBegin=System.nanoTime();
        String encoded=JSON.toJson(observation);long bytes=encoded.getBytes(StandardCharsets.UTF_8).length;
        long encodeEnd=System.nanoTime(); samplerEncodeNs+=encodeEnd-encodeBegin;
        if(sampleBytesUsed+bytes>SAMPLE_BYTE_BUDGET){sampleRowsDroppedForByteBudget++;}else{writer.jsonValue(encoded);sampleBytesUsed+=bytes;samplesWritten++;}
        samplerWriteNs+=System.nanoTime()-encodeEnd;
        if(workerCpuBefore>=0){long after=threads.getCurrentThreadCpuTime();if(after>=workerCpuBefore){samplerCpuNs+=after-workerCpuBefore;samplerCpuMeasuredRows++;}}
        if(workerAllocBefore>=0){long after=currentThreadAllocated();if(after>=workerAllocBefore){samplerAllocBytes+=after-workerAllocBefore;samplerAllocMeasuredRows++;}}
        lastSample=now;
    }
    private long currentThreadCpu(){return threads.isCurrentThreadCpuTimeSupported()&&threads.isThreadCpuTimeEnabled()?threads.getCurrentThreadCpuTime():-1;}
    private long currentThreadAllocated(){return threads instanceof com.sun.management.ThreadMXBean ext&&ext.isThreadAllocatedMemorySupported()&&ext.isThreadAllocatedMemoryEnabled()?ext.getThreadAllocatedBytes(Thread.currentThread().getId()):-1;}
    private static Long measuredDelta(long before,long after){return before>=0&&after>=before?after-before:null;}
    @Override public void close() {
        if(!stopping.compareAndSet(false,true)) return;
        stopRequestedNs=System.nanoTime();if(mainThreadSampler!=null)mainThreadSampler.close();systemSampler.close();PacketCaptureRouter.detach(networkRun);WorkTimingRouter.detach(workTimingRun);if(agentBridge!=null)agentBridge.close();if(renderStageStats!=null)renderStageStats.seal();
        executor.execute(() -> {
            try {
                sample();
                if(writerBroken||writer==null)throw new IOException("report stream unavailable");
                Map<String,Object> agentReport=new LinkedHashMap<>(agentBridge==null?Map.of("status","NOT_REQUESTED"):agentBridge.report());
                Map<String,Object> deepReport=null;
                if(deep!=null){
                    long wall=System.nanoTime(),cpu0=currentThreadCpu(),alloc0=currentThreadAllocated();
                    try{deepReport=deep.finish(directory.resolve("eripulse-"+id+".temporary.jfr"),agentReport,renderStageStats);}
                    catch(Exception ex){deepReport=row("status","UNAVAILABLE","reason",ex.getClass().getSimpleName());}
                    finally{deepExportWallNs=System.nanoTime()-wall;deepExportCpuNs=measuredDelta(cpu0,currentThreadCpu());deepExportAllocatedBytes=measuredDelta(alloc0,currentThreadAllocated());}
                }else if(deepRequested){deepReport=row("status","UNAVAILABLE","reason",deepUnavailable);}
                Map<String,Object> mainThreadReport=mainThreadSampler==null?null:mainThreadSampler.report();
                boolean agentMixinObserved=false,agentListenerObserved=false;if(agentReport.get("rows") instanceof java.util.List<?> rows)for(Object x:rows)if(x instanceof Map<?,?> m){agentMixinObserved|="MIXIN_CALLBACK".equals(m.get("kind"));agentListenerObserved|="EVENT_LISTENER".equals(m.get("kind"));}
                WorkTimingRouter.Snapshot workTimingReport=WorkTimingRouter.end(workTimingRun);boolean listenerObserved=workTimingReport!=null&&workTimingReport.timing().kinds().stream().anyMatch(k->k.kind()==WorkTiming.Kind.EVENT_LISTENER&&k.total().count()>0);
                writer.endArray();writer.name("durationMs").value((stopRequestedNs-origin)/1e6);
                writer.name("exportStartedAtMs").value((System.nanoTime()-origin)/1e6);
                writer.name("frameQuality"); if(frameQuality==null)writer.nullValue();else JSON.toJson(frameQuality.snapshot(),FrameTailStats.Summary.class,writer);
                Map<String,Object> osCost=systemSampler.observation(origin);
                writer.name("samplerCosts");JSON.toJson(row("encodeWallNsTotal",samplerEncodeNs,"writeWallNsTotal",samplerWriteNs,"samplerThreadCpuNsTotal",samplerCpuMeasuredRows>0?samplerCpuNs:null,"samplerCpuMeasuredRows",samplerCpuMeasuredRows,
                    "samplerThreadAllocatedBytesTotal",samplerAllocMeasuredRows>0?samplerAllocBytes:null,"samplerAllocationMeasuredRows",samplerAllocMeasuredRows,"deepExportCpuNs",deepExportCpuNs,"deepExportAllocatedBytes",deepExportAllocatedBytes,"deepExportWallNs",deepExportWallNs,"costScope","MEASURED_WORKER_COST_NOT_TOTAL_JVM_A_B_OVERHEAD",
                    "osWorkerCpuNsTotal",osCost.get("workerCpuNsTotal"),"osWorkerAllocatedBytesTotal",osCost.get("workerAllocatedBytesTotal"),
                    "osWorkerCpuMeasuredRows",osCost.get("workerCpuMeasuredRows"),"osWorkerAllocationMeasuredRows",osCost.get("workerAllocationMeasuredRows"),"osWorkerInFlightAtStop",osCost.get("inFlight")),Map.class,writer);
                writer.name("sampleCount").value(samplesWritten);writer.name("sampleByteBudget").value(SAMPLE_BYTE_BUDGET);
                writer.name("sampleRowsDroppedForByteBudget").value(sampleRowsDroppedForByteBudget);
                writer.name("stackCharacterBudgetRemaining").value(stackCharsRemaining);
                writer.name("coverage");JSON.toJson(row("process","CAPTURED","threadStack","SAMPLED_1HZ_BOUNDED","mainThreadStack",mainThreadReport==null?"NOT_ENABLED":mainThreadReport.get("status"),"threadAttribution",deepReport!=null&&"CAPTURED".equals(deepReport.get("status"))?"JFR_DECLARED_ARCHIVE_CLASS_EVIDENCE":"NOT_ENABLED",
                    "workTiming",!deepRequested?"NOT_REQUESTED":workTimingRun==null?"UNAVAILABLE_SIDE_BUSY":"BOUNDED_COMPLETED_INVOCATION_WALL_TIME",
                    "renderStages",renderStageStats==null?"NOT_REQUESTED_OR_SERVER":"SAMPLED_CLIENT_BOUNDARY_INTERVALS","eventListenerTiming",!deepRequested?"NOT_REQUESTED":agentListenerObserved?"CAPTURED_AGENT_EVENTBUS_DISPATCH":listenerObserved?"CAPTURED_SELECTED_FORGE_TICK_DISPATCH":"NOT_OBSERVED_OR_HOOK_UNAVAILABLE","mixinCallbackTiming",!deepRequested?"NOT_REQUESTED":agentMixinObserved?"CAPTURED_AGENT_MIXIN_CALLBACKS":agentReport.get("status"),
                    "heapHistogram",!heapRequested?"NOT_REQUESTED":deepReport==null||!(deepReport.get("heapHistogram") instanceof Map<?,?> h)?"UNAVAILABLE":h.get("status"),
                    "gpu",gpuStatus,"network",networkRun==null?"UNAVAILABLE_SIDE_BUSY":"BOUNDED_OBJECT_AND_CODEC_OBSERVATIONS","world",worldSnapshot==null?"NOT_ENABLED_OR_NO_SNAPSHOT":"BOUNDED_SERVER_THREAD_SNAPSHOT","extendedSystem",systemSampler.observation(origin).get("status"),"jfr",deepReport==null?"NOT_ENABLED":deepReport.get("status"),
                    "tickWork",side.equals("SERVER")?"FORGE_EVENT_WINDOW":"NOT_ENABLED","dimensionTickEventWork",dimensionTiming==null?"NOT_ENABLED":"FORGE_LEVEL_EVENT_WINDOW_BOUNDED","frameInterval",side.equals("CLIENT")?"FORGE_RENDER_START_INTERVAL":"NOT_ENABLED"),Map.class,writer);
                writer.name("notes");JSON.toJson(List.of("CPU fractions are 0..1; process CPU uses counter delta per available processor; system CPU is the complete asynchronous OSHI logical CPU mean with its own timestamp, not a new value at every window. Thread CPU/allocation deltas are not attributed to the sampled stack.",
                    "Wall-clock stack sampling is sparse and not a CPU call graph.","Integrated client/server share process resource metrics; do not sum them.",
                    "Tick/render values cover Forge event windows, not the complete native GPU or loop.","Dimension work is measured only between observed logical-server LevelTickEvent START and END; a bracket belongs to the window in which it finishes. Not exclusive CPU time or a complete level loop; do not add it to parent tick work. A capture ending mid-bracket omits that unfinished observation; invalid/mismatched/overflow entries are counted when observed.","Unavailable metrics are null or explicitly flagged; omittedThreads exposes thread cap.","GPU timestamp pairs cover only render event boundaries; pending results at stop may be discarded, not driver-wide utilization.","World snapshot counts are bounded and event counters are observed event counts, not a loaded-world census. OSHI process IO is not physical disk throughput."),List.class,writer);
                writer.name("notesFr");JSON.toJson(List.of("CPU : fraction de 0 à 1 ; processus = delta du compteur par processeur disponible ; système = moyenne des cœurs logiques OSHI asynchrone complète, avec horodatage distinct. Les deltas par thread ne sont pas attribués à la pile échantillonnée.",
                    "Les piles espacées ne sont pas un graphe CPU.","Le client et le serveur intégré partagent le processus : ne pas additionner leurs ressources.",
                    "Les durées tick/rendu couvrent la fenêtre d'événement Forge, pas la boucle entière ni le GPU.","Le travail par dimension est mesuré entre les événements LevelTickEvent START et END du serveur logique et attribué à la fenêtre de fin. Ni temps CPU exclusif ni boucle de niveau complète ; ne pas l’ajouter au tick parent. Une observation inachevée à l’arrêt est omise ; les entrées invalides, non appariées ou excédentaires observées sont comptées.","Les données indisponibles sont nulles ou signalées ; omittedThreads décrit le plafond de threads.","Les timestamps GPU couvrent la fenêtre d’événement rendu ; les requêtes en vol à l’arrêt peuvent être abandonnées. Pas une mesure de charge GPU globale.","Le monde est échantillonné et borné ; les événements sont des compteurs observés, pas un recensement. Les E/S processus OSHI ne sont pas un débit disque physique."),List.class,writer);
                writer.name("errors");JSON.toJson(errors,List.class,writer);
                writer.name("network");JSON.toJson(row("status",networkRun==null?"UNAVAILABLE_SIDE_BUSY":"BOUNDED_OBJECT_AND_CODEC_OBSERVATIONS",
                    "wireBytes","UNAVAILABLE","objectSemantics","CONNECTION_METHOD_ENTRIES_NOT_DELIVERY","codecSemantics","SUCCESSFUL_UNCOMPRESSED_PACKET_ID_AND_BODY_BYTES_NOT_WIRE",
                    "snapshot",PacketCaptureRouter.end(networkRun)),Map.class,writer);
                writer.name("renderStages");if(renderStageStats==null)writer.nullValue();else JSON.toJson(renderStageStats.snapshot(),RenderStageStats.Snapshot.class,writer);
                writer.name("workTiming");if(workTimingReport==null)writer.nullValue();else JSON.toJson(workTimingReport,WorkTimingRouter.Snapshot.class,writer);
                writer.name("mainThreadSampling");if(mainThreadSampler==null)writer.nullValue();else JSON.toJson(mainThreadReport,Map.class,writer);
                writer.name("worstEvents");JSON.toJson(worstEvents.report(mainThreadReport),Map.class,writer);
                writer.name("context");JSON.toJson(context.report(),Map.class,writer);
                writer.name("agentInstrumentation");JSON.toJson(agentReport,Map.class,writer);
                writer.name("reliability");JSON.toJson(reliability.report(sampleRowsDroppedForByteBudget,stackCharsRemaining,errors.size(),deepReport,mainThreadReport,deepRequested,agentReport,(stopRequestedNs-origin)/1e6),Map.class,writer);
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