package fr.eri.eripulse.mixin;

import fr.eri.eripulse.network.PacketSide;

import fr.eri.eripulse.core.PacketCaptureRouter;
import fr.eri.eripulse.core.PacketLedger;
import io.netty.buffer.ByteBuf;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.PacketDecoder;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import org.spongepowered.asm.mixin.*;
import org.spongepowered.asm.mixin.injection.*;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import java.util.List;

/** The vanilla decoder emits one packet per successful call; incomplete/error returns do not count. */
@Mixin(PacketDecoder.class)
abstract class PacketDecoderMixin {
    @Shadow @Final private PacketFlow flow;
    @Unique private long eripulse$token;
    @Unique private int eripulse$start,eripulse$listSize;
    @Inject(method="decode(Lio/netty/channel/ChannelHandlerContext;Lio/netty/buffer/ByteBuf;Ljava/util/List;)V",at=@At("HEAD"),require=1)
    private void eripulse$begin(ChannelHandlerContext ctx,ByteBuf buffer,List<Object> out,CallbackInfo ci){
        eripulse$token=PacketCaptureRouter.token(PacketSide.receiving(flow));
        if(eripulse$token!=0){eripulse$start=buffer.readerIndex();eripulse$listSize=out.size();}
    }
    @Inject(method="decode(Lio/netty/channel/ChannelHandlerContext;Lio/netty/buffer/ByteBuf;Ljava/util/List;)V",at=@At("RETURN"),require=1)
    private void eripulse$end(ChannelHandlerContext ctx,ByteBuf buffer,List<Object> out,CallbackInfo ci){
        long token=eripulse$token;eripulse$token=0;
        if(token!=0&&out.size()==eripulse$listSize+1&&out.get(eripulse$listSize) instanceof Packet<?> packet){
            int bytes=buffer.readerIndex()-eripulse$start;if(bytes>0)PacketCaptureRouter.observe(PacketSide.receiving(flow),token,PacketLedger.Stream.CODEC_IN,packet.getClass(),bytes,System.nanoTime());
        }
    }
}
