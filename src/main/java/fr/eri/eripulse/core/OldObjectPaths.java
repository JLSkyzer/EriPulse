package fr.eri.eripulse.core;

import jdk.jfr.consumer.RecordedClass;
import jdk.jfr.consumer.RecordedEvent;
import jdk.jfr.consumer.RecordedObject;
import java.util.*;

/** Privacy-preserving subset of JDK 17 OldObjectSample reference-chain metadata.
 * Never serializes raw RecordedObject, object description, address, field values,
 * root description, thread name, or arbitrary JFR payload.
 */
final class OldObjectPaths {
    private static final int MAX_SAMPLES=256, MAX_HOPS=32;
    private final List<Map<String,Object>> rows=new ArrayList<>();
    private long observed,omitted,truncated,noRoot,invalid;
    private static Map<String,Object> map(Object... args){
        Map<String,Object> m=new LinkedHashMap<>();
        for(int i=0;i<args.length;i+=2)m.put((String)args[i],args[i+1]);
        return m;
    }
    private static Object field(RecordedObject o,String key){
        return o!=null&&o.hasField(key)?o.getValue(key):null;
    }
    private static RecordedObject obj(RecordedObject o,String key){
        Object v=field(o,key);return v instanceof RecordedObject r?r:null;
    }
    private static String identifier(Object v){
        if(!(v instanceof String s)||s.length()>1024||!s.matches("[A-Za-z0-9_$.;\\[\\]\\-]+"))return null;
        return s;
    }
    private static String cls(RecordedObject o){
        Object type=field(o,"type");return type instanceof RecordedClass c?identifier(c.getName()):null;
    }
    private static Object enumLabel(RecordedObject o,String key){
        Object v=field(o,key);if(v instanceof RecordedObject child)v=field(child,key);
        if(v instanceof String s&&s.length()<=80&&s.matches("[A-Za-z0-9 _()\\-]+"))return s;
        return null;
    }
    void observe(RecordedEvent event,ModOriginIndex origins){
        if(!"jdk.OldObjectSample".equals(event.getEventType().getName()))throw new IllegalArgumentException("event type");
        observed++;if(rows.size()>=MAX_SAMPLES){omitted++;return;}
        try{
            RecordedObject cur=obj(event,"object"); String sampled=cls(cur);
            var path=new ArrayList<Map<String,Object>>();
            boolean cut=false;
            for(int i=0;cur!=null&&i<MAX_HOPS;i++){
                String name=cls(cur);
                var ref=obj(cur,"referrer");var holder=obj(ref,"object");
                String fieldName=identifier(field(obj(ref,"field"),"name"));
                Object skip=field(ref,"skip");
                path.add(map("class",name,"origin",name==null?null:origins.resolve(name),"referrerField",fieldName,
                    "referrerArray",obj(ref,"array")!=null,"skippedHops",skip instanceof Number n?Math.max(0,n.intValue()):null));
                cur=holder;
            }
            if(cur!=null){cut=true;truncated++;}
            var root=obj(event,"root");
            if(root==null)noRoot++;
            Long age=event.hasField("objectAge")?Math.max(0,event.getDuration("objectAge").toMillis()):null;
            rows.add(map("sampledClass",sampled,"ageMs",age,"pathLeafFirst",path,"pathTruncated",cut,"rootPresent",root!=null,
                    "rootSystem",enumLabel(root,"system"),"rootType",enumLabel(root,"type")));
        }catch(RuntimeException ex){invalid++;}
    }
    Map<String,Object> report(boolean requested,boolean supported){
        String status=!requested?"NOT_REQUESTED":!supported?"UNSUPPORTED":observed==0?"NO_OLD_OBJECT_SAMPLES":omitted+truncated+noRoot+invalid>0?"PARTIAL_SAMPLED_ROOT_PATHS":"CAPTURED_SAMPLED_ROOT_PATHS";
        return map("status",status,"observed",observed,"retained",rows.size(),"omitted",omitted,"truncatedPaths",truncated,
            "missingRoots",noRoot,"invalid",invalid,"sampleLimit",MAX_SAMPLES,"pathHopLimit",MAX_HOPS,"samples",rows,"retainedBytes",null,
            "note","JFR samples surviving objects and may miss leaks. Path is a sampled reference chain, not a full graph or dominator retained size; skipped hops and absent roots remain explicit.");
    }
}
