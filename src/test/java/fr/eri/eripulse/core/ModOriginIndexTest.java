package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;
class ModOriginIndexTest {
 @TempDir Path temp;
 private Path jar(String n,String... entries)throws Exception{
  Path p=temp.resolve(n);try(var z=new ZipOutputStream(Files.newOutputStream(p))){for(String e:entries){z.putNextEntry(new ZipEntry(e));z.write(0);z.closeEntry();}}return p;
 }
 @Test void declaredArchiveOnlyAndAmbiguity()throws Exception{
  var a=jar("a.jar","example/Single.class","example/Shared.class","META-INF/versions/17/example/Skip.class");
  var b=jar("b.jar","example/Shared.class","example/Multi.class");
  var index=ModOriginIndex.scan(List.of(new ModOriginIndex.Archive(a,List.of("a")),new ModOriginIndex.Archive(b,List.of("b","c"))));
  assertEquals(List.of("a"),index.resolve("example.Single").modIds());
  assertEquals("DECLARED_ARCHIVE_CLASS",index.resolve("example.Single").status());
  assertEquals("AMBIGUOUS_ARCHIVE_CLASS",index.resolve("example.Shared").status());
  assertEquals("AMBIGUOUS_ARCHIVE_CLASS",index.resolve("example.Multi").status());
  assertTrue(index.resolve("example.Skip").modIds().isEmpty());
  assertEquals("MINECRAFT_CLASS_MAY_BE_TRANSFORMED",index.resolve("net.minecraft.Game").status());
 }
}
