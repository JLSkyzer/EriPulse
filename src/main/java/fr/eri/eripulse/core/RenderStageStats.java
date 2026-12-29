package fr.eri.eripulse.core;
import java.util.*;

/** Aggregate sampled render boundaries, not exact exclusive GPU/CPU attribution. Bounded by declared label count. */
public final class RenderStageStats {
 public static final int LABEL_LIMIT=128;
 public record Row(String label,long wallCount,long wallNs,long wallMaxNs,long cpuCount,long cpuNs,long cpuMaxNs,long gpuCount,long gpuNs,long gpuMaxNs){}
 public record Snapshot(String scope,String gpuStatus,long sampledFrames,long skippedFrames,long unmatched,long omittedLabels,long probeWallNs,LabeledGpuQueryRing.Counts gpuQueries,List<Row> rows,OverlayAttribution overlayAttribution){}
 public record OverlayRow(String label,String declaredNamespace,String sourceClass,String sourceKind,ModOriginIndex.Origin origin,String group){}
 public record OverlayGroup(String group,String basis,String id,List<String> labels,long wallCount,long wallNs,long wallMaxNs,long cpuCount,long cpuNs,long cpuMaxNs,long gpuCount,long gpuNs,long gpuMaxNs){}
 public record OverlayAttribution(String scope,List<OverlayRow> overlays,List<OverlayGroup> groups){}
 private record OverlaySource(String namespace,String sourceClass,String sourceKind){}
 private final Map<String,OverlaySource> sources=new LinkedHashMap<>();
 private final Map<String,String> runtimeNames=new HashMap<>();
 private final Map<String,ModOriginIndex.Origin> origins=new HashMap<>();
 private boolean originExportAttempted;
 private static final class Mutable {long wc,w,wm,cc,c,cm,gc,g,gm;}
 private final Map<String,Mutable> rows=new LinkedHashMap<>();private long sampled,skipped,unmatched,omitted,probe;private String gpuStatus="NOT_ATTEMPTED";private LabeledGpuQueryRing.Counts gpuCounts;private boolean sealed;
 public synchronized boolean acceptLabel(String label){if(sealed)return false;if(label==null||label.length()>256||(!rows.containsKey(label)&&rows.size()>=LABEL_LIMIT)){omitted++;return false;}rows.computeIfAbsent(label,k->new Mutable());return true;}
 /** Metadata only for labels already accepted by the sampled bracket budget; never indexes JARs on the render thread. */
 public synchronized void observeOverlay(String label,String namespace,String runtimeClass){
    if(sealed||!rows.containsKey(label)||!label.startsWith("overlay_id:")||namespace==null||!label.startsWith("overlay_id:"+namespace+":"))return;
    if(runtimeClass!=null&&runtimeClass.length()>1024)runtimeClass=null;
    // Most overlays use the same class throughout: no regex or allocation on repeat samples.
    if(sources.containsKey(label)&&Objects.equals(runtimeNames.get(label),runtimeClass))return;
    runtimeNames.put(label,runtimeClass);
    String kind="OBSERVED_CLASS",name=runtimeClass;
    if(name!=null){int lambda=name.indexOf("$$Lambda$");if(lambda>0){kind="LAMBDA_ENCLOSING_CLASS";name=name.substring(0,lambda);}}
    if(name==null||!name.matches("[A-Za-z_$][A-Za-z0-9_$.]{0,255}")){name=null;kind="UNRESOLVED_RUNTIME_CLASS";}
    OverlaySource next=new OverlaySource(namespace,name,kind),old=sources.putIfAbsent(label,next);
    if(old!=null&&!old.equals(next))sources.put(label,new OverlaySource(namespace,null,"AMBIGUOUS_RUNTIME_CLASS"));
 }
 /** Called exactly at deep export after sealing, sharing the JFR archive index and its coverage budgets. */
 synchronized void attributeOverlays(ModOriginIndex index){
    originExportAttempted=true;
    for(var e:sources.entrySet()){String name=e.getValue().sourceClass();if(name!=null)origins.put(e.getKey(),index.resolve(name));}
 }
 private OverlayAttribution overlayReport(){
    var observed=new ArrayList<OverlayRow>();var groups=new TreeMap<String,List<String>>();
    for(var e:sources.entrySet()){
        String label=e.getKey();OverlaySource source=e.getValue();
        var origin=origins.getOrDefault(label,new ModOriginIndex.Origin(source.sourceClass()==null?"UNKNOWN":originExportAttempted?"UNKNOWN_OR_UNINDEXED":"UNAVAILABLE_NO_DEEP_INDEX",List.of()));
        boolean exact=origin.status().equals("DECLARED_ARCHIVE_CLASS")&&origin.modIds().size()==1;
        String group=exact?"ARCHIVE:"+origin.modIds().get(0):"DECLARED_NAMESPACE:"+source.namespace();
        observed.add(new OverlayRow(label,source.namespace(),source.sourceClass(),source.sourceKind(),origin,group));
        groups.computeIfAbsent(group,k->new ArrayList<>()).add(label);
    }
    var sums=new ArrayList<OverlayGroup>();
    for(var e:groups.entrySet()){
        long wc=0,w=0,wm=0,cc=0,c=0,cm=0,gc=0,g=0,gm=0;
        for(String label:e.getValue()){Mutable r=rows.get(label);wc+=r.wc;w+=r.w;wm=Math.max(wm,r.wm);cc+=r.cc;c+=r.c;cm=Math.max(cm,r.cm);gc+=r.gc;g+=r.g;gm=Math.max(gm,r.gm);}
        int separator=e.getKey().indexOf(':');
        sums.add(new OverlayGroup(e.getKey(),e.getKey().substring(0,separator),e.getKey().substring(separator+1),List.copyOf(e.getValue()),wc,w,wm,cc,c,cm,gc,g,gm));
    }
    return new OverlayAttribution("SAMPLED_OVERLAY_WINDOWS_GROUPED_BY_EXACT_ARCHIVE_CLASS_OR_EXPLICIT_DECLARED_NAMESPACE_NOT_CAUSAL",List.copyOf(observed),List.copyOf(sums));
 }
 public synchronized void frame(boolean measured){if(sealed)return;if(measured)sampled++;else skipped++;}
 public synchronized void cpu(String label,long wall,long cpu){if(sealed||wall<0)return;Mutable r=rows.get(label);if(r==null)return;r.wc++;r.w+=wall;r.wm=Math.max(r.wm,wall);if(cpu>=0){r.cc++;r.c+=cpu;r.cm=Math.max(r.cm,cpu);}}
 public synchronized void gpu(String label,long ns){if(sealed||ns<0)return;Mutable r=rows.get(label);if(r==null)return;r.gc++;r.g+=ns;r.gm=Math.max(r.gm,ns);}
 public synchronized void unmatched(){if(!sealed)unmatched++;}
 public synchronized void probeCost(long ns){if(!sealed&&ns>=0)probe+=ns;}
 public synchronized void gpuObservation(String status,LabeledGpuQueryRing.Counts counts){if(!sealed){gpuStatus=status;gpuCounts=counts;}}
 public synchronized void seal(){sealed=true;}
 public synchronized Snapshot snapshot(){List<Row> list=new ArrayList<>(rows.size());rows.forEach((k,r)->list.add(new Row(k,r.wc,r.w,r.wm,r.cc,r.c,r.cm,r.gc,r.g,r.gm)));return new Snapshot("SAMPLED_RENDER_BOUNDARY_INTERVALS_OVERLAP_NOT_EXCLUSIVE_CPU_OR_GPU_UTILIZATION",gpuStatus,sampled,skipped,unmatched,omitted,probe,gpuCounts,List.copyOf(list),overlayReport());}
}
