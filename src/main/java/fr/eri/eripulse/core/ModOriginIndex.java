package fr.eri.eripulse.core;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Exact lookup of observed class entries in declared mod archives; no class loading or extraction. */
public final class ModOriginIndex implements AutoCloseable {
    public record Archive(Path path,List<String> modIds) {
        public Archive {Objects.requireNonNull(path);modIds=List.copyOf(modIds);}
    }
    public record Origin(String status,List<String> modIds) {}
    private record OpenArchive(ZipFile zip,List<String> modIds){}
    private static final int MAX_ARCHIVES=1024, MAX_CLASS_QUERIES=25_000;
    private final List<Archive> declared;
    private final List<OpenArchive> open=new ArrayList<>();
    private final Map<String,Origin> cache=new HashMap<>();
    private int archivesRead,archivesSkipped,classesDropped,indexedClasses,duplicates;
    private long entryLookups;
    private boolean started,closed,budgetExhausted;
    private ModOriginIndex(List<Archive> archives){
        Objects.requireNonNull(archives);int count=Math.min(archives.size(),MAX_ARCHIVES);
        declared=List.copyOf(archives.subList(0,count));archivesSkipped=archives.size()-count;budgetExhausted=archivesSkipped>0;
    }
    /** Deliberately stores declarations only. Opening archives is deferred until JFR export. */
    public static ModOriginIndex scan(List<Archive> declared){return new ModOriginIndex(declared);}
    private void prepare(){
        if(closed)throw new IllegalStateException("origin index closed");if(started)return;started=true;
        for(Archive a:declared){
            if(a.modIds().isEmpty()||!Files.isRegularFile(a.path())){archivesSkipped++;continue;}
            try{open.add(new OpenArchive(new ZipFile(a.path().toFile()),a.modIds()));archivesRead++;}
            catch(IOException|RuntimeException ex){archivesSkipped++;}
        }
    }
    public Origin resolve(String cls){
        if(cls==null)return new Origin("UNKNOWN",List.of());
        if(cls.startsWith("java.")||cls.startsWith("jdk.")||cls.startsWith("sun.")||cls.startsWith("javax."))return new Origin("JVM_CLASS",List.of());
        if(cls.startsWith("net.minecraft."))return new Origin("MINECRAFT_CLASS_MAY_BE_TRANSFORMED",List.of());
        if(cls.startsWith("net.minecraftforge.")||cls.startsWith("cpw.mods."))return new Origin("LOADER_CLASS_MAY_BE_TRANSFORMED",List.of());
        if(cls.length()>1024||cls.isBlank()||cls.contains("/")||cls.contains("\\")||cls.contains(".."))return new Origin("UNKNOWN_OR_TRANSFORMED_OR_UNINDEXED",List.of());
        prepare();Origin cached=cache.get(cls);if(cached!=null)return cached;
        if(cache.size()>=MAX_CLASS_QUERIES){budgetExhausted=true;classesDropped++;return new Origin("UNAVAILABLE_CLASS_QUERY_BUDGET",List.of());}
        String entry=cls.replace('.','/')+".class";Set<String> mods=new TreeSet<>();int definitions=0;boolean failed=false;
        for(OpenArchive a:open){
            entryLookups++;
            try{var e=a.zip.getEntry(entry);if(e!=null&&!e.isDirectory()){definitions++;mods.addAll(a.modIds);}}
            catch(RuntimeException ex){failed=true;}
        }
        if(definitions>1)duplicates++;if(!mods.isEmpty())indexedClasses++;
        String status=mods.isEmpty()?"UNKNOWN_OR_TRANSFORMED_OR_UNINDEXED":definitions>1||mods.size()>1?"AMBIGUOUS_ARCHIVE_CLASS":archivesSkipped>0||failed?"PARTIAL_ARCHIVE_CLASS":"DECLARED_ARCHIVE_CLASS";
        if(failed)budgetExhausted=true;
        Origin result=new Origin(status,List.copyOf(mods));cache.put(cls,result);return result;
    }
    public Map<String,Object> coverage(){
        prepare();Map<String,Object> out=new LinkedHashMap<>();out.put("strategy","EXACT_OBSERVED_CLASS_ARCHIVE_LOOKUP_AT_EXPORT");
        out.put("archivesRead",archivesRead);out.put("archivesSkipped",archivesSkipped);out.put("entriesInspected",0);out.put("entryLookups",entryLookups);
        out.put("uniqueClassQueries",cache.size());out.put("maxClassQueries",MAX_CLASS_QUERIES);out.put("indexedClasses",indexedClasses);
        out.put("duplicateClasses",duplicates);out.put("classesDropped",classesDropped);out.put("budgetExhausted",budgetExhausted);
        out.put("note","Exact root class entry lookup against all opened declared archives; not runtime code-source or proof of injection ownership. Partial coverage cannot establish unique ownership. No resource enumeration or class loading.");return out;
    }
    @Override public void close(){if(closed)return;closed=true;for(OpenArchive a:open)try{a.zip.close();}catch(IOException ignored){}open.clear();}
}
