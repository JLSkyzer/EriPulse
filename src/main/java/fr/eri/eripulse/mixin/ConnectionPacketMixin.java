package fr.eri.eripulse.mixin;

import fr.eri.eripulse.network.PacketSide;

import fr.eri.eripulse.core.PacketCaptureRouter;
import fr.eri.eripulse.core.PacketLedger;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.PacketSendListener;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Counts object entries, not successful delivery. No channel data retained. */
@Mixin(Connection.class)
abstract class ConnectionPacketMixin {
    @Shadow public abstract PacketFlow getReceiving();
    @Shadow public abstract PacketFlow getSending();
    @Inject(method="channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/protocol/Packet;)V",at=@At("HEAD"),require=1)
    private void eripulse$in(ChannelHandlerContext context,Packet<?> packet,CallbackInfo ci){
        var side=PacketSide.receiving(getReceiving());long token=PacketCaptureRouter.token(side);
        if(token!=0)PacketCaptureRouter.observe(side,token,PacketLedger.Stream.OBJECT_IN,packet.getClass(),-1,System.nanoTime());
    }
    @Inject(method="doSendPacket(Lnet/minecraft/network/protocol/Packet;Lnet/minecraft/network/PacketSendListener;Lnet/minecraft/network/ConnectionProtocol;Lnet/minecraft/network/ConnectionProtocol;)V",at=@At("HEAD"),require=1)
    private void eripulse$out(Packet<?> packet,PacketSendListener listener,ConnectionProtocol protocol,ConnectionProtocol previous,CallbackInfo ci){
        var side=PacketSide.sending(getSending());long token=PacketCaptureRouter.token(side);
        if(token!=0)PacketCaptureRouter.observe(side,token,PacketLedger.Stream.OBJECT_OUT,packet.getClass(),-1,System.nanoTime());
    }
}
