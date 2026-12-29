package fr.eri.eripulse.core;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.HardwareAbstractionLayer;
import oshi.software.os.OperatingSystem;
import java.util.*;

/** Optional OSHI 6.2.2 shipped with Minecraft. Current JVM only, never list other processes or disclose paths. */
public final class OshiSystemCollector {
 private final SystemInfo info=new SystemInfo();
 private final OperatingSystem os;
 private final HardwareAbstractionLayer hardware;
 private final int pid=Math.toIntExact(ProcessHandle.current().pid());
 private final boolean windows=System.getProperty("os.name", "").startsWith("Windows");
 private WindowsOwnProcessProbe nativeProcess;
 private boolean nativeProcessUnavailable;
 private long[][] previousCpu;
 private long oldRead=-1,oldWrite=-1;
 private List<Map<String,Object>> gpuInventory;
 public OshiSystemCollector(){os=windows?null:info.getOperatingSystem();hardware=info.getHardware();}
 static Double fraction(long[] before,long[] after){
  if(before==null||after==null||before.length!=after.length||after.length<=CentralProcessor.TickType.IOWAIT.getIndex())return null;
  double total=0,idle=0;
  for(int i=0;i<after.length;i++){
   if(after[i]<0||before[i]<0||after[i]<before[i])return null;
   long d=after[i]-before[i];total+=d;
   if(i==CentralProcessor.TickType.IDLE.getIndex()||i==CentralProcessor.TickType.IOWAIT.getIndex())idle+=d;
  }
  return total>0?Math.max(0,Math.min(1,(total-idle)/total)):null;
 }
 static Long nonnegative(long v){return v>=0?v:null;}
 static Long delta(long now,long before){return now>=0&&before>=0&&now>=before?now-before:null;}
 private static Map<String,Object> map(Object... args){
  Map<String,Object> m=new LinkedHashMap<>();for(int i=0;i<args.length;i+=2)m.put((String)args[i],args[i+1]);return m;
 }
 public Map<String,Object> sample(){
  long begin=System.nanoTime();Map<String,Object> result=new LinkedHashMap<>();Map<String,String> coverage=new TreeMap<>();
  Map<String,Double> stages=new LinkedHashMap<>();long stage=System.nanoTime();
  result.put("provider","OSHI_6_2_2_LOCAL");result.put("coverage",coverage);
  try{
   if(windows){
    // Never fall back to per-sample Win32 WMI process enumeration if a native call fails.
    if(nativeProcessUnavailable) coverage.put("ownProcess","UNAVAILABLE_NATIVE_PROBE_INITIALIZATION");
    else{
     try{if(nativeProcess==null)nativeProcess=new WindowsOwnProcessProbe();}
     catch(RuntimeException|LinkageError failure){nativeProcessUnavailable=true;coverage.put("ownProcess","UNAVAILABLE_NATIVE_PROBE_"+failure.getClass().getSimpleName());}
     if(nativeProcess!=null){var own=nativeProcess.sample();result.put("ownProcess",own);
      boolean complete=Objects.equals(own.get("memoryStatus"),"CAPTURED")&&Objects.equals(own.get("ioStatus"),"CAPTURED")&&Objects.equals(own.get("cpuTimesStatus"),"CAPTURED");
      coverage.put("ownProcess",complete?"WIN32_CURRENT_PROCESS_NATIVE":"PARTIAL_WIN32_CURRENT_PROCESS_NATIVE");}
    }
   }else{
   var proc=os.getProcess(pid);
   if(proc==null||proc.getProcessID()!=pid)coverage.put("ownProcess","UNAVAILABLE");
   else{
    long read=proc.getBytesRead(),write=proc.getBytesWritten();
    result.put("ownProcess",map("residentBytes",nonnegative(proc.getResidentSetSize()),"virtualBytes",nonnegative(proc.getVirtualSize()),
      "osKernelTimeMsTotal",nonnegative(proc.getKernelTime()),"osUserTimeMsTotal",nonnegative(proc.getUserTime()),
      "ioReadBytesTotal",nonnegative(read),"ioWriteBytesTotal",nonnegative(write),"ioReadDeltaBytes",delta(read,oldRead),"ioWriteDeltaBytes",delta(write,oldWrite)));
    oldRead=read;oldWrite=write;coverage.put("ownProcess","OSHI_REPORTED_PLATFORM_DEPENDENT");
   }}
  }catch(RuntimeException|LinkageError e){coverage.put("ownProcess","UNAVAILABLE_"+e.getClass().getSimpleName());}
  stages.put("ownProcess",(System.nanoTime()-stage)/1e6);stage=System.nanoTime();
  try{
   var mem=hardware.getMemory();var vm=mem.getVirtualMemory();
   result.put("systemMemory",map("physicalBytes",nonnegative(mem.getTotal()),"availableBytes",nonnegative(mem.getAvailable()),
    "swapBytesTotal",nonnegative(vm.getSwapTotal()),"swapBytesUsed",nonnegative(vm.getSwapUsed()),"swapPagesInTotal",nonnegative(vm.getSwapPagesIn()),"swapPagesOutTotal",nonnegative(vm.getSwapPagesOut())));
   coverage.put("systemMemory","OSHI_REPORTED_PLATFORM_DEPENDENT");
  }catch(RuntimeException|LinkageError e){coverage.put("systemMemory","UNAVAILABLE_"+e.getClass().getSimpleName());}
  stages.put("systemMemory",(System.nanoTime()-stage)/1e6);stage=System.nanoTime();
  try{
   long[][] now=hardware.getProcessor().getProcessorCpuLoadTicks();
   List<Double> cpu=new ArrayList<>(Math.min(256,now.length));
   for(int i=0;i<Math.min(256,now.length);i++)cpu.add(fraction(previousCpu!=null&&i<previousCpu.length?previousCpu[i]:null,now[i]));
   result.put("logicalCpuBusyFractions",cpu);result.put("cpuOmitted",Math.max(0,now.length-256));
   coverage.put("logicalCpu","OSHI_DELTA_TICKS_EXCLUDING_IDLE_IOWAIT");
   previousCpu=new long[Math.min(256,now.length)][];for(int i=0;i<previousCpu.length;i++)previousCpu[i]=now[i].clone();
  }catch(RuntimeException|LinkageError e){coverage.put("logicalCpu","UNAVAILABLE_"+e.getClass().getSimpleName());}
  stages.put("logicalCpu",(System.nanoTime()-stage)/1e6);stage=System.nanoTime();
  if(gpuInventory==null){
   try{
    var list=hardware.getGraphicsCards();var cards=new ArrayList<Map<String,Object>>();for(var card:list){
     if(cards.size()==8)break;String name=card.getName();if(name==null)name="UNKNOWN";if(name.length()>128)name=name.substring(0,128);
     cards.add(map("model",name,"vramCapacityBytesReported",nonnegative(card.getVRam())));
    }
    gpuInventory=List.copyOf(cards);result.put("gpuInventory",gpuInventory);result.put("gpuInventoryOmitted",Math.max(0,list.size()-8));coverage.put("gpuInventory","STATIC_ADAPTER_INFO_NOT_UTILIZATION_OR_USAGE");
   }catch(RuntimeException|LinkageError e){coverage.put("gpuInventory","UNAVAILABLE_"+e.getClass().getSimpleName());gpuInventory=List.of();}
  }
  stages.put("gpuInventory",(System.nanoTime()-stage)/1e6);result.put("collectorStagesMs",stages);
  result.put("collectorWorkMs",(System.nanoTime()-begin)/1e6);
  result.put("notes",List.of("Platform-reported process IO counters are not physical disk throughput; zero may reflect unsupported accounting.",
    "GPU inventory is adapter model and reported capacity, not GPU utilization or live VRAM usage.",
    "On Windows own-process resident bytes are working set; private commit bytes are committed private memory, not virtual address-space size.",
    "No other process list, command line, file name, user, network address, or disk serial is exported."));
  return result;
 }
}
