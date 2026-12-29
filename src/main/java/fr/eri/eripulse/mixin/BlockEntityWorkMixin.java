package fr.eri.eripulse.mixin;
import fr.eri.eripulse.core.*;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(targets="net.minecraft.world.level.chunk.LevelChunk$BoundTickingBlockEntity")
abstract class BlockEntityWorkMixin {
 @Shadow @Final private BlockEntity blockEntity;
 @Inject(method="tick()V",at=@At("HEAD"),require=1)
 private void eripulse$begin(CallbackInfo ci){
  var level=blockEntity.getLevel();if(level==null)return;
  var side=level.isClientSide?WorkTimingRouter.Side.CLIENT:WorkTimingRouter.Side.SERVER;
  if(!WorkTimingRouter.active(side))return;
  var pos=blockEntity.getBlockPos();
  WorkTimingBrackets.begin(WorkTimingBrackets.Hook.BLOCK_ENTITY,blockEntity,side,WorkTiming.Kind.BLOCK_ENTITY_TICK,BuiltInRegistries.BLOCK_ENTITY_TYPE.getKey(blockEntity.getType()).toString(),new WorkTiming.Position(level.dimension().location().toString(),pos.getX(),pos.getY(),pos.getZ()));
 }
 @Inject(method="tick()V",at=@At("RETURN"),require=1)
 private void eripulse$end(CallbackInfo ci){WorkTimingBrackets.end(WorkTimingBrackets.Hook.BLOCK_ENTITY,blockEntity);}
}
