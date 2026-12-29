package fr.eri.eripulse.core;

import java.util.*;

/** Capture-quality warnings, not causal attribution. Called by the sampler only. Bounded aggregates. */
final class CaptureReliability {
    private static final double OTHER_BUSY_THRESHOLD=.25;
    private static final double AGENT_PARTIAL_WALL_THRESHOLD=.10;
    private static final long MIB=1024L*1024;
    private long observations, memoryObservations, lowMemoryWindows, zeroMemoryWindows, omittedThreadObservations, omittedStackFrames, latencyDrops;
    private long minFree=Long.MAX_VALUE, lastSequence=-1, otherWindows, possibleOtherBusyWindows, consecutive, maxConsecutive;
    private double maxOther=-1, lastAt=-1, lastOwn=-1, lastCost=-1;
    private int lastProcessors;
    private static Map<?,?> map(Object x){return x instanceof Map<?,?> m?m:Map.of();}
    private static double num(Object x){return x instanceof Number n&&Double.isFinite(n.doubleValue())?n.doubleValue():-1;}
    private static long count(Object x){return x instanceof Number n&&n.longValue()>=0?n.longValue():0;}
    private static double fraction(Object x){double v=num(x);return v>=0&&v<=1?v:-1;}
    private static boolean yes(Object x){return Boolean.TRUE.equals(x);}
    private static long add(long a,long b){return Long.MAX_VALUE-a<b?Long.MAX_VALUE:a+b;}
    void observe(Map<String,Object> row){
        observations++;Map<?,?> sys=map(row.get("system"));double free=num(sys.get("freePhysicalBytes")),total=num(sys.get("totalPhysicalBytes"));
        if(total>0&&free>=0&&free<=total){memoryObservations++;minFree=Math.min(minFree,(long)free);if(free==0)zeroMemoryWindows++;if(free<=Math.min(512*MIB,Math.max(64*MIB,total*.02)))lowMemoryWindows++;}
        omittedThreadObservations=add(omittedThreadObservations,count(row.get("omittedThreads")));
        if(row.get("threads") instanceof List<?> ts)for(Object t:ts)omittedStackFrames=add(omittedStackFrames,count(map(t).get("stackFramesOmitted")));
        for(String k:List.of("tickWork","frameInterval","renderEventWork","gpuEventWork")){Object l=row.get(k);latencyDrops=add(latencyDrops,l instanceof LatencyWindow.Summary s?s.dropped():count(map(l).get("dropped")));}
        Map<?,?> os=map(row.get("extendedSystem")),data=map(os.get("data")),own=map(data.get("ownProcess"));
        double seq=num(os.get("sampleSequence"));if(seq<0||seq<=lastSequence)return;lastSequence=(long)seq;
        double at=num(os.get("sampleAtMs")),cost=num(os.get("workerCostMs")),kernel=num(own.get("osKernelTimeMsTotal")),user=num(own.get("osUserTimeMsTotal"));int n=(int)num(sys.get("processors"));
        double cpu=-1;if(n>0&&n<=256&&data.get("logicalCpuBusyFractions") instanceof List<?> cores&&cores.size()==n&&count(data.get("cpuOmitted"))==0){double sum=0;boolean valid=true;for(Object v:cores){double f=fraction(v);if(f<0){valid=false;break;}sum+=f;}if(valid)cpu=sum/n;}
        double ownTotal=kernel>=0&&user>=0?kernel+user:-1,elapsed=at-lastAt;
        // Both counters are from consecutive OSHI observations. Reject large collection skew, resets and incomplete cores. This is only an approximate remainder.
        if(lastAt>=0&&at>lastAt&&elapsed>=1000&&n==lastProcessors&&cpu>=0&&lastOwn>=0&&ownTotal>=lastOwn&&cost>=0&&lastCost>=0&&Math.max(cost,lastCost)<=elapsed*.5){
            double ownFraction=(ownTotal-lastOwn)/(elapsed*n);if(ownFraction>=0&&ownFraction<=1.05){double remainder=Math.max(0,cpu-ownFraction);otherWindows++;maxOther=Math.max(maxOther,remainder);if(remainder>=OTHER_BUSY_THRESHOLD){possibleOtherBusyWindows++;consecutive++;maxConsecutive=Math.max(maxConsecutive,consecutive);}else consecutive=0;}else consecutive=0;
        }else consecutive=0;
        lastAt=at;lastOwn=ownTotal;lastCost=cost;lastProcessors=n;
    }
    Map<String,Object> report(long droppedRows,long stackRemaining,int errors,Map<String,Object> deep,Map<String,Object> main,boolean deepRequested){return report(droppedRows,stackRemaining,errors,deep,main,deepRequested,null);}
    Map<String,Object> report(long droppedRows,long stackRemaining,int errors,Map<String,Object> deep,Map<String,Object> main,boolean deepRequested,Map<String,Object> agent){return report(droppedRows,stackRemaining,errors,deep,main,deepRequested,agent,-1);}
    Map<String,Object> report(long droppedRows,long stackRemaining,int errors,Map<String,Object> deep,Map<String,Object> main,boolean deepRequested,Map<String,Object> agent,double durationMs){
        Map<?,?> d=map(deep),tree=map(d.get("callTree")),m=map(main);List<String> warnings=new ArrayList<>();
        if(lowMemoryWindows>0)warnings.add("LOW_AVAILABLE_PHYSICAL_MEMORY");
        if(maxConsecutive>=2)warnings.add("POSSIBLE_HIGH_NON_JVM_CPU_ACTIVITY");
        if(droppedRows>0)warnings.add("SAMPLE_BYTE_BUDGET_REACHED");
        if(stackRemaining<=0||omittedStackFrames>0)warnings.add("STACK_SAMPLE_OMISSIONS");
        if(omittedThreadObservations>0)warnings.add("THREAD_OBSERVATION_CAP_REACHED");
        if(latencyDrops>0)warnings.add("LATENCY_OBSERVATIONS_DROPPED");
        if(errors>0)warnings.add("COLLECTOR_ERRORS");
        if(deepRequested&&!"CAPTURED".equals(d.get("status")))warnings.add("DEEP_CAPTURE_UNAVAILABLE");
        if(yes(d.get("eventCapReached"))||yes(d.get("eventEvidenceThrottled"))||count(d.get("droppedHotspotEvents"))>0||count(d.get("droppedTimelineEvents"))>0||count(d.get("droppedDetails"))>0)warnings.add("JFR_EVIDENCE_LIMIT_REACHED");
        if(count(tree.get("nodeBudgetOmittedEvents"))>0||count(tree.get("sourceTruncatedEvents"))>0||count(tree.get("missingStackEvents"))>0)warnings.add("JFR_CALL_TREE_PARTIAL");
        if(deepRequested&&!"CAPTURED_TARGETED_WALL_STACKS".equals(m.get("status")))warnings.add("MAIN_THREAD_STACK_COVERAGE_PARTIAL");
        Map<?,?> a=map(agent),cov=map(a.get("coverage")),totals=map(a.get("totals"));
        if(Set.of("AGENT_CAPTURE_BUSY","AGENT_BIND_FAILED","AGENT_EXPORT_FAILED","AGENT_NO_OBSERVED_CALLBACKS","AGENT_CAPTURE_ACTIVE").contains(Objects.toString(a.get("status"),""))||count(cov.get("transformFailures"))>0||count(cov.get("eventBusSkipped"))>0)warnings.add("AGENT_INSTRUMENTATION_PARTIAL");
        if(count(a.get("depthDropped"))>0||count(a.get("unmatched"))>0||count(map(totals.get("omittedType")).get("count"))>0)warnings.add("AGENT_CALLBACK_BUDGET_REACHED");
        double probeNs=num(a.get("bridgeEntryExitBeforeAccountingNs"));
        Double probeWallFraction="CAPTURED_AGENT_THREAD_BOUND_CALLBACKS".equals(a.get("status"))&&probeNs>=0&&Double.isFinite(durationMs)&&durationMs>0?probeNs/1e6/durationMs:null;
        if(probeWallFraction!=null&&Double.isFinite(probeWallFraction)&&probeWallFraction>=AGENT_PARTIAL_WALL_THRESHOLD)warnings.add("AGENT_PROBE_COST_HIGH");
        if(probeWallFraction!=null&&!Double.isFinite(probeWallFraction))probeWallFraction=null;
        Map<String,Object> r=new LinkedHashMap<>();r.put("schema",1);r.put("status",!warnings.isEmpty()?"CAUTION":memoryObservations==0||otherWindows<2?"INSUFFICIENT_SYSTEM_EVIDENCE":"NO_CONFIGURED_WARNING_OBSERVED");r.put("warnings",List.copyOf(warnings));r.put("sampleWindows",observations);r.put("memoryWindows",memoryObservations);r.put("lowMemoryWindows",lowMemoryWindows);r.put("zeroMemoryWindows",zeroMemoryWindows);r.put("minAvailableBytes",memoryObservations==0?null:minFree);r.put("comparableOsCpuWindows",otherWindows);r.put("possibleOtherBusyWindows",possibleOtherBusyWindows);r.put("maxConsecutivePossibleOtherBusyWindows",maxConsecutive);r.put("maxEstimatedNonJvmBusyFraction",maxOther<0?null:maxOther);r.put("omittedThreadObservations",omittedThreadObservations);r.put("omittedStackFrames",omittedStackFrames);r.put("latencyDrops",latencyDrops);r.put("sampleRowsDropped",droppedRows);r.put("collectorErrors",errors);r.put("agentPartialProbeWallFraction",probeWallFraction);
        r.put("scope","HEURISTIC_QUALITY_FLAGS_NOT_CAUSAL_ATTRIBUTION");r.put("limits",List.of("Low available memory: <= min(512 MiB, max(64 MiB, 2% physical RAM)).","Possible other CPU: >=25% of logical capacity in two consecutive comparable OSHI windows; approximate remainder, includes OS/kernel work, not an identified process.","No warning is not proof of an uncontaminated capture; external GPU/disk contention is not attributed.","Agent probe warning: measured partial entry/exit wall time >=10% of capture wall duration; not total CPU cost or causal slowdown. Accounting and other probe costs are excluded."));return r;
    }
}