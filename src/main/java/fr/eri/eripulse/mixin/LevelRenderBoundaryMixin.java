package fr.eri.eripulse.mixin;
import fr.eri.eripulse.client.RenderBoundaryProbe;
import net.minecraft.client.renderer.LevelRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(LevelRenderer.class)
abstract class LevelRenderBoundaryMixin {
 @Inject(method="renderLevel",at=@At("HEAD")) private void eripulse$begin(CallbackInfo ci){RenderBoundaryProbe.worldStart();}
 @Inject(method="renderLevel",at=@At("RETURN")) private void eripulse$end(CallbackInfo ci){RenderBoundaryProbe.worldEnd();}
}
