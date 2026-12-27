package fr.eri.eripulse.core;
import java.util.Arrays;

/** Capture-wide exact worst-frame tail with a fixed primitive heap; no per-frame boxing or file output. */
public final class FrameTailStats {
 public record Summary(String status,long observedFrames,long tailRetained,long slowOver33ms,long slowOver50ms,long slowOver100ms,
                       Double meanIntervalMs,Double equivalentMeanFps,Double p99IntervalMs,Long worstOnePercentCount,
                       Double worstOnePercentMeanMs,Double onePercentLowFps,Long worstPointOnePercentCount,Double pointOnePercentLowFps){}
 private final long[] tail;
 private int size;
 private long count,slow33,slow50,slow100;
 private double sumNs;
 public FrameTailStats(){this(50_001);}
 FrameTailStats(int cap){if(cap<1||cap>50_001)throw new IllegalArgumentException("tail capacity");tail=new long[cap];}
 public synchronized void add(long ns){if(ns<0)return;count++;sumNs+=ns;if(ns>33_333_333L)slow33++;if(ns>50_000_000L)slow50++;if(ns>100_000_000L)slow100++;
  if(size<tail.length){int i=size++;tail[i]=ns;while(i>0){int parent=(i-1)/2;if(tail[parent]<=tail[i])break;long t=tail[i];tail[i]=tail[parent];tail[parent]=t;i=parent;}}
  else if(ns>tail[0]){tail[0]=ns;int i=0;while(true){int left=i*2+1;if(left>=size)break;int right=left+1,small=right<size&&tail[right]<tail[left]?right:left;if(tail[i]<=tail[small])break;long t=tail[i];tail[i]=tail[small];tail[small]=t;i=small;}}
 }
 private static Double reciprocal(Double ms){return ms==null||ms<=0?null:1000.0/ms;}
 private static Double slowMean(long[] sorted,long n){if(n<1||n>sorted.length)return null;double sum=0;for(int i=sorted.length-(int)n;i<sorted.length;i++)sum+=sorted[i]/1e6;return sum/n;}
 public synchronized Summary snapshot(){if(count==0)return new Summary("NO_FRAME_INTERVALS",0,0,0,0,0,null,null,null,null,null,null,null,null);
  Double mean=sumNs/count/1e6;long worst=(count+99)/100,point=(count+999)/1000,p99Rank=count-count/100; // ceil(.99*n) without large multiplication, equal n-floor(n/100)
  long p99FromTop=count-p99Rank;long[] sorted=Arrays.copyOf(tail,size);Arrays.sort(sorted);
  Double p99=p99FromTop<size?sorted[size-1-(int)p99FromTop]/1e6:null;
  Double m=count>=100?slowMean(sorted,worst):null,p=count>=1000?slowMean(sorted,point):null;
  String status=count<100?"INSUFFICIENT_FOR_ONE_PERCENT":worst>size||p99==null?"TAIL_CAP_EXCEEDED":"CAPTURED_EXACT_TAIL";
  return new Summary(status,count,size,slow33,slow50,slow100,mean,reciprocal(mean),p99,count>=100&&worst<=size?worst:null,m,reciprocal(m),count>=1000&&point<=size?point:null,reciprocal(p));
 }
}
