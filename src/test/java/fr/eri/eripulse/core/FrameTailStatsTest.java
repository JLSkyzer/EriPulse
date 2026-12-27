package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class FrameTailStatsTest {
 @Test void exactTailFromUnsortedFrames(){var s=new FrameTailStats(12);for(int i=1;i<=1000;i++)s.add((long)((i*137)%1000+1)*1_000_000L);var r=s.snapshot();assertEquals("CAPTURED_EXACT_TAIL",r.status());assertEquals(1000L,r.observedFrames());assertEquals(990.0,r.p99IntervalMs());assertEquals(10L,r.worstOnePercentCount());assertEquals(995.5,r.worstOnePercentMeanMs());assertEquals(1000.0/995.5,r.onePercentLowFps(),1e-10);assertEquals(1L,r.worstPointOnePercentCount());assertEquals(1.0,r.pointOnePercentLowFps());assertEquals(900L,r.slowOver100ms());}
 @Test void missingLowAndTailOverflowExplicit(){var small=new FrameTailStats(2);assertEquals("NO_FRAME_INTERVALS",small.snapshot().status());for(int i=0;i<99;i++)small.add(0);assertNull(small.snapshot().onePercentLowFps());assertEquals("INSUFFICIENT_FOR_ONE_PERCENT",small.snapshot().status());for(int i=0;i<301;i++)small.add(10_000_000);var r=small.snapshot();assertEquals("TAIL_CAP_EXCEEDED",r.status());assertNull(r.p99IntervalMs());assertNull(r.onePercentLowFps());assertNull(r.pointOnePercentLowFps());assertEquals(400,r.observedFrames());assertTrue(r.equivalentMeanFps()>0);}
}
