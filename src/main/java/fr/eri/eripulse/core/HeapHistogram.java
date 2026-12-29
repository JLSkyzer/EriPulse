package fr.eri.eripulse.core;

import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.regex.*;
import javax.management.ObjectName;

/** Explicitly requested, process-wide HotSpot histogram. May pause all game threads.
 * Does not read object contents, heap dump, other processes, or remote JMX.
 */
final class HeapHistogram {
    private static final Pattern ROW=Pattern.compile("^\\s*(\\d+):\\s+(\\d+)\\s+(\\d+)\\s+(\\S+)(?:\\s+.*)?$");
    private static final Pattern TOTAL=Pattern.compile("^\\s*Total\\s+(\\d+)\\s+(\\d+)\\s*$");
    private static final int MAX_ROWS=25_000, MAX_INPUT_CHARS=16_000_000;
    private static final String UNKNOWN="UNKNOWN_OR_TRANSFORMED_OR_UNINDEXED";
    record Counter(long instances,long shallowBytes) {
        Counter add(long n,long b){return new Counter(Math.addExact(instances,n),Math.addExact(shallowBytes,b));}
    }
    record ClassRow(long rank,String className,long instances,long shallowBytes,ModOriginIndex.Origin origin){}
    private static Map<String,Object> map(Object... args){
        Map<String,Object> out=new LinkedHashMap<>();
        for(int i=0;i<args.length;i+=2)out.put((String)args[i],args[i+1]);
        return out;
    }
    /** Current JVM MBean only; default histogram inspects live objects. */
    static Map<String,Object> capture(ModOriginIndex origins){
        long start=System.nanoTime();String text;
        try{
            var server=ManagementFactory.getPlatformMBeanServer();
            var value=server.invoke(new ObjectName("com.sun.management:type=DiagnosticCommand"),"gcClassHistogram",
                new Object[]{new String[0]},new String[]{String[].class.getName()});
            if(!(value instanceof String result))return map("status","UNAVAILABLE_UNEXPECTED_RETURN","inspectionWallNs",System.nanoTime()-start);
            text=result;
        }catch(Exception|LinkageError ex){return map("status","UNAVAILABLE_"+ex.getClass().getSimpleName(),"inspectionWallNs",System.nanoTime()-start);}
        long inspection=System.nanoTime()-start,parseStart=System.nanoTime();
        try{
            var out=parse(text,origins);
            out.put("inspectionWallNs",inspection);out.put("analysisWallNs",System.nanoTime()-parseStart);
            return out;
        }catch(RuntimeException ex){return map("status","UNAVAILABLE_"+ex.getClass().getSimpleName(),"inspectionWallNs",inspection,"analysisWallNs",System.nanoTime()-parseStart);}
    }
    static Map<String,Object> parse(String text,ModOriginIndex origins){
        if(text==null||text.length()>MAX_INPUT_CHARS)return map("status","UNAVAILABLE_INPUT_BUDGET","inputCharacterLimit",MAX_INPUT_CHARS);
        List<ClassRow> classes=new ArrayList<>();
        Map<String,Counter> buckets=new TreeMap<>();
        Counter total=new Counter(0,0),reported=null,unlisted=new Counter(0,0);
        long parsed=0,omitted=0,invalid=0;
        for(var it=text.lines().iterator();it.hasNext();){
            String line=it.next();Matcher row=ROW.matcher(line),sum=TOTAL.matcher(line);
            if(sum.matches()){if(reported!=null)invalid++;reported=new Counter(Long.parseLong(sum.group(1)),Long.parseLong(sum.group(2)));continue;}
            if(!row.matches()){if(line.stripLeading().matches("^\\d+:.*"))invalid++;continue;}
            long rank=Long.parseLong(row.group(1)),n=Long.parseLong(row.group(2)),b=Long.parseLong(row.group(3));
            parsed++;total=total.add(n,b);
            if(rank!=parsed)invalid++;
            if(classes.size()>=MAX_ROWS){omitted++;unlisted=unlisted.add(n,b);continue;}
            String name=row.group(4);ModOriginIndex.Origin origin=originFor(name,origins);
            // Hidden-class address or unusual token is never serialized.
            String safe=name.length()<=1024&&name.matches("[A-Za-z0-9_$.;\\[\\]\\-]+")?name:"<unavailable class name>";
            classes.add(new ClassRow(rank,safe,n,b,origin));
            String key=origin.status().equals("DECLARED_ARCHIVE_CLASS")&&origin.modIds().size()==1?"MOD:"+origin.modIds().get(0):"UNATTRIBUTED:"+origin.status();
            buckets.merge(key,new Counter(n,b),(a,c)->a.add(c.instances,c.shallowBytes));
        }
        if(omitted>0)buckets.put("UNATTRIBUTED:CLASS_ROW_BUDGET",unlisted);
        boolean conserved=reported!=null&&reported.equals(total);
        List<Map<String,Object>> byOrigin=new ArrayList<>();
        buckets.entrySet().stream().sorted((a,b)->Long.compare(b.getValue().shallowBytes,a.getValue().shallowBytes)).forEach(e->byOrigin.add(map("key",e.getKey(),"instances",e.getValue().instances,"shallowBytes",e.getValue().shallowBytes)));
        return map("status",parsed==0?"UNAVAILABLE_NO_HISTOGRAM_ROWS":conserved&&invalid==0&&omitted==0?"CAPTURED_HISTOGRAM":"PARTIAL_HISTOGRAM",
            "source","HOTSPOT_CURRENT_JVM_GC_CLASS_HISTOGRAM","scope","LIVE_OBJECTS_DEFAULT_INSPECTION_HIGH_IMPACT",
            "rowsParsed",parsed,"rowsOmitted",omitted,"invalidRows",invalid,"rowLimit",MAX_ROWS,"inputCharacterLimit",MAX_INPUT_CHARS,
            "parsedTotal",total,"reportedTotal",reported,"totalsConserved",conserved,"classes",classes,"byOrigin",byOrigin,"originCoverage",origins.coverage(),
            "retainedBytes",null,"note","Counts and shallow size only; no dominator or retained-size inference. Mod attribution is declared class candidate, not owner of referenced objects. Arrays are not attributed to the component's mod. Inspection may pause the JVM; duration measured is wall time, not exact pause.");
    }
    private static ModOriginIndex.Origin originFor(String name,ModOriginIndex origins){
        if(name.startsWith("["))return new ModOriginIndex.Origin("ARRAY_NO_OWNER",List.of());
        if(name.length()>1024||name.contains("/")||!name.matches("[A-Za-z0-9_$.\\-]+"))return new ModOriginIndex.Origin(UNKNOWN,List.of());
        return origins.resolve(name);
    }
}
