package fr.eri.eripulse.core;

import jdk.jfr.*;
import jdk.jfr.consumer.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;

/** One explicitly requested, process-wide JFR recording; export only allowlisted scalar/stack fields. */
public final class DeepRecording implements AutoCloseable {
    private static final int MAX_EVENTS=250_000, MAX_HOTSPOTS=4096, MAX_TIMELINE=4096, MAX_FRAMES=16, MAX_DETAILS=1024;
    private static final long MAX_JFR_BYTES=32L*1024*1024;
    private static final Set<String> SAMPLES=Set.of("jdk.ExecutionSample","jdk.NativeMethodSample");
    private static final Set<String> BYTES=Set.of("jdk.FileRead","jdk.FileWrite","jdk.SocketRead","jdk.SocketWrite","jdk.ObjectAllocationSample");
    private static final List<String> REQUESTED=List.of("jdk.ExecutionSample","jdk.NativeMethodSample","jdk.ObjectAllocationSample",
        "jdk.JavaMonitorEnter","jdk.ThreadPark","jdk.ThreadSleep","jdk.GarbageCollection","jdk.GCPhasePause","jdk.FileRead","jdk.FileWrite","jdk.SocketRead","jdk.SocketWrite");
    private final Recording recording;
    private final Instant origin;
    private final Set<String> enabled=new TreeSet<>();
    private final List<String> unsupported=new ArrayList<>();
    private final ModOriginIndex origins;
    private final Instant started;
    private boolean closed;
    public DeepRecording(Instant origin,int seconds,ModOriginIndex origins){
        if(seconds<10||seconds>300)throw new IllegalArgumentException("duration");
        this.origin=Objects.requireNonNull(origin);this.origins=Objects.requireNonNull(origins);
        var available=new HashSet<String>();
        for(var t:FlightRecorder.getFlightRecorder().getEventTypes())available.add(t.getName());
        recording=new Recording();
        try {
            recording.setName("EriPulse deep diagnostic");
            recording.setToDisk(true);
            recording.setMaxSize(MAX_JFR_BYTES);
            recording.setMaxAge(Duration.ofSeconds(seconds+5L));
            for(String type:REQUESTED){
                if(!available.contains(type)){unsupported.add(type);continue;}
                var settings=recording.enable(type).withStackTrace();
                if(SAMPLES.contains(type))settings.withPeriod(Duration.ofMillis(20));
                else if(type.equals("jdk.ObjectAllocationSample"))settings.with("throttle","150/s");
                else if(!type.equals("jdk.GarbageCollection")&&!type.equals("jdk.GCPhasePause"))settings.withThreshold(Duration.ofMillis(2));
                enabled.add(type);
            }
            recording.start();started=recording.getStartTime();
        }catch(RuntimeException ex){recording.close();throw ex;}
    }
    private static final class Agg {
        long count, totalNs, maxNs, bytes;
        Long firstMs,lastMs;
        void add(long at,long dur,long byteCount) {
            count++;totalNs=saturatingAdd(totalNs,dur);maxNs=Math.max(maxNs,dur);bytes=saturatingAdd(bytes,byteCount);
            firstMs=firstMs==null?at:Math.min(firstMs,at);lastMs=lastMs==null?at:Math.max(lastMs,at);
        }
        Map<String,Object> row(){return map("count",count,"durationNsSum",totalNs,"durationNsMax",maxNs,"bytesOrAllocationWeightSum",bytes,"firstAtMs",firstMs,"lastAtMs",lastMs);}
    }
    private static long saturatingAdd(long a,long b){if(b<=0)return a;return a>Long.MAX_VALUE-b?Long.MAX_VALUE:a+b;}
    private static Map<String,Object> map(Object... args){
        Map<String,Object> m=new LinkedHashMap<>();for(int i=0;i<args.length;i+=2)m.put((String)args[i],args[i+1]);return m;
    }
    private record HotKey(String type,String frame,ModOriginIndex.Origin origin) {}
    private record Bucket(String type,long seconds) {}
    private static String safeFrame(RecordedFrame f){
        var m=f.getMethod(); if(m==null||m.getType()==null)return "<unknown>";
        String n=m.getType().getName()+"#"+m.getName()+":"+f.getLineNumber();
        return n.length()>256?n.substring(0,256):n;
    }
    private static String safeClass(RecordedFrame f){var m=f.getMethod();return m==null||m.getType()==null?null:m.getType().getName();}
    private static long byteCount(RecordedEvent event,String type){
        String field=switch(type){
            case "jdk.ObjectAllocationSample" -> "weight";
            case "jdk.FileRead","jdk.SocketRead" -> "bytesRead";
            case "jdk.FileWrite","jdk.SocketWrite" -> "bytesWritten";
            default -> null;
        };
        if(field==null||!event.hasField(field))return 0;
        try{return Math.max(0,event.getLong(field));}catch(RuntimeException ex){return 0;}
    }
    private static String role(RecordedEvent e){
        RecordedThread t=null;
        try{
            if(e.hasField("sampledThread"))t=e.getThread("sampledThread");
            else t=e.getThread();
        }catch(RuntimeException ignored){}
        if(t==null)return "UNKNOWN";
        String n=t.getJavaName();
        return "Server thread".equals(n)?"SERVER_MAIN":"Render thread".equals(n)?"RENDER_MAIN":n!=null&&n.startsWith("EriPulse-")?"PROFILER":"OTHER";
    }
    /** Caller passes unique owned temp file; raw binary is never retained in the report. */
    public Map<String,Object> finish(Path temp) throws java.io.IOException {
        if(closed)throw new IllegalStateException("closed");
        boolean owned=false;
        try {
            recording.stop();
            // The UUID filename is reserved by CREATE_NEW. Never overwrite another report.
            Files.createFile(temp);owned=true;
            recording.dump(temp);
            long rawBytes=Files.size(temp);
            Map<String,Agg> totals=new TreeMap<>();
            Map<HotKey,Agg> hotspots=new HashMap<>();
            Map<Bucket,Agg> timeline=new HashMap<>();
            List<Map<String,Object>> details=new ArrayList<>();
            JfrStackEvidence stackEvidence=new JfrStackEvidence();
            long eventCount=0, droppedHot=0,droppedTime=0,droppedDetail=0,unexpected=0;
            boolean capped=false;
            try(var input=new RecordingFile(temp)){
                while(input.hasMoreEvents()){
                    if(eventCount>=MAX_EVENTS){capped=true;break;}
                    var e=input.readEvent();String type=e.getEventType().getName();
                    if(!enabled.contains(type)){unexpected++;continue;}
                    eventCount++;
                    long at=Duration.between(origin,e.getStartTime()).toMillis();
                    long duration=Math.max(0,e.getDuration().toNanos());
                    long bytes=BYTES.contains(type)?byteCount(e,type):0;
                    totals.computeIfAbsent(type,k->new Agg()).add(at,duration,bytes);
                    var bucket=new Bucket(type,Math.floorDiv(at,1000));
                    if(timeline.size()<MAX_TIMELINE||timeline.containsKey(bucket))timeline.computeIfAbsent(bucket,k->new Agg()).add(at,duration,bytes);else droppedTime++;
                    var trace=e.getStackTrace();List<String> stack=new ArrayList<>();
                    if(trace!=null&&!trace.getFrames().isEmpty()){
                        var frames=trace.getFrames();var leaf=frames.get(0);
                        var key=new HotKey(type,safeFrame(leaf),origins.resolve(safeClass(leaf)));
                        if(hotspots.size()<MAX_HOTSPOTS||hotspots.containsKey(key))hotspots.computeIfAbsent(key,k->new Agg()).add(at,duration,bytes);else droppedHot++;
                        List<JfrStackEvidence.Frame> retained=new ArrayList<>(Math.min(MAX_FRAMES,frames.size()));
                        for(int i=0;i<Math.min(MAX_FRAMES,frames.size());i++){var f=frames.get(i);String name=safeFrame(f);retained.add(new JfrStackEvidence.Frame(name,origins.resolve(safeClass(f))));if(details.size()<MAX_DETAILS)stack.add(name);}
                        stackEvidence.observeRetained(type,role(e),retained,frames.size(),trace.isTruncated(),at,duration,bytes);
                    }else stackEvidence.observeRetained(type,role(e),List.of(),0,trace!=null&&trace.isTruncated(),at,duration,bytes);
                    // Capture a subset of high-duration events with evidence; do not dump all raw fields.
                    if(!SAMPLES.contains(type)&&!type.equals("jdk.ObjectAllocationSample")&&duration>=2_000_000){
                        if(details.size()<MAX_DETAILS)details.add(map("type",type,"atMs",at,"durationNs",duration,"bytes",bytes,"role",role(e),"stack",stack));else droppedDetail++;
                    }
                }
            }
            List<Map<String,Object>> totalRows=new ArrayList<>(),hotRows=new ArrayList<>(),timeRows=new ArrayList<>();
            totals.forEach((type,agg)->totalRows.add(map("type",type,"metrics",agg.row())));
            hotspots.entrySet().stream().sorted(Comparator.<Map.Entry<HotKey,Agg>>comparingLong(x->x.getValue().count).reversed().thenComparing(x->x.getKey().type).thenComparing(x->x.getKey().frame))
                .forEach(x->hotRows.add(map("type",x.getKey().type,"leaf",x.getKey().frame,"origin",x.getKey().origin,"metrics",x.getValue().row())));
            timeline.entrySet().stream().sorted(Comparator.<Map.Entry<Bucket,Agg>>comparingLong(x->x.getKey().seconds).thenComparing(x->x.getKey().type))
                .forEach(x->timeRows.add(map("type",x.getKey().type,"bucketSecond",x.getKey().seconds,"metrics",x.getValue().row())));
            Map<String,Object> evidence=stackEvidence.report();
            long evidenceBytes=new com.google.gson.Gson().toJson(evidence).getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
            if(evidenceBytes>8L*1024*1024){evidence=new LinkedHashMap<>(evidence);evidence.put("status","UNAVAILABLE_BYTE_BUDGET");evidence.put("omittedEvidenceBytes",evidenceBytes);evidence.put("inclusiveHotspots",List.of());evidence.put("candidateCallerHotspots",List.of());evidence.put("sampledCallStacks",List.of());}
            return map("status","CAPTURED","scope","JVM_PROCESS_SHARED_CLIENT_SERVER","startedUtc",started.toString(),"stoppedUtc",recording.getStopTime().toString(),
                "rawBytesTemporary",rawBytes,"maxRecordingBytes",MAX_JFR_BYTES,"retention","BOUNDED_JFR_REPOSITORY_MAY_EVICT_OLD_CHUNKS",
                "enabledTypes",enabled,"unsupportedTypes",unsupported,"eventCount",eventCount,"eventCapReached",capped,"droppedHotspotEvents",droppedHot,
                "droppedTimelineEvents",droppedTime,"droppedDetails",droppedDetail,"ignoredEventTypes",unexpected,"origins",origins.coverage(),
                "totals",totalRows,"leafHotspots",hotRows,"timeline",timeRows,"durationEvents",details,"stackEvidence",evidence,
                "notes",List.of("ExecutionSample/NativeMethodSample are statistical counts, not exact CPU durations.",
                    "Duration sums may overlap threads or nested GC phases and are not additive wall time.",
                    "ObjectAllocationSample weight is sampled allocation estimate, not exact retained memory.",
                    "File/socket path, hostname, addresses, payload, arbitrary thread names and raw metadata are not exported.",
                    "Leaf class attribution from declared archive entries is evidence, not proof of causal ownership or mixin origin."));
        }finally{
            try{close();}finally{if(owned)Files.deleteIfExists(temp);}
        }
    }
    @Override public void close(){if(!closed){closed=true;recording.close();}}
}
