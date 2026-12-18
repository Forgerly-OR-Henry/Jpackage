package gold.debug.packager.language;

import gold.debug.packager.config.ConfigStore;
import gold.debug.packager.config.Settings;
import gold.debug.packager.model.Profile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static gold.debug.packager.Fixtures.sample;
import static gold.debug.packager.language.MessageCatalog.*;
import static org.junit.jupiter.api.Assertions.*;

class MessageCatalogTest {
    private static final Pattern ARGUMENT=Pattern.compile("\\{([A-Za-z][A-Za-z0-9_.-]*)}");

    private static Properties bundle(String name) throws IOException {
        var messages=new Properties() {
            @Override public synchronized Object put(Object key,Object value) {
                assertFalse(containsKey(key),"Duplicate "+name+" key "+key);
                return super.put(key,value);
            }
        };
        try (var stream=MessageCatalog.class.getResourceAsStream("messages/"+name+".properties")) {
            assertNotNull(stream);
            messages.load(new InputStreamReader(stream,StandardCharsets.UTF_8));
        }
        return messages;
    }

    private static Set<String> placeholders(String pattern) {
        return ARGUMENT.matcher(pattern).results().map(m -> m.group(1)).collect(Collectors.toSet());
    }

    @Test void catalogsHaveTheSameKeysAndNamedArguments() throws Exception {
        var english=bundle("Messages");
        var chinese=bundle("Messages_zh_CN");
        assertEquals(english.keySet(),chinese.keySet());
        assertTrue(english.containsKey("nav.settings"));
        for (String key:english.stringPropertyNames()) {
            assertTrue(key.matches("[A-Za-z][A-Za-z0-9.]+"),key);
            String en=english.getProperty(key),zh=chinese.getProperty(key);
            assertFalse(en.isBlank() || zh.isBlank(),key);
            assertFalse(en.codePoints().anyMatch(c -> Character.UnicodeScript.of(c)==Character.UnicodeScript.HAN),key);
            assertEquals(placeholders(en),placeholders(zh),key);
            for (String pattern:List.of(en,zh)) {
                String rest=ARGUMENT.matcher(pattern).replaceAll("");
                assertFalse(rest.contains("{") || rest.contains("}"),key);
            }
            assertEquals(en,lookup(Locale.ENGLISH,key));
            assertEquals(zh,lookup(Locale.SIMPLIFIED_CHINESE,key));
        }
    }

    @Test void namedArgumentsAreLiteralAndCanChangeOrder() {
        String original=locale().toLanguageTag();
        try {
            String path="C:\\$1\\{reason}\\"+sample("chinese.path")+"\\file.jar";
            var args=Map.of("file",path,"reason","$5\\{file}");
            for (String languageTag:List.of(ENGLISH,CHINESE)) {
                language(languageTag);
                assertTrue(text("config.invalid",args).endsWith(path+" · $5\\{file}"));
                assertThrows(IllegalArgumentException.class,()->text("config.invalid","file",path));
                assertThrows(MissingResourceException.class,()->text("missing.key"));
                String detail=text("runtime.incompatible",Map.of("source",path,"entry","Widget.class",
                        "preview","","target",17,"required",25));
                assertEquals(languageTag.equals(ENGLISH),detail.indexOf("Widget.class")<detail.indexOf(path));
            }
        } finally {language(original);}
    }

    @Test void chineseDisplayLocalesUseSimplifiedChineseAndOtherLocalesUseEnglish() {
        assertEquals(CHINESE,defaultLanguageTag(Locale.SIMPLIFIED_CHINESE));
        assertEquals(CHINESE,defaultLanguageTag(Locale.TRADITIONAL_CHINESE));
        assertEquals(ENGLISH,defaultLanguageTag(Locale.US));
        assertEquals(ENGLISH,defaultLanguageTag(Locale.JAPAN));
        assertEquals(CHINESE,normalizeLanguageTag("zh-cn"));
        assertEquals(ENGLISH,normalizeLanguageTag("unsupported"));
        assertEquals(ENGLISH,normalizeLanguageTag(null));
    }

    @Test void oldThemeLabelsMigrateWithoutSavingLocalizedSettings(@TempDir Path dir) throws Exception {
        var file=dir.resolve("application.json");
        for (String theme:List.of("system","light","dark")) {
            Files.writeString(file,sample("legacy."+theme));
            var settings=ConfigStore.read(file,Settings.class);
            assertEquals(theme,settings.theme);
            assertEquals(defaultLanguageTag(Locale.getDefault(Locale.Category.DISPLAY)),settings.language);
            settings.language=ENGLISH;
            ConfigStore.save(file,settings);
            var next=ConfigStore.read(file,Settings.class);
            assertEquals(theme,next.theme);
            assertEquals(ENGLISH,next.language);
            assertFalse(Files.readString(file).contains(lookup(Locale.SIMPLIFIED_CHINESE,"theme."+theme)));
        }
        ConfigStore.save(file,Map.of("language","invalid","theme","invalid"));
        var settings=ConfigStore.read(file,Settings.class);
        assertEquals("system",settings.theme);
        assertEquals(ENGLISH,settings.language);
        ConfigStore.save(file,new Profile());
        assertFalse(Files.readString(file).contains("\"language\""));
    }
}
