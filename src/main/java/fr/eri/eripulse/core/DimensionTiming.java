package fr.eri.eripulse.core;
import java.util.*;
/** One bounded set of dimension IDs per capture; separate exact Forge event windows, no level references. */
public final class DimensionTiming {
 private static final int LIMIT=32;
 private static final int PER_WINDOW=4096;
 private final Map<String,LatencyWindow> windows=new LinkedHashMap<>();
 private long rejectedSinceDrain;
 public synchronized void add(String dimension,long ns){
  if(dimension==null||dimension.length()>256||ns<0){rejectedSinceDrain++;return;}
  LatencyWindow window=windows.get(dimension);
  if(window==null){if(windows.size()==LIMIT){rejectedSinceDrain++;return;}window=new LatencyWindow(PER_WINDOW);windows.put(dimension,window);}
  window.add(ns);
 }
 public synchronized void unmatched(){rejectedSinceDrain++;}
 public synchronized Snapshot drain(){
  List<Row> entries=new ArrayList<>(windows.size());
  windows.forEach((id,window)->{var s=window.drain();if(s.count()>0||s.dropped()>0)entries.add(new Row(id,s));});
  Snapshot out=new Snapshot(LIMIT,rejectedSinceDrain,List.copyOf(entries));rejectedSinceDrain=0;return out;
 }
 public record Row(String dimension,LatencyWindow.Summary timing){}
 public record Snapshot(int dimensionLimit,long rejectedEntries,List<Row> dimensions){}
}
