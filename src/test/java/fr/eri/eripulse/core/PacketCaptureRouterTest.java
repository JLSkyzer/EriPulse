package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class PacketCaptureRouterTest {
 @Test void sideAndGenerationIsolation(){
  var c=PacketCaptureRouter.begin(PacketCaptureRouter.Side.CLIENT,100);var s=PacketCaptureRouter.begin(PacketCaptureRouter.Side.SERVER,100);
  assertNotNull(c);assertNotNull(s);
  try{
   assertNull(PacketCaptureRouter.begin(PacketCaptureRouter.Side.CLIENT,100));
   long client=c.token(),server=s.token();assertNotEquals(client,server);
   PacketCaptureRouter.observe(c.side(),server,PacketLedger.Stream.CODEC_OUT,String.class,15,100);
   PacketCaptureRouter.observe(c.side(),client,PacketLedger.Stream.CODEC_OUT,String.class,15,100);
   PacketCaptureRouter.observe(s.side(),server,PacketLedger.Stream.OBJECT_IN,String.class,-1,100);
   var first=PacketCaptureRouter.end(c);assertEquals(1,first.streams().get(3).events());
   assertEquals(0,PacketCaptureRouter.token(c.side()));
   var next=PacketCaptureRouter.begin(c.side(),200);assertNotNull(next);
   try{
    PacketCaptureRouter.observe(c.side(),client,PacketLedger.Stream.CODEC_OUT,String.class,15,200);
    PacketCaptureRouter.observe(c.side(),next.token(),PacketLedger.Stream.CODEC_OUT,Integer.class,20,200);
    assertEquals(20,PacketCaptureRouter.end(next).streams().get(3).encodedBytes());
   }finally{PacketCaptureRouter.end(next);}
   assertEquals(1,PacketCaptureRouter.end(s).streams().get(0).events());
  }finally{PacketCaptureRouter.end(c);PacketCaptureRouter.end(s);}
 }
}
