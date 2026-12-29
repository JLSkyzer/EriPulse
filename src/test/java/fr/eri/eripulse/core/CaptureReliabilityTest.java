package fr.eri.eripulse.core;
import java.util.*;
final class CaptureReliabilityTest {
 static void check(boolean b,String why){if(!b)throw new AssertionError(why);}
 static Map<String,Object> row(long seq,double at,long free,long own,double busy,double cost){return Map.of("system",Map.of("processors",4,"freePhysicalBytes",free,"totalPhysicalBytes",16L*1024*1024*1024),"threads",List.of(Map.of("stackFramesOmitted",3)),"omittedThreads",2,"frameInterval",new LatencyWindow.Summary(50,1,20.,20.,20.,20.,20.),"extendedSystem",Map.of("sampleSequence",seq,"sampleAtMs",at,"workerCostMs",cost,"data",Map.of("logicalCpuBusyFractions",List.of(busy,busy,busy,busy),"cpuOmitted",0,"ownProcess",Map.of("osKernelTimeMsTotal",own,"osUserTimeMsTotal",own))));}
 @org.junit.jupiter.api.Test void highAgentProbeCost(){
  var x=new CaptureReliability();var agent=Map.<String,Object>of("status","CAPTURED_AGENT_THREAD_BOUND_CALLBACKS","bridgeEntryExitBeforeAccountingNs",40_000_000_000L);
  var high=x.report(0,100,0,null,null,false,agent,190_000.0);
  check(((List<?>)high.get("warnings")).contains("AGENT_PROBE_COST_HIGH")&&Math.abs((double)high.get("agentPartialProbeWallFraction")-40.0/190)<1e-12,"partial wall cost flagged");
  var low=x.report(0,100,0,null,null,false,agent,1_000_000.0);check(!((List<?>)low.get("warnings")).contains("AGENT_PROBE_COST_HIGH"),"no high cost below threshold");
  check(x.report(0,100,0,null,null,false,agent,0).get("agentPartialProbeWallFraction")==null,"zero duration unknown");
  check(x.report(0,100,0,null,null,false,Map.of("status","NOT_ENABLED_NO_LAUNCH_AGENT"),1000).get("agentPartialProbeWallFraction")==null,"non-agent unknown not zero");
 }
 @org.junit.jupiter.api.Test void qualityEvidence(){
  var empty=new CaptureReliability().report(0,100,0,null,null,false);check(empty.get("status").equals("INSUFFICIENT_SYSTEM_EVIDENCE"),"unknown not clean");
  var r=new CaptureReliability();r.observe(row(1,1000,0,1000,.8,100));r.observe(row(2,3000,3000000,1200,.8,100));r.observe(row(2,3000,3000000,1200,.8,100));r.observe(row(3,5000,1000000000,1400,.8,100));
  var a=r.report(1,0,1,Map.of("status","CAPTURED","eventEvidenceThrottled",true,"callTree",Map.of("nodeBudgetOmittedEvents",1)),Map.of("status","PARTIAL_TARGETED_WALL_STACKS"),true);List<?> flags=(List<?>)a.get("warnings");check(a.get("status").equals("CAUTION")&&flags.containsAll(List.of("LOW_AVAILABLE_PHYSICAL_MEMORY","POSSIBLE_HIGH_NON_JVM_CPU_ACTIVITY","SAMPLE_BYTE_BUDGET_REACHED","STACK_SAMPLE_OMISSIONS","THREAD_OBSERVATION_CAP_REACHED","LATENCY_OBSERVATIONS_DROPPED","COLLECTOR_ERRORS","JFR_EVIDENCE_LIMIT_REACHED","JFR_CALL_TREE_PARTIAL","MAIN_THREAD_STACK_COVERAGE_PARTIAL")),"all evidence flags");check(a.get("comparableOsCpuWindows").equals(2L)&&a.get("zeroMemoryWindows").equals(1L)&&a.get("latencyDrops").equals(4L),"dedup and exact drop counts");
  var invalid=new CaptureReliability();invalid.observe(row(1,1000,1000000000,1000,.8,1100));invalid.observe(row(2,3000,1000000000,1200,.8,1100));invalid.observe(row(3,5000,1000000000,1400,.8,1100));check(invalid.report(0,100,0,null,null,false).get("comparableOsCpuWindows").equals(0L),"reject poor alignment");
  var reset=new CaptureReliability();reset.observe(row(1,1000,1000000000,1000,.8,100));reset.observe(row(2,3000,1000000000,900,.8,100));check(reset.report(0,100,0,null,null,false).get("comparableOsCpuWindows").equals(0L),"counter reset");System.out.println("ERIPULSE_RELIABILITY_UNIT_PASS exact drops/dedup/unknown/alignment/reset/caps");
 }
}