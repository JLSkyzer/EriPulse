import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import org.objectweb.asm.*;
import org.objectweb.asm.commons.*;
/** Build-only relocator. ASM is isolated from Forge/ModLauncher; no bootstrap classes in the agent JAR. */
public final class ShadeAgent {
    private static final Remapper MAP = new Remapper(){@Override public String map(String n){return n.startsWith("org/objectweb/asm/")?"fr/eri/eripulse/instrument/shaded/asm/"+n.substring("org/objectweb/asm/".length()):n;}};
    private static void add(JarOutputStream out,Set<String> seen,String n,byte[] bytes)throws IOException{if(!seen.add(n))throw new IOException("duplicate "+n);JarEntry e=new JarEntry(n);e.setTime(0);out.putNextEntry(e);out.write(bytes);out.closeEntry();}
    private static void cls(JarOutputStream out,Set<String> seen,byte[] b)throws IOException{ClassReader r=new ClassReader(b);ClassWriter w=new ClassWriter(0);r.accept(new ClassRemapper(w,MAP),0);add(out,seen,MAP.mapType(r.getClassName())+".class",w.toByteArray());}
    public static void main(String[] args)throws Exception{
        if(args.length!=5)throw new IllegalArgumentException("classes output license asm asm-tree");
        Path root=Path.of(args[0]),target=Path.of(args[1]),license=Path.of(args[2]);Files.createDirectories(target.toAbsolutePath().getParent());
        Path temp=Files.createTempFile(target.toAbsolutePath().getParent(),"agent-", ".tmp");
        try{
            Manifest mf=new Manifest();mf.getMainAttributes().putValue("Manifest-Version","1.0");mf.getMainAttributes().putValue("Premain-Class","fr.eri.eripulse.instrument.MixinTimingAgent");mf.getMainAttributes().putValue("Boot-Class-Path","eripulse-mixin-bridge.jar");
            ByteArrayOutputStream manifest=new ByteArrayOutputStream();mf.write(manifest);
            try(JarOutputStream out=new JarOutputStream(Files.newOutputStream(temp))){Set<String> seen=new HashSet<>();add(out,seen,"META-INF/MANIFEST.MF",manifest.toByteArray());add(out,seen,"META-INF/licenses/ASM-LICENSE.txt",Files.readAllBytes(license));
                try(var files=Files.walk(root)){for(Path p:files.filter(Files::isRegularFile).filter(x->x.toString().endsWith(".class")).sorted().toList()){if(p.getFileName().toString().startsWith("MixinBridge"))throw new IOException("unexpected bootstrap class");cls(out,seen,Files.readAllBytes(p));}}
                for(int i=3;i<args.length;i++){try(JarFile z=new JarFile(args[i])){for(JarEntry e:Collections.list(z.entries()).stream().sorted(Comparator.comparing(JarEntry::getName)).toList()){if(e.getName().startsWith("org/objectweb/asm/")&&e.getName().endsWith(".class")){try(InputStream in=z.getInputStream(e)){cls(out,seen,in.readAllBytes());}}}}}
            }
            try{Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING);}catch(AtomicMoveNotSupportedException unavailable){Files.move(temp,target,StandardCopyOption.REPLACE_EXISTING);}
        }finally{Files.deleteIfExists(temp);}
    }
}
