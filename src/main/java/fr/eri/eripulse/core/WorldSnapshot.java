package fr.eri.eripulse.core;
import java.util.*;

/** Immutable bounded game-state observations, with no identity, coordinates or world data payload. */
public record WorldSnapshot(long atMs,long collectorWorkNs,int players,int serverTick,
                            int dimensionsObserved,boolean dimensionsTruncated,
                            List<Dimension> dimensions) {
 public WorldSnapshot{dimensions=List.copyOf(dimensions);}
 public record Dimension(String id,int loadedChunks,int entitiesObserved,boolean entitiesTruncated,Map<String,Integer> entityTypes,int unlistedTypeCount) {
  public Dimension{entityTypes=Map.copyOf(entityTypes);}
 }
}
