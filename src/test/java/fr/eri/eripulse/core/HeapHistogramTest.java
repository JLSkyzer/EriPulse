package fr.eri.eripulse.core;

import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class HeapHistogramTest {
 @Test void parsesCountsTotalsAndUnattributedArrays() {
  try(var index=ModOriginIndex.scan(List.of())){
   var r=HeapHistogram.parse("num     #instances         #bytes  class name (module)\n   1:  12  120 [B (java.base@17)\n   2:  4  64 java.lang.String (java.base@17)\n   3:  1  32 example.Hidden/0x0000abc\nTotal 17 216\n",index);
   assertEquals("CAPTURED_HISTOGRAM",r.get("status"));assertEquals(true,r.get("totalsConserved"));
   assertEquals(new HeapHistogram.Counter(17,216),r.get("parsedTotal"));assertEquals(3L,r.get("rowsParsed"));
   assertFalse(r.get("classes").toString().contains("0x0000abc"));assertTrue(r.get("byOrigin").toString().contains("ARRAY_NO_OWNER"));
   assertNull(r.get("retainedBytes"));
  }
 }
 @Test void reportsMismatchAsPartial() {
  try(var index=ModOriginIndex.scan(List.of())){
   var r=HeapHistogram.parse("1: 2 32 java.lang.String\nTotal 2 64",index);
   assertEquals("PARTIAL_HISTOGRAM",r.get("status"));assertEquals(false,r.get("totalsConserved"));
  }
 }
 @Test void actualCurrentTestJvmHistogram() {
  try(var index=ModOriginIndex.scan(List.of())){
   var r=HeapHistogram.capture(index);
   assertEquals("CAPTURED_HISTOGRAM",r.get("status"),r.toString().substring(0,Math.min(200,r.toString().length())));
   assertTrue(((Number)r.get("rowsParsed")).longValue()>0);assertTrue(((Number)r.get("inspectionWallNs")).longValue()>0);
   assertTrue(((List<?>)r.get("classes")).stream().map(Object::toString).anyMatch(s->s.contains("java.lang.String")));
  }
 }
}
