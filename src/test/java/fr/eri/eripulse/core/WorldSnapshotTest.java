package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class WorldSnapshotTest {
 @Test void noMutableAlias(){
  var map=new HashMap<String,Integer>();map.put("minecraft:pig",2);
  var dim=new WorldSnapshot.Dimension("minecraft:overworld",10,2,false,map,0);
  var dims=new ArrayList<>(List.of(dim));var s=new WorldSnapshot(10,12,1,1,1,false,dims);
  map.clear();dims.clear();assertEquals(1,s.dimensions().size());assertEquals(2,s.dimensions().get(0).entityTypes().get("minecraft:pig"));assertThrows(UnsupportedOperationException.class,()->s.dimensions().clear());
 }
}
