package fr.eri.eripulse.mixin;
import fr.eri.eripulse.client.RenderBoundaryProbe;
import net.minecraft.client.renderer.PostChain;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
@Mixin(PostChain.class)
abstract class PostChainBoundaryMixin {
 @Inject(method="process",at=@At("HEAD")) private void eripulse$begin(float partial,CallbackInfo ci){if(RenderBoundaryProbe.active())RenderBoundaryProbe.shaderBegin(((PostChain)(Object)this).getName());}
 @Inject(method="process",at=@At("RETURN")) private void eripulse$end(float partial,CallbackInfo ci){if(RenderBoundaryProbe.active())RenderBoundaryProbe.shaderEnd(((PostChain)(Object)this).getName());}
}
