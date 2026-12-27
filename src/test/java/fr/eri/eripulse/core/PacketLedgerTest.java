package fr.eri.eripulse.core;

import org.junit.jupiter.api.Test;
import java.util.concurrent.CountDownLatch;
import static org.junit.jupiter.api.Assertions.*;

final class PacketLedgerTest {
    @Test void streamsRemainSeparateAndNoWireByteClaim() {
        var p=new PacketLedger(100,1);
        assertTrue(p.observe(PacketLedger.Stream.OBJECT_IN,String.class,-1,100));
        assertTrue(p.observe(PacketLedger.Stream.OBJECT_IN,Integer.class,-1,1_000_000_100L));
        assertTrue(p.observe(PacketLedger.Stream.CODEC_IN,String.class,15,100));
        assertTrue(p.observe(PacketLedger.Stream.CODEC_IN,Integer.class,25,100));
        assertFalse(p.observe(PacketLedger.Stream.OBJECT_IN,String.class,10,100));
        assertFalse(p.observe(PacketLedger.Stream.CODEC_IN,String.class,-1,100));
        assertFalse(p.observe(PacketLedger.Stream.CODEC_IN,String.class,1,99));
        assertFalse(p.observe(PacketLedger.Stream.CODEC_IN,String.class,1,301_000_000_100L));
        var s=p.closeAndSnapshot();
        var object=s.streams().get(0); var codec=s.streams().get(2);
        assertEquals(2,object.events()); assertNull(object.encodedBytes());
        assertEquals(1,object.untypedEvents()); assertNull(object.untypedEncodedBytes());
        assertEquals(2,codec.events()); assertEquals(40L,codec.encodedBytes());
        assertEquals(25L,codec.untypedEncodedBytes()); assertEquals(1,codec.types().size());
        assertEquals(3,s.timeline().size()); assertEquals(4,s.rejectedEvents());
        assertFalse(p.observe(PacketLedger.Stream.OBJECT_IN,String.class,-1,100));
        assertEquals(s,p.closeAndSnapshot());
    }
    @Test void concurrentObservationsAreCountedExactly() throws Exception {
        var ledger=new PacketLedger(0,8);
        var ready=new CountDownLatch(1);
        Thread[] workers=new Thread[4];
        for(int i=0;i<workers.length;i++){
            workers[i]=new Thread(()->{
                try { ready.await(); }catch(InterruptedException e){Thread.currentThread().interrupt();return;}
                for(int j=0;j<1000;j++) ledger.observe(PacketLedger.Stream.CODEC_OUT,String.class,7,0);
            });
            workers[i].start();
        }
        ready.countDown();
        for(Thread t:workers)t.join(2000);
        for(Thread t:workers)assertFalse(t.isAlive());
        var out=ledger.closeAndSnapshot().streams().get(3);
        assertEquals(4000,out.events());assertEquals(28000L,out.encodedBytes());
        assertEquals(0,out.untypedEvents());
    }
}
