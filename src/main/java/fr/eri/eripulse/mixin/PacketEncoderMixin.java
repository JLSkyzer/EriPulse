package fr.eri.eripulse.mixin;

import fr.eri.eripulse.network.PacketSide;

import fr.eri.eripulse.core.PacketCaptureRouter;
import fr.eri.eripulse.core.PacketLedger;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.PacketEncoder;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Netty serial handler: only primitive capture token/index across invocation, successful uncompressed encoding. */
@Mixin(PacketEncoder.class)
abstract class PacketEncoderMixin {
    @Shadow @Final private PacketFlow flow;
    @Unique private long eripulse$token;
    @Unique private int eripulse$start;
    @Inject(method="encode(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;Lio/netty/buffer/ByteBuf;)V",at=@At("HEAD"),require=1)
    private void eripulse$begin(ChannelHandlerContext ctx,Packet<?> packet,ByteBuf buffer,CallbackInfo ci){
        eripulse$token=PacketCaptureRouter.token(PacketSide.sending(flow));
        if(eripulse$token!=0)eripulse$start=buffer.writerIndex();
    }
    @Inject(method="encode(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;Lio/netty/buffer/ByteBuf;)V",at=@At("RETURN"),require=1)
    private void eripulse$end(ChannelHandlerContext ctx,Packet<?> packet,ByteBuf buffer,CallbackInfo ci){
        long token=eripulse$token;eripulse$token=0;
        if(token!=0){int bytes=buffer.writerIndex()-eripulse$start;if(bytes>0)PacketCaptureRouter.observe(PacketSide.sending(flow),token,PacketLedger.Stream.CODEC_OUT,packet.getClass(),bytes,System.nanoTime());}
    }
}
