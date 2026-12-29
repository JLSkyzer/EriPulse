package fr.eri.eripulse.instrument;

import java.util.*;

/** A JDK-only optional instrumentation bridge on the agent's defining loader.
 * No class loading/reflection on the hot path, no player data, no I/O. */
public final class MixinBridge {
    // Only binding changes allocate a snapshot; callbacks never hash/box thread IDs.
    // Immutable arrays are safely published; a stopped run is sealed under its existing monitor.
    private static volatile Run[] bound=new Run[0];
    private static final Map<Long,Run> runs=new HashMap<>();
    private static Run ownRun(){
        Run[] current=bound;
        if(current.length==0)return null;
        long id=Thread.currentThread().getId();
        for(Run run:current)if(run.thread==id)return run;
        return null;
    }
    private static void publishBindings(){bound=runs.values().toArray(Run[]::new);}
    private static final ThreadLocal<Stack> stacks=new ThreadLocal<>();
    private static long generation;
    private static final int TYPE_LIMIT=4096, DEPTH_LIMIT=128;
    private static final java.util.regex.Pattern STATIC=java.util.regex.Pattern.compile("^ASM: class ([A-Za-z_$][A-Za-z0-9_$.]{0,255}) ([A-Za-z_$][A-Za-z0-9_$]{0,127})\\([A-Za-z0-9_$/;\\[)<>]+$");
    private static final java.util.regex.Pattern INSTANCE=java.util.regex.Pattern.compile("^ASM: ([A-Za-z_$][A-Za-z0-9_$.]{0,255})@[0-9a-fA-F]+ ([A-Za-z_$][A-Za-z0-9_$]{0,127})\\([A-Za-z0-9_$/;\\[)<>]+$");
    private static final class Stack {int size;final long[] start=new long[DEPTH_LIMIT], entryProbe=new long[DEPTH_LIMIT];final Run[] run=new Run[DEPTH_LIMIT];final String[] key=new String[DEPTH_LIMIT];}
    private static final class Acc {long calls,ns,max;void add(long n){calls++;ns+=n;max=Math.max(max,n);}Map<String,Long> row(){return Map.of("count",calls,"wallNs",ns,"maxNs",max);}}
    private static final class Run {
        final long id,thread; final Map<String,Acc> rows=new HashMap<>();final java.util.IdentityHashMap<Object,String> listenerLabels=new java.util.IdentityHashMap<>();final java.util.IdentityHashMap<Object,java.util.IdentityHashMap<Class<?>,String>> listenerKeys=new java.util.IdentityHashMap<>();int listenerKeyCount;final Acc omitted=new Acc(),total=new Acc(),listenerTotal=new Acc(),listenerOmitted=new Acc(),mixinTotal=new Acc(),mixinOmitted=new Acc();long started,inFlight,dropped,unmatched,costNs; boolean sealed;
        Run(long id,long thread){this.id=id;this.thread=thread;}
        synchronized boolean start(){if(sealed)return false;started++;inFlight++;return true;}
        synchronized void finish(String key,long ns,long probe){if(sealed)return;inFlight--;total.add(ns);boolean listener=key.startsWith("FORGE_LISTENER | ");(listener?listenerTotal:mixinTotal).add(ns);Acc a=rows.get(key);if(a==null&&rows.size()<TYPE_LIMIT){a=new Acc();rows.put(key,a);}if(a==null){omitted.add(ns);(listener?listenerOmitted:mixinOmitted).add(ns);}else a.add(ns);costNs+=probe;}
        synchronized void dropped(){if(!sealed)dropped++;}synchronized void unmatched(){if(!sealed)unmatched++;}
        synchronized String listenerLabel(Object x){String cached=listenerLabels.get(x);if(cached!=null)return cached;String label=labelOf(x);if(listenerLabels.size()<4096)listenerLabels.put(x,label);return label;}
        synchronized String listenerKey(Object listener,Class<?> event){var keys=listenerKeys.get(listener);if(keys!=null){String existing=keys.get(event);if(existing!=null)return existing;}String key="FORGE_LISTENER | "+event.getName()+" | "+listenerLabel(listener);if(listenerKeyCount<TYPE_LIMIT){if(keys==null){keys=new java.util.IdentityHashMap<>();listenerKeys.put(listener,keys);}keys.put(event,key);listenerKeyCount++;}return key;}
        synchronized Map<String,Object> stop(){sealed=true;listenerLabels.clear();listenerKeys.clear();var result=new LinkedHashMap<String,Object>();result.put("scope","EXACT_ENTER_EXIT_WALL_FOR_INSTRUMENTED_MIXIN_CALLBACKS_AND_EVENTBUS_DISPATCH_NOT_EXCLUSIVE_CPU");result.put("started",started);result.put("inFlightAtStop",inFlight);result.put("depthDropped",dropped);result.put("unmatched",unmatched);result.put("bridgeEntryExitBeforeAccountingNs",costNs);result.put("bridgeProbeClockScope","AFTER_THREAD_BINDING_BEFORE_ACCOUNTING");result.put("total",total.row());result.put("omittedType",omitted.row());result.put("mixinTotal",mixinTotal.row());result.put("mixinOmittedType",mixinOmitted.row());result.put("listenerTotal",listenerTotal.row());result.put("listenerOmittedType",listenerOmitted.row());var ordered=new TreeMap<String,Acc>(rows);result.put("rows",ordered.entrySet().stream().map(e->Map.of("callback",e.getKey(),"kind",e.getKey().startsWith("FORGE_LISTENER | ")?"EVENT_LISTENER":"MIXIN_CALLBACK","timing",e.getValue().row())).toList());return result;}
    }
    private MixinBridge(){}
    /** Explicit capture on an observed game thread, not all JVM threads. */
    public static synchronized long begin(long thread){if(thread<=0||runs.containsKey(thread)||runs.size()>=2||generation==Long.MAX_VALUE)return 0;long id=++generation;runs.put(thread,new Run(id,thread));publishBindings();return id;}
    public static synchronized Map<String,Object> stop(long thread,long generation){Run r=runs.get(thread);if(r==null||r.id!=generation)return Map.of("scope","NO_ACTIVE_AGENT_CAPTURE");runs.remove(thread,r);publishBindings();return r.stop();}
    private static String labelOf(Object listener){String type=listener.getClass().getName();if(type.equals("net.minecraftforge.eventbus.ASMEventHandler")||type.equals("net.minecraftforge.eventbus.ASMEventHandler$1")){String raw=listener.toString();if(raw!=null&&raw.length()<1024){var a=STATIC.matcher(raw);if(a.matches())return "DECLARED_CLASS_METHOD:"+a.group(1)+"#"+a.group(2);var b=INSTANCE.matcher(raw);if(b.matches())return "DECLARED_CLASS_METHOD:"+b.group(1)+"#"+b.group(2);}return "UNRESOLVED_ASM_WRAPPER";}int hidden=type.indexOf('/');if(hidden>=0)type=type.substring(0,hidden);return "OBSERVED_LISTENER_CLASS:"+type;}
    public static long enterListener(Object listener,Object event){Run r=ownRun();if(r==null)return 0;long costStart=System.nanoTime();if(listener==null||event==null||listener.getClass().getName().equals("net.minecraftforge.eventbus.api.EventPriority"))return 0;return enterRun(r,r.listenerKey(listener,event.getClass()),costStart);}
    public static long enter(String key){
        Run r=ownRun();if(r==null)return 0;
        long costStart=System.nanoTime();return enterRun(r,key,costStart);
    }
    private static long enterRun(Run r,String key,long costStart){
        Stack s=stacks.get();if(s==null){s=new Stack();stacks.set(s);}if(s.size>=DEPTH_LIMIT){r.dropped();return 0;}
        if(!r.start())return 0;int i=s.size++;s.run[i]=r;s.key[i]=key;s.start[i]=System.nanoTime();s.entryProbe[i]=Math.max(0,s.start[i]-costStart);
        return i+1L;
    }
    public static void exit(long token){
        if(token==0)return;long end=System.nanoTime();Stack s=stacks.get();if(s==null||s.size!=token){if(s!=null&&s.size>0)s.run[s.size-1].unmatched();return;}
        int i=--s.size;Run r=s.run[i];String key=s.key[i];long elapsed=Math.max(0,end-s.start[i]);s.run[i]=null;s.key[i]=null;
        r.finish(key,elapsed,s.entryProbe[i]+Math.max(0,System.nanoTime()-end));
    }
}