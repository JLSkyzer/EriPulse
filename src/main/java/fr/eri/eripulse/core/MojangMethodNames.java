package fr.eri.eripulse.core;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** Derived SRG method-id consensus names, generated from the actual ForgeGradle official mapping.
 * Raw owner/method/descriptor remain the stable evidence. No guessed mapping for ambiguity. */
final class MojangMethodNames {
    private static final Pattern SRG=Pattern.compile("m_[0-9]+_");
    private final Map<String,String> names;
    record Display(String name,String source){}
    MojangMethodNames(Map<String,String> names){this.names=Map.copyOf(names);}
    static MojangMethodNames load(){
        try(InputStream in=MojangMethodNames.class.getResourceAsStream("/eripulse/mojang-method-names.tsv")){
            if(in==null)return new MojangMethodNames(Map.of());
            return read(in);
        }catch(IOException|RuntimeException e){return new MojangMethodNames(Map.of());}
    }
    static MojangMethodNames read(InputStream input)throws IOException{
        Map<String,String> out=new HashMap<>();
        try(var r=new BufferedReader(new InputStreamReader(input,StandardCharsets.UTF_8))){
            if(!"# eripulse Forge 1.20.1 SRG method id consensus (derived)".equals(r.readLine()))throw new IOException("mapping header");
            String line;int rows=0;while((line=r.readLine())!=null){if(++rows>120_000||line.length()>512)throw new IOException("mapping budget");String[] x=line.split("\\t",-1);if(x.length!=2||!SRG.matcher(x[0]).matches()||x[1].isEmpty()||!x[1].matches("[A-Za-z_$][A-Za-z0-9_$]*")||out.putIfAbsent(x[0],x[1])!=null)throw new IOException("invalid mapping");}
        }
        return new MojangMethodNames(out);
    }
    Display display(String owner,String method){
        if(!SRG.matcher(method).matches())return new Display(method,"OBSERVED_NAME");
        // Do not relabel an unrelated mod's method just because it has an SRG-like name.
        if(!owner.startsWith("net.minecraft.")&&!owner.startsWith("com.mojang.blaze3d."))return new Display(method,"UNRESOLVED_SRG_LIKE_NAME");
        String n=names.get(method);return n==null?new Display(method,"UNRESOLVED_SRG"):new Display(n,"FORGE_1_20_1_OFFICIAL_SRG_ID_CONSENSUS");
    }
}