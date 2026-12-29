package fr.eri.eripulse.mixin;
import fr.eri.eripulse.core.TickListenerTiming;
import net.minecraftforge.event.ForgeEventFactory;
import net.minecraftforge.eventbus.api.Event;
import net.minecraftforge.eventbus.api.IEventBus;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
/** Exactly the eight observed Forge 47.4.23 tick factories; no global EventBus instrumentation. */
@Mixin(value=ForgeEventFactory.class,remap=false)
public abstract class ForgeTickDispatchMixin {
 @Redirect(method={"onPreServerTick","onPostServerTick","onPreLevelTick","onPostLevelTick","onPreClientTick","onPostClientTick","onRenderTickStart","onRenderTickEnd"},at=@At(value="INVOKE",target="Lnet/minecraftforge/eventbus/api/IEventBus;post(Lnet/minecraftforge/eventbus/api/Event;)Z",remap=false),require=0,expect=8,remap=false)
 private static boolean eripulse$dispatch(IEventBus bus,Event event){return TickListenerTiming.post(bus,event);}
}