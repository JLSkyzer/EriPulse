package fr.eri.eripulse.mixin;
import fr.eri.eripulse.core.*;
import net.minecraft.commands.CommandFunction;
import net.minecraft.commands.CommandSourceStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
/** Actual root execution of queued function commands, including nested work.
 * Does not expose command strings or player identity. Nested functions are not
 * independently attributed by this root bracket.
 */
@Mixin(targets="net.minecraft.server.ServerFunctionManager$ExecutionContext")
abstract class FunctionWorkMixin {
 @Inject(method="runTopCommand(Lnet/minecraft/commands/CommandFunction;Lnet/minecraft/commands/CommandSourceStack;)I",at=@At("HEAD"),require=1)
 private void eripulse$begin(CommandFunction function,CommandSourceStack source,CallbackInfoReturnable<Integer> cir){
  if(!WorkTimingRouter.active(WorkTimingRouter.Side.SERVER))return;
  // Identify function only; no command contents and no player position.
  WorkTimingBrackets.begin(WorkTimingBrackets.Hook.ROOT_FUNCTION,function,WorkTimingRouter.Side.SERVER,WorkTiming.Kind.DATAPACK_FUNCTION,function.getId().toString(),null);
 }
 @Inject(method="runTopCommand(Lnet/minecraft/commands/CommandFunction;Lnet/minecraft/commands/CommandSourceStack;)I",at=@At("RETURN"),require=1)
 private void eripulse$end(CommandFunction function,CommandSourceStack source,CallbackInfoReturnable<Integer> cir){WorkTimingBrackets.end(WorkTimingBrackets.Hook.ROOT_FUNCTION,function);}
}
