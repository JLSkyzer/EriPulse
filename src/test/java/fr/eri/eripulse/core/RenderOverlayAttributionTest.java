package fr.eri.eripulse.core;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;

class RenderOverlayAttributionTest {
 @TempDir Path temp;
 @Test void exactArchiveAndNamespaceFallbackConserveTheExistingWindows()throws Exception{
    Path jar=temp.resolve("fixture.jar");
    try(var zip=new ZipOutputStream(Files.newOutputStream(jar))){zip.putNextEntry(new ZipEntry("example/Overlay.class"));zip.write(42);zip.closeEntry();}
    RenderStageStats stats=new RenderStageStats();String a="overlay_id:alias:one",b="overlay_id:alias:two",c="overlay_id:other:three";
    for(String label:List.of(a,b,c))assertTrue(stats.acceptLabel(label));
    stats.observeOverlay(a,"alias","example.Overlay$$Lambda$123/0x1234");stats.observeOverlay(b,"alias","example.Missing");stats.observeOverlay(c,"other","example.Overlay");
    stats.observeOverlay(c,"other","different.Overlay");
    stats.cpu(a,10,6);stats.cpu(a,15,7);stats.gpu(a,4);
    stats.cpu(b,20,8);stats.gpu(b,5);stats.cpu(c,30,9);
    stats.seal();
    try(var index=ModOriginIndex.scan(List.of(new ModOriginIndex.Archive(jar,List.of("fixture"))))){stats.attributeOverlays(index);}
    var report=stats.snapshot().overlayAttribution();
    assertEquals(3,report.overlays().size());assertEquals(3,report.groups().size());
    var exact=report.groups().stream().filter(g->g.group().equals("ARCHIVE:fixture")).findFirst().orElseThrow();
    assertEquals(2,exact.wallCount());assertEquals(25,exact.wallNs());assertEquals(13,exact.cpuNs());assertEquals(4,exact.gpuNs());assertEquals(15,exact.wallMaxNs());
    var observed=report.overlays().stream().filter(o->o.label().equals(a)).findFirst().orElseThrow();
    assertEquals("example.Overlay",observed.sourceClass());assertEquals("LAMBDA_ENCLOSING_CLASS",observed.sourceKind());assertEquals("alias",observed.declaredNamespace());
    assertEquals("DECLARED_NAMESPACE:other",report.overlays().stream().filter(o->o.label().equals(c)).findFirst().orElseThrow().group());
    assertEquals(75,report.groups().stream().mapToLong(RenderStageStats.OverlayGroup::wallNs).sum());
 }
}
