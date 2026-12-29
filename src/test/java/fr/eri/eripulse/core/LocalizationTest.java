package fr.eri.eripulse.core;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;
import static org.junit.jupiter.api.Assertions.*;
class LocalizationTest {
 @Test void englishFrenchKeysAndPlaceholdersMatch() throws Exception {
  var en=read("en_us");var fr=read("fr_fr");assertEquals(en.keySet(),fr.keySet());assertEquals(13,en.size());assertTrue(en.has("eripulse.command.markerAdded"));assertTrue(en.has("eripulse.command.markerRejected"));
  for(String k:en.keySet()) { assertFalse(en.get(k).getAsString().isBlank());assertFalse(fr.get(k).getAsString().isBlank());assertEquals(Pattern.compile("%s").matcher(en.get(k).getAsString()).results().count(),Pattern.compile("%s").matcher(fr.get(k).getAsString()).results().count(),k); }
 }
 private static com.google.gson.JsonObject read(String lang) throws Exception {try(var is=LocalizationTest.class.getResourceAsStream("/assets/eripulse/lang/"+lang+".json")){assertNotNull(is);return JsonParser.parseReader(new InputStreamReader(is,StandardCharsets.UTF_8)).getAsJsonObject();}}
}