package fr.eri.eripulse.core;

import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Optional launch-time agent bridge. The normal mod has no hard dependency on it.
 * Bind only to the actual game thread of a deep capture. Never attach at runtime. */
public final class AgentCaptureBridge {
    private static final Set<Long> FULL_LISTENER_THREADS=ConcurrentHashMap.newKeySet();
    private volatile boolean attempted,closed;
    private long thread,generation;private Method stop,coverage;
    private Map<String,Object> report=Map.of("status","NOT_ENABLED_NO_LAUNCH_AGENT");
    public static boolean fullListenerActive(){return FULL_LISTENER_THREADS.contains(Thread.currentThread().getId());}
    public void bindIfNeeded(){if(!attempted&&!closed)bind();}
    private synchronized void bind(){
        if(attempted||closed)return;attempted=true;
        try{
            Class<?> bridge=Class.forName("fr.eri.eripulse.instrument.MixinBridge",false,null);
            if(bridge.getClassLoader()!=null)throw new IllegalStateException("bridge loader");
            Class<?> agent=Class.forName("fr.eri.eripulse.instrument.MixinTimingAgent",false,ClassLoader.getSystemClassLoader());
            var begin=bridge.getMethod("begin",long.class);stop=bridge.getMethod("stop",long.class,long.class);coverage=agent.getMethod("coverage");
            thread=Thread.currentThread().getId();generation=(long)begin.invoke(null,thread);
            if(generation==0){report=Map.of("status","AGENT_CAPTURE_BUSY");return;}
            Map<?,?> c=(Map<?,?>)coverage.invoke(null);
            if(number(c.get("eventBusInstrumented"))>0)FULL_LISTENER_THREADS.add(thread);
            report=Map.of("status","AGENT_CAPTURE_ACTIVE");
        }catch(ClassNotFoundException absent){report=Map.of("status","NOT_ENABLED_NO_LAUNCH_AGENT");}
        catch(ReflectiveOperationException|RuntimeException|LinkageError failure){report=Map.of("status","AGENT_BIND_FAILED","reason",failure.getClass().getSimpleName());}
    }
    private static long number(Object n){if(n==null)return 0;if(!(n instanceof Number x)||!Double.isFinite(x.doubleValue())||x.doubleValue()<0||x.doubleValue()!=x.longValue())throw new IllegalStateException("agent number");return x.longValue();}
    public synchronized void close(){
        if(closed)return;closed=true;FULL_LISTENER_THREADS.remove(thread);
        if(generation<=0||stop==null||coverage==null)return;
        try{
            Object raw=stop.invoke(null,thread,generation);if(!(raw instanceof Map<?,?> s))throw new IllegalStateException("agent snapshot");
            Object cov=coverage.invoke(null);if(!(cov instanceof Map<?,?> c))throw new IllegalStateException("agent coverage");
            // Explicit narrow data contract; no arbitrary agent objects or raw values exported.
            var safe=new LinkedHashMap<String,Object>();safe.put("status","CAPTURED_AGENT_THREAD_BOUND_CALLBACKS");safe.put("scope","EXACT_ENTER_EXIT_WALL_NOT_EXCLUSIVE_CPU_MAIN_THREAD_ONLY");
            var totals=new LinkedHashMap<String,Object>();for(String k:List.of("total","omittedType","mixinTotal","mixinOmittedType","listenerTotal","listenerOmittedType")){if(s.containsKey(k))totals.put(k,timing(s.get(k)));}safe.put("totals",totals);
            for(String k:List.of("started","inFlightAtStop","depthDropped","unmatched","bridgeEntryExitBeforeAccountingNs"))safe.put(k,number(s.get(k)));
            safe.put("bridgeProbeClockScope","AFTER_THREAD_BINDING_BEFORE_ACCOUNTING".equals(s.get("bridgeProbeClockScope"))?"AFTER_THREAD_BINDING_BEFORE_ACCOUNTING":"LEGACY_ENTRY_BEFORE_THREAD_LOOKUP_BEFORE_ACCOUNTING");
            var rows=new ArrayList<Map<String,Object>>();if(s.get("rows") instanceof List<?> all){if(all.size()>4096)throw new IllegalStateException("agent row bound");for(Object item:all){if(!(item instanceof Map<?,?> m)||!(m.get("callback") instanceof String name)||name.length()>1024||name.chars().anyMatch(Character::isISOControl))throw new IllegalStateException("agent row");String kind="EVENT_LISTENER".equals(m.get("kind"))?"EVENT_LISTENER":"MIXIN_CALLBACK";rows.add(Map.of("callback",name,"kind",kind,"timing",timing(m.get("timing"))));}}safe.put("rows",rows);
            var evidence=new LinkedHashMap<String,Long>();for(String k:List.of("candidateClasses","transformedClasses","instrumentedMethods","transformFailures","eventBusInstrumented","eventBusSkipped"))if(c.containsKey(k))evidence.put(k,number(c.get(k)));safe.put("coverage",evidence);
            if(rows.isEmpty())safe.put("status","AGENT_NO_OBSERVED_CALLBACKS");report=safe;
        }catch(ReflectiveOperationException|RuntimeException|LinkageError e){report=Map.of("status","AGENT_EXPORT_FAILED","reason",e.getClass().getSimpleName());}
    }
    /** Resolve source class once per observed label during export, with the same bounded archive index as JFR. */
    static void attribute(Map<String,Object> report,ModOriginIndex origins){
        if(!(report.get("rows") instanceof List<?> rows))return;
        var attributed=new ArrayList<Map<String,Object>>(rows.size());
        for(Object item:rows)if(item instanceof Map<?,?> old){
            String name=(String)old.get("callback"),kind=(String)old.get("kind"),source=null;
            if("MIXIN_CALLBACK".equals(kind)){
                int at=name.indexOf(" | ");if(at>0)source=name.substring(0,at);
            }else{
                int at=name.lastIndexOf(" | ");if(at>=0){
                    String label=name.substring(at+3),prefix="DECLARED_CLASS_METHOD:";
                    if(label.startsWith(prefix)){int hash=label.indexOf('#',prefix.length());if(hash>prefix.length())source=label.substring(prefix.length(),hash);}
                    else if(label.startsWith("OBSERVED_LISTENER_CLASS:"))source=label.substring("OBSERVED_LISTENER_CLASS:".length());
                }
            }
            if(source!=null&&!source.matches("[A-Za-z_$][A-Za-z0-9_$.]{0,255}"))source=null;
            var row=new LinkedHashMap<String,Object>();
            for(String key:List.of("callback","kind","timing"))row.put(key,old.get(key));
            row.put("sourceClass",source);
            row.put("origin",source==null?new ModOriginIndex.Origin("UNKNOWN",List.of()):origins.resolve(source));
            attributed.add(row);
        }
        report.put("rows",List.copyOf(attributed));report.put("sourceAttribution","DECLARED_ARCHIVE_CLASS_EVIDENCE_NOT_CAUSAL");
    }
    private static Map<String,Long> timing(Object o){if(!(o instanceof Map<?,?> m))throw new IllegalStateException("agent timing");long count=number(m.get("count")),wall=number(m.get("wallNs")),max=number(m.get("maxNs"));if(max>wall||count==0&&(wall>0||max>0))throw new IllegalStateException("agent timing conservation");return Map.of("count",count,"wallNs",wall,"maxNs",max);}
    public synchronized Map<String,Object> report(){return report;}
}