package gold.debug.packager;

import gold.debug.packager.config.ConfigStore;
import gold.debug.packager.config.Settings;
import gold.debug.packager.model.Layout;
import gold.debug.packager.model.Profile.Item;
import gold.debug.packager.model.Profile;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import java.nio.file.*;
import java.util.*;

import static gold.debug.packager.language.MessageCatalog.text;
import static gold.debug.packager.model.Profile.Role.*;
import static org.junit.jupiter.api.Assertions.*;

class LayoutTest {
    @TempDir Path dir;
    final Profile p=new Profile();
    final Layout layout=new Layout(p);

    @ParameterizedTest
    @ValueSource(strings={"", ".", "..", "../data", "app/../data", "app//name", "bad.", "a ", "CON.txt",
            "nuL", "LPT1.log", "com²", "a:b", "a|b", "C:\\Windows", "/path", "\\\\server\\share", "x\nbad"})
    void refusesInvalidWindowsNames(String s) {
        assertThrows(IllegalArgumentException.class,() -> Layout.path(s));
    }

    @Test void nestedRuntimeAndReferences() {
        layout.move("runtime","core/java/jre21");
        layout.move("app","core/lib");
        layout.move("core/lib/MyApplication.cfg","config/custom.cfg");
        layout.move("MyApplication.exe","bin/start.exe");
        assertEquals("../config/custom.cfg",Layout.reference(p.item(LAUNCHER).path(),p.item(CONFIG).path()));
        assertEquals("../core/java/jre21",Layout.reference(p.item(LAUNCHER).path(),p.item(RUNTIME).path()));
        var snapshot=List.copyOf(p.items);
        assertThrows(IllegalArgumentException.class,() -> layout.move("core","core/java/output"));
        assertThrows(IllegalArgumentException.class,() -> layout.move("core/lib","core/JAVA/jre21/lib"));
        assertThrows(IllegalArgumentException.class,() -> layout.move("core/java/jre21/bin","outside"));
        assertThrows(IllegalArgumentException.class,() -> layout.remove("core/java"));
        assertThrows(IllegalArgumentException.class,() -> layout.remove("core/java/jre21/bin/java.exe"));
        assertThrows(IllegalArgumentException.class,() -> layout.add(List.of(new Item("dir:1",DIRECTORY,"","core/java/JRE21/new"))));
        assertEquals(snapshot,p.items);
        layout.defaults();
        assertEquals("runtime",p.item(RUNTIME).path());
        layout.undo();assertEquals(snapshot,p.items);
        layout.redo();assertEquals("runtime",p.item(RUNTIME).path());
    }

    @Test void cfgStorageSurvivesProfilesTemplatesAndLayoutHistory() throws Exception {
        layout.move(p.item(CONFIG).path(),"settings/custom.cfg");
        var external=layout.template();
        assertEquals("settings/custom.cfg",external.get("cfg"));
        layout.cut("settings/custom.cfg");
        layout.embedConfig(true);
        assertFalse(layout.isCut("settings/custom.cfg"));
        assertFalse(p.outputItems().contains(p.item(CONFIG)));
        assertFalse(layout.canRemove("settings"));
        assertThrows(IllegalArgumentException.class,() -> layout.move("settings","elsewhere"));
        var embedded=layout.template();
        var file=dir.resolve("profile.json");
        ConfigStore.save(file,p);
        var loaded=ConfigStore.read(file,Profile.class);
        assertTrue(loaded.embedConfig);
        assertEquals("settings/custom.cfg",loaded.item(CONFIG).path());
        var next=new Layout(loaded);
        assertTrue(next.apply(external).isEmpty());
        assertFalse(loaded.embedConfig);
        assertTrue(next.apply(embedded).isEmpty());
        assertTrue(loaded.embedConfig);
        next.defaults();
        assertFalse(loaded.embedConfig);
        next.undo();
        assertTrue(loaded.embedConfig);
        assertEquals("settings/custom.cfg",loaded.item(CONFIG).path());
        next.redo();
        assertFalse(loaded.embedConfig);
        layout.undo();
        assertFalse(p.embedConfig);
        assertEquals("settings/custom.cfg",p.item(CONFIG).path());
        layout.redo();
        assertTrue(p.embedConfig);
    }

