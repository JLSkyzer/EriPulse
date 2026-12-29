package fr.eri.eripulse.instrument;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public class BindingFixture{
 static void require(boolean ok,String message){if(!ok)throw new AssertionError(message);}
 static long n(Map<?,?> m,String field){return ((Number)m.get(field)).longValue();}
 static long total(Map<?,?> m,String field){return n((Map<?,?>)m.get("total"),field);}
 public static void main(String[] args)throws Exception{
  var ready=new CountDownLatch(2);var proceed=new CountDownLatch(1);
  var ids=new AtomicLongArray(2);var tokens=new AtomicLongArray(2);var epochs=new AtomicLongArray(2);
  var failure=new AtomicReference<Throwable>();
  Thread[] t=new Thread[2];
  for(int i=0;i<2;i++){final int ix=i;t[i]=new Thread(()->{
   try{long id=Thread.currentThread().getId();ids.set(ix,id);long g=MixinBridge.begin(id);require(g>0,"bind");epochs.set(ix,g);
    for(int j=0;j<10000;j++){long k=MixinBridge.enter("qa_"+ix);require(k!=0,"bound ignored");MixinBridge.exit(k);}
    tokens.set(ix,MixinBridge.enter("inflight"));ready.countDown();proceed.await();
    MixinBridge.exit(tokens.get(ix));
    require(MixinBridge.enter("stopped")==0,"stopped admitted");
    long newG=MixinBridge.begin(id);require(newG>g,"generation");
    long k=MixinBridge.enter("new");MixinBridge.exit(k);
    var own=MixinBridge.stop(id,newG);require(total(own,"count")==1&&n(own,"inFlightAtStop")==0,"rebinding contaminated");
   }catch(Throwable error){failure.compareAndSet(null,error);ready.countDown();}
  });t[i].start();}
  require(ready.await(10,TimeUnit.SECONDS),"workers timeout");
  try{
   for(int i=0;i<10000;i++){require(MixinBridge.enter("unbound")==0,"foreign thread admitted");require(MixinBridge.enterListener(new Object(),new Object())==0,"foreign listener admitted");}
   require(MixinBridge.begin(Thread.currentThread().getId())==0,"third binding admitted");
   for(int i=0;i<2;i++){
    var snap=MixinBridge.stop(ids.get(i),epochs.get(i));
    require(total(snap,"count")==10000&&n(snap,"started")==10001&&n(snap,"inFlightAtStop")==1&&n(snap,"unmatched")==0,"cross-thread sealing/conservation");
    long count=0,wall=0;for(Object row:(List<?>)snap.get("rows")){var timing=(Map<?,?>)((Map<?,?>)row).get("timing");count+=n(timing,"count");wall+=n(timing,"wallNs");}
    require(count==total(snap,"count")&&wall==total(snap,"wallNs"),"row conservation");
    require("AFTER_THREAD_BINDING_BEFORE_ACCOUNTING".equals(snap.get("bridgeProbeClockScope")),"cost scope not explicit");
   }
  }finally{proceed.countDown();for(Thread thread:t)thread.join(5000);}
  if(failure.get()!=null)throw new AssertionError(failure.get());
  for(Thread thread:t)require(!thread.isAlive(),"worker leak");
  System.out.println("ERIPULSE_BINDING_FIXTURE_PASS");
 }
}
