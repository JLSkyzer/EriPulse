package fr.eri.eripulse.core;
import java.io.*;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class MojangMethodNamesTest {
 @Test void preservesRawAndUnknownOrUnrelatedNames()throws Exception{
  var x=MojangMethodNames.read(new ByteArrayInputStream(("# eripulse Forge 1.20.1 SRG method id consensus (derived)\nm_215668_\tgetRange\n").getBytes(StandardCharsets.UTF_8)));
  assertEquals("getRange",x.display("net.minecraft.sounds.SoundEvent","m_215668_").name());assertEquals("m_215668_",x.display("example.Unrelated","m_215668_").name());assertEquals("UNRESOLVED_SRG",x.display("net.minecraft.Test","m_1_").source());assertEquals("OBSERVED_NAME",x.display("net.minecraft.Test","tick").source());
  assertThrows(IOException.class,()->MojangMethodNames.read(new ByteArrayInputStream("invalid\n".getBytes(StandardCharsets.UTF_8))));
 }
 @Test void generatedActualForgeMethodIdsAvailable(){var x=MojangMethodNames.load();assertEquals("getRange",x.display("net.minecraft.sounds.SoundEvent","m_215668_").name());}
}