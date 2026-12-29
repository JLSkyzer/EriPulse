package fr.eri.eripulse.mixin;
import fr.eri.eripulse.core.*;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import static fr.eri.eripulse.core.WorkTimingBrackets.Hook.*;
@Mixin(ClientLevel.class)
abstract class ClientLevelWorkMixin {
 private static final WorkTimingRouter.Side SIDE=WorkTimingRouter.Side.CLIENT;
 private void eripulse$entity(WorkTimingBrackets.Hook h,Entity e){
  if(!WorkTimingRouter.active(SIDE))return;
  var level=(ClientLevel)(Object)this;var pos=e.blockPosition();
  WorkTimingBrackets.begin(h,e,SIDE,WorkTiming.Kind.ENTITY_TICK,BuiltInRegistries.ENTITY_TYPE.getKey(e.getType()).toString(),new WorkTiming.Position(level.dimension().location().toString(),pos.getX(),pos.getY(),pos.getZ()));
 }
 @Inject(method="tickNonPassenger(Lnet/minecraft/world/entity/Entity;)V",at=@At("HEAD"),require=1)
 private void eripulse$beginRoot(Entity e,CallbackInfo ci){eripulse$entity(ENTITY_ROOT,e);}
 @Inject(method="tickNonPassenger(Lnet/minecraft/world/entity/Entity;)V",at=@At("RETURN"),require=1)
 private void eripulse$endRoot(Entity e,CallbackInfo ci){WorkTimingBrackets.end(ENTITY_ROOT,e);}
 @Inject(method="tickPassenger(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)V",at=@At("HEAD"),require=1)
 private void eripulse$beginPassenger(Entity parent,Entity e,CallbackInfo ci){eripulse$entity(ENTITY_PASSENGER,e);}
 @Inject(method="tickPassenger(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/entity/Entity;)V",at=@At("RETURN"),require=1)
 private void eripulse$endPassenger(Entity parent,Entity e,CallbackInfo ci){WorkTimingBrackets.end(ENTITY_PASSENGER,e);}
}
