package fr.eri.eripulse.core;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MainThreadSamplerTest {
 @Test void capturesRegisteredThreadAtUsefulCadenceAndStops() throws Exception {
  try(var sampler=new MainThreadSampler("SERVER",System.nanoTime())){
   sampler.registerCurrentThread();
   long deadline=System.nanoTime()+5_000_000_000L;
   while(((Number)sampler.report().get("retained")).longValue()<5&&System.nanoTime()<deadline)Thread.sleep(25);
   sampler.close();
   var r=sampler.report();
   assertEquals("SERVER_MAIN",r.get("role"));
   assertTrue(((Number)r.get("retained")).intValue()>=5);
   assertTrue(((Number)r.get("effectiveHz")).doubleValue()>1);
   var rows=(List<?>)r.get("rows");var stacks=(List<?>)r.get("stacksLeafFirst");
   for(Object raw:rows){var row=(List<?>)raw;assertEquals(Thread.currentThread().getId(),row.get(2));int id=((Number)row.get(4)).intValue();assertTrue(id>=0&&id<stacks.size());}
   assertTrue(stacks.toString().contains("MainThreadSamplerTest"));
   long n=((Number)r.get("attempts")).longValue();Thread.sleep(250);
   assertEquals(n,((Number)sampler.report().get("attempts")).longValue());
  }
 }
 @Test void neverInventsTarget() throws Exception {
  try(var sampler=new MainThreadSampler("CLIENT",System.nanoTime())){
   Thread.sleep(200);sampler.close();
   assertEquals("NO_TARGET_REGISTERED",sampler.report().get("status"));
   assertEquals(0L,sampler.report().get("attempts"));
  }
 }
}