    @Test void embeddedConfigDoesNotReserveTheFileButSwitchingBackChecksForConflicts() {
        String path=p.item(CONFIG).path();
        layout.embedConfig(true);
        layout.add(List.of(new Item("file:extra",RESOURCE,"extra.cfg",path)));
        assertTrue(layout.canRemove(path));
        assertThrows(IllegalArgumentException.class,() -> layout.embedConfig(false));
        assertTrue(p.embedConfig);
        assertEquals(path,p.item(RESOURCE).path());
        layout.move(path,"extra.cfg");
        layout.embedConfig(false);
        assertEquals(path,p.item(CONFIG).path());
        assertEquals("extra.cfg",p.item(RESOURCE).path());
        assertFalse(layout.canRemove(path));
    }

    @Test void missingConfigModeInExistingProfileKeepsSeparateFile() throws Exception {
        var file=dir.resolve("old.json");
        ConfigStore.save(file,Map.of("schema",1,"mode","JAVA","items",p.items));
        var old=ConfigStore.read(file,Profile.class);
        assertFalse(old.embedConfig);
        assertEquals(p.items,old.outputItems());
    }

    @Test void forbidsOverlapAndCaseCollisions() {
        assertThrows(IllegalArgumentException.class,() -> layout.move("runtime","APP"));
        assertThrows(IllegalArgumentException.class,() -> layout.add(List.of(new Item("id",RESOURCE,"x","App/MAIN.JAR"))));
        assertThrows(IllegalArgumentException.class,() -> layout.move("app/main.jar","app/MyApplication.cfg/file.jar"));
        assertThrows(IllegalArgumentException.class,() -> layout.move("app/main.jar","app/main.txt"));
        assertThrows(IllegalArgumentException.class,() -> layout.remove("app"));
    }

    @Test void copyCreatesIndependentResourcesAndKeepsEmptyDirectories() throws Exception {
        Path source=Files.writeString(dir.resolve("hello.txt"),"original");
        layout.add(List.of(new Item("dir:assets",DIRECTORY,"","assets"),
                new Item("dir:empty",DIRECTORY,"","assets/empty"),
                new Item("file:text",RESOURCE,source.toString(),"assets/hello.txt")));
        assertTrue(layout.canCopy("assets"));
        var original=List.copyOf(p.items);
        layout.copy("assets");
        assertEquals(original,p.items);
        assertFalse(layout.canPaste("assets/empty"));
        assertFalse(layout.canPaste("assets/hello.txt"));
        assertFalse(layout.canPaste("runtime"));
        assertEquals("assets - "+text("layout.copyName"),layout.paste(""));
        assertEquals("assets - "+text("layout.copyName")+" (2)",layout.paste(""));
        assertTrue(p.items.stream().anyMatch(i -> i.role()==DIRECTORY && i.path().equals("assets - "+text("layout.copyName")+"/empty")));
        assertEquals(p.items.size(),p.items.stream().map(Item::id).distinct().count());
        layout.copy("assets/hello.txt");
        assertEquals("assets/hello - "+text("layout.copyName")+".txt",layout.paste("assets"));
        layout.undo();
        assertTrue(layout.canRedo());
        layout.undo();
        layout.undo();
        assertEquals(original,p.items);
        assertEquals("original",Files.readString(source));
        try (var files=Files.list(dir)) { assertEquals(List.of(source),files.toList()); }
    }

    @Test void clipboardProtectsGeneratedNodesAndTheRuntime() {
        for (String src : List.of("","app","runtime","runtime/bin/java.exe","MyApplication.exe","app/main.jar")) {
            assertFalse(layout.canCopy(src));
            assertFalse(layout.canRemove(src));
            assertThrows(IllegalArgumentException.class,() -> layout.copy(src));
        }
        assertThrows(IllegalArgumentException.class,() -> layout.cut(""));
        assertThrows(IllegalArgumentException.class,() -> layout.cut("runtime/bin/java.exe"));
        layout.add(List.of(new Item("dir:core",DIRECTORY,"","core")));
        var original=List.copyOf(p.items);
        layout.cut("runtime");
        assertEquals(original,p.items);
        assertTrue(layout.isCut("runtime"));
        assertFalse(layout.canPaste(""));
        assertFalse(layout.canPaste("app/main.jar"));
        assertFalse(layout.canPaste("runtime/bin"));
        assertEquals("core/runtime",layout.paste("core"));
        assertEquals("core/runtime",p.item(RUNTIME).path());
        assertFalse(layout.canPaste(""));
        assertFalse(layout.canRemove("core"));
        assertFalse(layout.canCopy("core"));
        layout.undo();
        assertEquals(original,p.items);
        layout.redo();
        assertEquals("core/runtime",p.item(RUNTIME).path());
    }

