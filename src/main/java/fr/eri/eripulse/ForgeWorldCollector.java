package fr.eri.eripulse;
import fr.eri.eripulse.core.WorldSnapshot;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.MinecraftServer;
import java.util.*;

/** Only called during an explicit capture on the server thread. Never loads chunks. */
final class ForgeWorldCollector {
 private static final int MAX_DIMENSIONS=32,MAX_ENTITIES=4096,MAX_TYPES=128;
 private ForgeWorldCollector(){}
 static WorldSnapshot capture(MinecraftServer server,long atMs){
  if(!server.isSameThread())throw new IllegalStateException("server thread");
  long start=System.nanoTime();List<WorldSnapshot.Dimension> dimensions=new ArrayList<>();
  int remaining=MAX_ENTITIES;boolean truncated=false;
  for(var level:server.getAllLevels()){
   if(dimensions.size()>=MAX_DIMENSIONS){truncated=true;break;}
   int count=0,unlisted=0;boolean partial=false;Map<String,Integer> types=new TreeMap<>();
   for(var entity:level.getAllEntities()){
    if(remaining<=0){partial=true;break;}
    remaining--;count++;
    String type=BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString();
    if(types.containsKey(type)||types.size()<MAX_TYPES)types.merge(type,1,Integer::sum);else unlisted++;
   }
   dimensions.add(new WorldSnapshot.Dimension(level.dimension().location().toString(),level.getChunkSource().getLoadedChunksCount(),count,partial,types,unlisted));
  }
  return new WorldSnapshot(atMs,System.nanoTime()-start,server.getPlayerList().getPlayerCount(),server.getTickCount(),dimensions.size(),truncated,dimensions);
 }
}
