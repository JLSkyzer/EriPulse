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
  try(var index=ModOriginIndex.scan(List.of(new ModOriginIndex.Archive(a,List.of("a")),new ModOriginIndex.Archive(b,List.of("b","c"))))){
  assertEquals(List.of("a"),index.resolve("example.Single").modIds());
  assertEquals("DECLARED_ARCHIVE_CLASS",index.resolve("example.Single").status());
  assertEquals("AMBIGUOUS_ARCHIVE_CLASS",index.resolve("example.Shared").status());
  assertEquals("AMBIGUOUS_ARCHIVE_CLASS",index.resolve("example.Multi").status());
  assertTrue(index.resolve("example.Skip").modIds().isEmpty());
  assertEquals("MINECRAFT_CLASS_MAY_BE_TRANSFORMED",index.resolve("net.minecraft.Game").status());
  }
 }
 @Test void lastOf330ArchivesAndDuplicateRemainVisibleWithoutResourceScan()throws Exception{
  List<ModOriginIndex.Archive> archives=new ArrayList<>();
  for(int i=0;i<330;i++){
   String unique="example/C"+i+".class";
   Path file=jar("pack-"+i+".jar",unique,i==0||i==329?"example/Duplicate.class":"assets/mod/resource-"+i+".json");
   archives.add(new ModOriginIndex.Archive(file,List.of("mod"+i)));
  }
  try(var index=ModOriginIndex.scan(archives)){
   assertEquals(List.of("mod329"),index.resolve("example.C329").modIds());
   assertEquals("AMBIGUOUS_ARCHIVE_CLASS",index.resolve("example.Duplicate").status());
   assertEquals(330,index.coverage().get("archivesRead"));assertEquals(0,index.coverage().get("archivesSkipped"));
   assertEquals(0,index.coverage().get("entriesInspected"));assertEquals(660L,index.coverage().get("entryLookups"));
  }
 }
 @Test void skippedArchiveCannotProveUniqueOwner()throws Exception{
  try(var index=ModOriginIndex.scan(List.of(new ModOriginIndex.Archive(jar("only.jar","example/Single.class"),List.of("a")),new ModOriginIndex.Archive(temp.resolve("missing.jar"),List.of("b"))))){
   assertEquals("PARTIAL_ARCHIVE_CLASS",index.resolve("example.Single").status());assertEquals(1,index.coverage().get("archivesSkipped"));
  }
 }
}
