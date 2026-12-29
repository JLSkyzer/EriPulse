package fr.eri.eripulse.core;

import java.util.*;

/** Attribution is per declared-origin bucket, not proof of injected-code ownership. */
final class OriginRanking {
    private record Key(String status,List<String> modIds) {}
    private static final class Totals {
        final long[] self=new long[3], inclusive=new long[3];
        void add(long[] to,long[] row,int offset){for(int i=0;i<3;i++){long v=row[2+i*3+offset];to[i]=v>Long.MAX_VALUE-to[i]?Long.MAX_VALUE:to[i]+v;}}
    }
    private static Key key(Map<String,Object> frame){
        var o=(ModOriginIndex.Origin)frame.get("origin");
        var ids=o.modIds().stream().distinct().sorted().toList();
        return new Key(o.status(),ids);
    }
    static Map<String,Object> group(List<long[]> rows,List<Map<String,Object>> frames){
        Map<Key,Totals> totals=new LinkedHashMap<>();
        Key[] keys=new Key[rows.size()];
        long[] omitted=new long[3];
        for(int i=0;i<rows.size();i++){
            long[] row=rows.get(i);
            for(int j=0;j<3;j++){long v=row[4+j*3];omitted[j]=v>Long.MAX_VALUE-omitted[j]?Long.MAX_VALUE:omitted[j]+v;}
            if(i==0)continue;
            Key k=key(frames.get((int)row[1]));keys[i]=k;
            Totals t=totals.computeIfAbsent(k,z->new Totals());t.add(t.self,row,1);
            // Count an origin once per root-to-leaf path, including recursion and re-entry.
            boolean ancestor=false;for(int parent=(int)row[0];parent>0;parent=(int)rows.get(parent)[0])if(k.equals(keys[parent])){ancestor=true;break;}
            if(!ancestor)t.add(t.inclusive,row,0);
        }
        var rank=new ArrayList<Map<String,Object>>();
        totals.entrySet().stream().sorted(Comparator.<Map.Entry<Key,Totals>>comparingLong(e->e.getValue().self[0]).reversed().thenComparing(e->e.getKey().status).thenComparing(e->String.join(",",e.getKey().modIds))).forEach(e->{var k=e.getKey();var t=e.getValue();rank.add(Map.of("originStatus",k.status,"modIds",k.modIds,"selfCount",t.self[0],"inclusiveCount",t.inclusive[0],"selfDurationNs",t.self[1],"inclusiveDurationNs",t.inclusive[1],"selfWeightBytes",t.self[2],"inclusiveWeightBytes",t.inclusive[2]));});
        return Map.of("scope","DECLARED_ORIGIN_PER_RETAINED_EVENT_PATH_NOT_MIXIN_OWNERSHIP","rows",rank,"unattributedOmittedCount",omitted[0],"unattributedOmittedDurationNs",omitted[1],"unattributedOmittedWeightBytes",omitted[2],"notes",List.of("Self metrics plus omitted conserve the group root. Inclusive metrics count an origin at most once per retained stack; different origins overlap. Ambiguous archives remain a combined candidate bucket, not charged to each mod. CPU sample counts are not CPU milliseconds."));
    }
}