package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import java.util.*;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;
class AsyncSystemSamplerTest {
 @Test void slowProviderDoesNotBlockObservationAndStoppedResultIsNotPublished()throws Exception{
  var started=new CountDownLatch(1);var release=new CountDownLatch(1);long now=System.nanoTime();
  var sampler=new AsyncSystemSampler("QA",2,()->()->{started.countDown();try{release.await();}catch(InterruptedException ignored){}return Map.of("marker",true);});
  try{assertTrue(started.await(5,TimeUnit.SECONDS));assertTimeoutPreemptively(java.time.Duration.ofSeconds(1),()->assertEquals("SAMPLING",sampler.observation(now).get("status")));sampler.close();release.countDown();assertNull(sampler.observation(now).get("data"));}finally{release.countDown();sampler.close();}
 }
 @Test void expensiveProviderBacksOffWithoutDroppingCheapSamples(){
  long second=1_000_000_000L;
  assertEquals(2*second,AsyncSystemSampler.recommendedDelayNs(2*second,10_000_000L,1_000_000L));
  assertEquals(11_500_000_000L,AsyncSystemSampler.recommendedDelayNs(2*second,second,second));
  assertEquals(20*second,AsyncSystemSampler.recommendedDelayNs(2*second,5*second,null));
  assertEquals(60*second,AsyncSystemSampler.recommendedDelayNs(2*second,30*second,30*second));
 }
}
