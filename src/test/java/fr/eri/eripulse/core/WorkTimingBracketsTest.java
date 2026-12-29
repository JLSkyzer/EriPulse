package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class WorkTimingBracketsTest{
 @Test void balancesNestedCallsAndExplicitlyCountsAbandonedAndInFlight(){
  var side=WorkTimingRouter.Side.SERVER;var kind=WorkTiming.Kind.ENTITY_TICK;var h=WorkTimingBrackets.Hook.ENTITY_ROOT;
  var r=WorkTimingRouter.begin(side,System.nanoTime());assertNotNull(r);
  Object parent=new Object(),child=new Object(),leftOpen=new Object();
  try{
   WorkTimingBrackets.begin(h,parent,side,kind,"parent",null);
   WorkTimingBrackets.begin(h,child,side,kind,"child",null);
   WorkTimingBrackets.end(h,parent); // caught exception unwound child, parent still completed
   WorkTimingBrackets.begin(h,leftOpen,side,kind,"open",null);
   var p=WorkTimingRouter.end(r);
   assertEquals(3,p.started());assertEquals(1,p.completed());assertEquals(1,p.abandoned());assertEquals(1,p.inFlightAtStop());
   assertEquals(1,p.timing().kinds().get(0).total().count());
   assertEquals("parent",p.timing().kinds().get(0).types().get(0).id());
   WorkTimingBrackets.end(h,leftOpen);assertEquals(p,WorkTimingRouter.end(r));
  }finally{WorkTimingRouter.detach(r);WorkTimingBrackets.clearThread();}
 }
}
