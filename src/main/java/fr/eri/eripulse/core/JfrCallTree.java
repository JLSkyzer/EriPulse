package fr.eri.eripulse.core;

import jdk.jfr.consumer.RecordedFrame;
import java.util.*;
import java.util.function.IntFunction;

/** Export-worker-only call trie over all retained events, not the legacy sample quota. */
final class JfrCallTree {
    record FrameKey(String owner,String method,String descriptor) {
        static FrameKey from(RecordedFrame f) {
            var m=f.getMethod();
            if(m==null||m.getType()==null)return UNKNOWN;
            String owner=m.getType().getName(),method=m.getName(),descriptor=m.getDescriptor();
            if(owner==null||owner.length()>1024||method==null||method.length()>512||descriptor==null||descriptor.length()>2048)return UNKNOWN;
            return new FrameKey(owner,method,descriptor);
        }
    }
    private static final FrameKey UNKNOWN=new FrameKey("<unknown frame>","","");
    private static final FrameKey TRUNCATED=new FrameKey("<JFR omitted ancestors>","","");
    private record GroupKey(String type,String role){}
    private static final List<String> COLUMNS=List.of("parent","frame","inclusiveCount","selfCount","omittedCount","inclusiveDurationNs","selfDurationNs","omittedDurationNs","inclusiveWeightBytes","selfWeightBytes","omittedWeightBytes");
    private static final class Metrics {
        long count,duration,weight;
        void add(long d,long w){count=sat(count,1);duration=sat(duration,d);weight=sat(weight,w);}
        static long sat(long a,long b){return b<=0?a:a>Long.MAX_VALUE-b?Long.MAX_VALUE:a+b;}
    }
    private static final class Node {
        final int id,parent;final FrameKey frame;final Metrics total=new Metrics(),self=new Metrics(),omitted=new Metrics();
        Map<FrameKey,Node> children;
        Node(int id,int parent,FrameKey frame){this.id=id;this.parent=parent;this.frame=frame;}
    }
    private static final class Group {
        final int limit;final List<Node> nodes=new ArrayList<>();final Node root=new Node(0,-1,null);
        long missing,sourceTruncated,nodeBudgetOmitted,unknownFrameEvents;
        Group(int limit){this.limit=limit;nodes.add(root);}
        Node child(Node parent,FrameKey frame){
            Node n=parent.children==null?null:parent.children.get(frame);if(n!=null)return n;
            if(nodes.size()>=limit)return null;
            if(parent.children==null)parent.children=new HashMap<>();
            n=new Node(nodes.size(),parent.id,frame);nodes.add(n);parent.children.put(frame,n);return n;
        }
    }
    private final Map<GroupKey,Group> groups=new LinkedHashMap<>();
    private final Integer testLimit;
    JfrCallTree(){testLimit=null;}
    JfrCallTree(int limit){if(limit<1)throw new IllegalArgumentException("limit");testLimit=limit;}
    private int limit(String type,String role){
        if(testLimit!=null)return testLimit;
        boolean main=role.equals("SERVER_MAIN")||role.equals("RENDER_MAIN");
        return switch(type){
            case "jdk.ExecutionSample" -> main?16000:8000;
            case "jdk.NativeMethodSample" -> main?8000:4000;
            case "jdk.ObjectAllocationSample" -> main?8000:4000;
            default -> 1000;
        };
    }
    void observe(String type,String role,List<RecordedFrame> frames,boolean truncated,long duration,long bytes){
        aggregate(type,role,frames.size(),i->FrameKey.from(frames.get(i)),truncated,duration,bytes);
    }
    void observeFrames(String type,String role,List<FrameKey> leafFirst,boolean truncated,long duration,long bytes){
        aggregate(type,role,leafFirst.size(),leafFirst::get,truncated,duration,bytes);
    }
    private void aggregate(String type,String role,int count,IntFunction<FrameKey> frameAt,boolean truncated,long duration,long bytes){
        if(duration<0||bytes<0)throw new IllegalArgumentException("negative metric");
        Group g=groups.computeIfAbsent(new GroupKey(type,role),k->new Group(limit(type,role)));Node current=g.root;current.total.add(duration,bytes);
        if(truncated)g.sourceTruncated++;
        if(count==0){g.missing++;current.omitted.add(duration,bytes);return;}
        boolean unknown=false;
        for(int i=truncated?count:count-1;i>=0;i--){
            FrameKey key=i==count?TRUNCATED:Objects.requireNonNull(frameAt.apply(i));unknown|=key.equals(UNKNOWN);
            Node n=g.child(current,key);if(n==null){current.omitted.add(duration,bytes);g.nodeBudgetOmitted++;if(unknown)g.unknownFrameEvents++;return;}
            current=n;current.total.add(duration,bytes);
        }
        if(unknown)g.unknownFrameEvents++;
        current.self.add(duration,bytes);
    }
    Map<String,Object> report(ModOriginIndex origins){
        Map<FrameKey,Integer> ids=new LinkedHashMap<>();List<Map<String,Object>> dictionary=new ArrayList<>(),out=new ArrayList<>();
        long all=0,omitted=0,missing=0,truncated=0,unknown=0,nodes=0; MojangMethodNames methodNames=MojangMethodNames.load();
        for(var e:groups.entrySet()){
            Group g=e.getValue();List<long[]> rows=new ArrayList<>(g.nodes.size());
            for(Node n:g.nodes){
                int frame=-1;if(n.frame!=null){Integer previous=ids.get(n.frame);if(previous==null){previous=dictionary.size();ids.put(n.frame,previous);boolean special=n.frame.equals(UNKNOWN)||n.frame.equals(TRUNCATED);var display=methodNames.display(n.frame.owner,n.frame.method);dictionary.add(Map.of("class",n.frame.owner,"method",n.frame.method,"displayMethod",display.name(),"methodNameSource",display.source(),"descriptor",n.frame.descriptor,"origin",special?new ModOriginIndex.Origin("UNKNOWN",List.of()):origins.resolve(n.frame.owner)));}frame=previous;}
                rows.add(new long[]{n.parent,frame,n.total.count,n.self.count,n.omitted.count,n.total.duration,n.self.duration,n.omitted.duration,n.total.weight,n.self.weight,n.omitted.weight});
            }
            all+=g.root.total.count;omitted+=g.nodeBudgetOmitted;missing+=g.missing;truncated+=g.sourceTruncated;unknown+=g.unknownFrameEvents;nodes+=g.nodes.size();
            out.add(Map.of("type",e.getKey().type,"role",e.getKey().role,"nodeLimit",g.limit,"rows",rows,"missingStackEvents",g.missing,"sourceTruncatedEvents",g.sourceTruncated,"nodeBudgetOmittedEvents",g.nodeBudgetOmitted,"unknownFrameEvents",g.unknownFrameEvents,"originRanking",OriginRanking.group(rows,dictionary)));
        }
        return Map.ofEntries(Map.entry("status",omitted+missing+truncated+unknown>0?"PARTIAL_RETAINED_CALL_TREE":"CAPTURED_RETAINED_CALL_TREE"),Map.entry("schema",1),Map.entry("eventCount",all),Map.entry("nodeCount",nodes),Map.entry("missingStackEvents",missing),Map.entry("sourceTruncatedEvents",truncated),Map.entry("nodeBudgetOmittedEvents",omitted),Map.entry("unknownFrameEvents",unknown),Map.entry("columns",COLUMNS),Map.entry("frames",dictionary),Map.entry("groups",out),Map.entry("notes",List.of("Parent-to-leaf, row index is node ID; root parent/frame=-1. Inclusive = self + omitted + direct children for each metric unless numeric saturation. Every retained JFR event contributes to exactly one group root. Source-truncated ancestors are represented as an explicit marker, never inferred. Counts for CPU samples are statistical, not CPU milliseconds; duration/weight are event metrics, not additive across types. Origin is declared class candidate, not mixin ownership.")));
    }
}
