package fr.eri.eripulse.core;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Exact class entry evidence from the already-declared mod archives only. No class loading. */
public final class ModOriginIndex {
    public record Archive(Path path, List<String> modIds) {
        public Archive { Objects.requireNonNull(path); modIds=List.copyOf(modIds); }
    }
    public record Origin(String status, List<String> modIds) {}
    private static final int MAX_ARCHIVES=512, MAX_ENTRIES=300_000, MAX_CLASSES=180_000;
    private final Map<String,Set<String>> classes=new HashMap<>();
    private final Set<String> duplicateClasses=new HashSet<>();
    private int archivesRead, archivesSkipped, entries, classesDropped;
    private boolean budgetExhausted;
    public static ModOriginIndex scan(List<Archive> declared) {
        var index=new ModOriginIndex();
        // File paths never leave this index builder; no search/recurse or extraction.
        for(int i=0;i<declared.size();i++) {
            if(i>=MAX_ARCHIVES || index.budgetExhausted){index.archivesSkipped+=declared.size()-i;break;}
            var a=declared.get(i);
            if(a.modIds().isEmpty() || !Files.isRegularFile(a.path())) {index.archivesSkipped++; continue;}
            try(var zip=new ZipFile(a.path().toFile())) {
                index.archivesRead++;
                var it=zip.entries();
                Set<String> seen=new HashSet<>();
                while(it.hasMoreElements()){
                    if(index.entries>=MAX_ENTRIES){index.budgetExhausted=true;break;}
                    var e=it.nextElement();index.entries++;
                    String n=e.getName();
                    if(e.isDirectory()||!n.endsWith(".class")||n.startsWith("META-INF/")||n.length()>1024||n.contains("..")||n.startsWith("/"))continue;
                    String c=n.substring(0,n.length()-6).replace('/','.');
                    if(index.classes.size()>=MAX_CLASSES&&!index.classes.containsKey(c)){index.classesDropped++;continue;}
                    // Multiple files defining a class are ambiguous, even if they declare the same mod ID.
                    if(seen.add(c)&&index.classes.containsKey(c))index.duplicateClasses.add(c);
                    index.classes.computeIfAbsent(c,k->new TreeSet<>()).addAll(a.modIds());
                }
            }catch(IOException|RuntimeException e){index.archivesSkipped++;}
        }
        return index;
    }
    public Origin resolve(String cls) {
        if(cls==null)return new Origin("UNKNOWN",List.of());
        if(cls.startsWith("java.")||cls.startsWith("jdk.")||cls.startsWith("sun.")||cls.startsWith("javax."))return new Origin("JVM_CLASS",List.of());
        if(cls.startsWith("net.minecraft."))return new Origin("MINECRAFT_CLASS_MAY_BE_TRANSFORMED",List.of());
        if(cls.startsWith("net.minecraftforge.")||cls.startsWith("cpw.mods."))return new Origin("LOADER_CLASS_MAY_BE_TRANSFORMED",List.of());
        Set<String> mods=classes.get(cls);
        if(mods==null)return new Origin("UNKNOWN_OR_TRANSFORMED_OR_UNINDEXED",List.of());
        return new Origin(mods.size()==1&&!duplicateClasses.contains(cls)?"DECLARED_ARCHIVE_CLASS":"AMBIGUOUS_ARCHIVE_CLASS",List.copyOf(mods));
    }
    public Map<String,Object> coverage(){
        return Map.of("archivesRead",archivesRead,"archivesSkipped",archivesSkipped,"entriesInspected",entries,"indexedClasses",classes.size(),
            "duplicateClasses",duplicateClasses.size(),"classesDropped",classesDropped,"budgetExhausted",budgetExhausted,
            "note","Archive entry evidence only; not a runtime code-source or proof of injection ownership.");
    }
}
