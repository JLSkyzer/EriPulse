package fr.eri.eripulse.qa;
import fr.eri.eripulse.EriPulse;
import fr.eri.eripulse.core.PacketCaptureRouter;
import fr.eri.eripulse.core.PacketLedger;
import io.netty.buffer.ByteBuf;
import io.netty.channel.embedded.EmbeddedChannel;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.PacketEncoder;
import net.minecraft.network.PacketDecoder;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.status.ServerboundPingRequestPacket;
import net.minecraft.network.protocol.status.ClientboundPongResponsePacket;
import net.minecraft.gametest.framework.*;
import net.minecraftforge.gametest.*;
@GameTestHolder("eripulse") @PrefixGameTestTemplate(false)
public final class PacketCodecGameTest {
 @GameTest(template="test/empty",batch="network",timeoutTicks=200)
 public static void realVanillaCodecs(GameTestHelper h){
  long start=System.nanoTime();var c=PacketCaptureRouter.begin(PacketCaptureRouter.Side.CLIENT,start);var s=PacketCaptureRouter.begin(PacketCaptureRouter.Side.SERVER,start);
  try{
   if(c==null||s==null)throw new IllegalStateException("side already occupied");
   int up=roundTrip(PacketFlow.SERVERBOUND,new ServerboundPingRequestPacket(42L));
   int down=roundTrip(PacketFlow.CLIENTBOUND,new ClientboundPongResponsePacket(43L));
   var client=PacketCaptureRouter.end(c);var server=PacketCaptureRouter.end(s);
   int ci=PacketLedger.Stream.CODEC_IN.ordinal(),co=PacketLedger.Stream.CODEC_OUT.ordinal();
   if(client.streams().get(co).events()!=1||client.streams().get(ci).events()!=1||server.streams().get(co).events()!=1||server.streams().get(ci).events()!=1||client.streams().get(co).encodedBytes()!=up||server.streams().get(ci).encodedBytes()!=up||client.streams().get(ci).encodedBytes()!=down||server.streams().get(co).encodedBytes()!=down)throw new IllegalStateException("native codec accounting mismatch");
   if(client.streams().get(0).events()!=0||server.streams().get(0).events()!=0)throw new IllegalStateException("codec must not count Connection objects");
   EriPulse.LOG.info("ERIPULSE_NATIVE_PACKET_CODECS serverboundBytes={} clientboundBytes={} fourCodecEvents=true objectEntries=0 uncompressed=true",up,down);h.succeed();
  }catch(Exception e){h.fail(e.toString());}finally{PacketCaptureRouter.end(c);PacketCaptureRouter.end(s);}
 }
 private static int roundTrip(PacketFlow flow,Packet<?> packet){
  EmbeddedChannel enc=new EmbeddedChannel(new PacketEncoder(flow)),dec=new EmbeddedChannel(new PacketDecoder(flow));
  try{enc.attr(Connection.ATTRIBUTE_PROTOCOL).set(ConnectionProtocol.STATUS);dec.attr(Connection.ATTRIBUTE_PROTOCOL).set(ConnectionProtocol.STATUS);
   if(!enc.writeOutbound(packet))throw new IllegalStateException("encoding failed");ByteBuf output=enc.readOutbound();if(output==null)throw new IllegalStateException("no output");int bytes=output.readableBytes();
   // Ownership moves into ByteToMessageDecoder; no payload content is read by this test.
   if(!dec.writeInbound(output))throw new IllegalStateException("decode failed");Object received=dec.readInbound();if(received==null||received.getClass()!=packet.getClass())throw new IllegalStateException("type mismatch");return bytes;
  }finally{enc.finishAndReleaseAll();dec.finishAndReleaseAll();}
 }
}
