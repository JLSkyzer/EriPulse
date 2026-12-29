package fr.eri.eripulse.core;

import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.IEventBus;
import net.minecraftforge.eventbus.api.IEventListener;
import net.minecraftforge.fml.LogicalSide;
import java.util.regex.Pattern;

/** Selected ForgeEventFactory tick dispatches only, using the public dispatcher API.
 * Does not replace the global EventBus, reorder listeners, change cancellation, or swallow exceptions.
 * Timing is inclusive wall time for delivered listener invocations (including wrapper/filter work). */
public final class TickListenerTiming {
    private static final Pattern STATIC=Pattern.compile("^ASM: class ([A-Za-z_$][A-Za-z0-9_$.]{0,255}) ([A-Za-z_$][A-Za-z0-9_$]{0,127})\\([A-Za-z0-9_$/;\\[)<>]+$");
    private static final Pattern INSTANCE=Pattern.compile("^ASM: ([A-Za-z_$][A-Za-z0-9_$.]{0,255})@[0-9a-fA-F]+ ([A-Za-z_$][A-Za-z0-9_$]{0,127})\\([A-Za-z0-9_$/;\\[)<>]+$");
    private TickListenerTiming(){}
    public static boolean post(IEventBus bus,Event event){
        if(!(event instanceof TickEvent tick))return bus.post(event);
        var side=tick.side==LogicalSide.SERVER?WorkTimingRouter.Side.SERVER:WorkTimingRouter.Side.CLIENT;
        if(!WorkTimingRouter.active(side)||AgentCaptureBridge.fullListenerActive())return bus.post(event);
        return bus.post(event,(listener,e)->invoke(side,tick,listener,e));
    }
    private static void invoke(WorkTimingRouter.Side side,TickEvent tick,IEventListener listener,Event event){
        if(listener instanceof EventPriority){listener.invoke(event);return;}
        if(!WorkTimingRouter.active(side)){listener.invoke(event);return;}
        String id=tick.getClass().getName()+"/"+tick.phase.name()+"/"+WorkTimingRouter.listenerLabel(side,listener,()->listenerLabel(listener));
        var start=WorkTimingRouter.start(side,WorkTiming.Kind.EVENT_LISTENER);if(start==null){listener.invoke(event);return;}
        // Resolve the label before starting the timer; no arbitrary target toString or identity hash is exported.
        try{listener.invoke(event);}catch(RuntimeException|Error failure){WorkTimingRouter.unmatched(start);throw failure;}
        WorkTimingRouter.finish(start,id,null);
    }
    public static String listenerLabel(IEventListener listener){
        String type=listener.getClass().getName();
        if(type.equals("net.minecraftforge.eventbus.ASMEventHandler")||type.equals("net.minecraftforge.eventbus.ASMEventHandler$1")){
            // Exact known Forge wrapper's toString returns its stored readable field. Never export arbitrary target toString or identity hash.
            String raw=listener.toString();if(raw!=null&&raw.length()<1024){var a=STATIC.matcher(raw);if(a.matches())return "DECLARED_CLASS_METHOD:"+a.group(1)+"#"+a.group(2);var b=INSTANCE.matcher(raw);if(b.matches())return "DECLARED_CLASS_METHOD:"+b.group(1)+"#"+b.group(2);}
            return "UNRESOLVED_ASM_WRAPPER";
        }
        int hidden=type.indexOf('/');if(hidden>=0)type=type.substring(0,hidden);
        return "OBSERVED_LISTENER_CLASS:"+type;
    }
}