package fr.eri.eripulse.core;
import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class CaptureContextTest {
 @SuppressWarnings("unchecked") @Test void boundedLocalContextAndChanges(){var c=new CaptureContext();assertEquals(false,c.report().get("modsObserved"));c.mods(List.of(new CaptureContext.ModVersion("minecraft","1.20.1"),new CaptureContext.ModVersion("example","2.0"),new CaptureContext.ModVersion("bad/id","1")));c.settings(0,Map.of("renderDistance",8,"secret","never"));c.settings(100,Map.of("renderDistance",10));c.settings(200,Map.of("renderDistance",10));assertEquals(1,c.report().get("modsOmitted"));assertEquals(Map.of("renderDistance",8),c.report().get("initialSettings"));assertEquals(Map.of("renderDistance",10),c.report().get("lastSettings"));assertEquals(1,((List<?>)c.report().get("settingChanges")).size());assertFalse(c.mark(0,"\n\t"));for(int i=0;i<128;i++)assertTrue(c.mark(i,"inventory open"));assertFalse(c.mark(129,"too many"));assertEquals(1,c.report().get("markersOmitted"));assertEquals(128,((List<?>)c.report().get("markers")).size());}
}