    @Test void cutDoesNotOverwriteOrMoveAReplacementItem() {
        layout.add(List.of(new Item("file:1",RESOURCE,"1","a.txt"),
                new Item("file:2",RESOURCE,"2","app/A.TXT")));
        var original=List.copyOf(p.items);
        layout.cut("a.txt");
        assertThrows(IllegalArgumentException.class,() -> layout.paste("app"));
        assertEquals(original,p.items);
        assertTrue(layout.isCut("a.txt"));
        layout.remove("a.txt");
        layout.add(List.of(new Item("file:3",RESOURCE,"3","a.txt")));
        assertFalse(layout.isCut("a.txt"));
        assertFalse(layout.canPaste("app"));
        layout.copy("a.txt");
        assertEquals("app/a - "+text("layout.copyName")+".txt",layout.paste("app"));
        layout.clearClipboard();
        assertFalse(layout.canPaste(""));
    }

    @Test void copyingAJarKeepsOneClasspathEntryAndDoesNotPersistClipboard() throws Exception {
        layout.add(List.of(new Item("manual:one",DEPENDENCY,"x.jar","app/lib/x.jar")));
        layout.copy("app/lib/x.jar");
        assertEquals("x.jar",layout.paste(""));
        assertEquals(1,p.items.stream().filter(i -> i.role()==DEPENDENCY).count());
        var copy=p.item(RESOURCE);
        assertEquals("x.jar",copy.path());
        assertEquals("x.jar",copy.source());
        Path file=dir.resolve("profile.json");
        ConfigStore.save(file,p);
        var loaded=ConfigStore.read(file,Profile.class);
        assertEquals(p.items,loaded.items);
        assertFalse(new Layout(loaded).canPaste(""));
    }

    @Test void settingsAndTemplatesCannotBeOpenedAsProfiles() throws Exception {
        var store=new ConfigStore(dir);
        Path template=store.templates.resolve("template.json");
        ConfigStore.save(template,layout.template());
        assertThrows(java.io.IOException.class,() -> ConfigStore.read(store.settings,Profile.class));
        assertThrows(java.io.IOException.class,() -> ConfigStore.read(template,Profile.class));
        assertThrows(java.io.IOException.class,() -> ConfigStore.read(store.profiles.resolve("default.json"),Settings.class));
        assertEquals(25,ConfigStore.read(store.profiles.resolve("default.json"),Profile.class).javaVersion);
    }

    @Test void profilesAndTemplatesAreIndependent() throws Exception {
        var store=new ConfigStore(dir);
        p.output="example";
        layout.move("runtime","custom/jre");
        layout.add(List.of(new Item("dir:empty",DIRECTORY,"","nested/empty")));
        Path template=store.templates.resolve("a.json");
        ConfigStore.save(template,layout.template());
        var other=new Profile();
        new Layout(other).apply(ConfigStore.template(template));
        assertEquals(p.items,other.items);
        assertNotEquals(p.output,other.output);
        var file=store.profiles.resolve("a.json");
        ConfigStore.save(file,p);
        layout.defaults();
        assertEquals("custom/jre",ConfigStore.read(file,Profile.class).item(RUNTIME).path());
        assertFalse(Files.readString(store.settings).contains("custom/jre"));
        assertNotNull(ConfigStore.read(store.settings,Settings.class));
        Files.writeString(file,"{\"items\":null}");
        assertThrows(java.io.IOException.class,() -> ConfigStore.read(file,Profile.class));
        assertEquals("{\"items\":null}", Files.readString(file));
    }
}
