package gold.debug.packager;

import gold.debug.packager.model.Layout;
import gold.debug.packager.model.Profile;
import gold.debug.packager.service.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import static gold.debug.packager.model.Profile.Role.*;
import static org.junit.jupiter.api.Assertions.*;

class ImportTest {
    @TempDir Path dir;
    final Task task=new Task(s -> {});
    final Profile p=new Profile();

    private Path jar(String name,String cp,int level,boolean multi) throws Exception {
        var file=dir.resolve(name);
        Files.createDirectories(file.getParent());
        var manifest=new Manifest();
        manifest.getMainAttributes().putValue("Manifest-Version","1.0");
        manifest.getMainAttributes().putValue("Main-Class","example.Main");
        if (cp!=null) manifest.getMainAttributes().putValue("Class-Path",cp);
        if (multi) manifest.getMainAttributes().putValue("Multi-Release","true");
        try (var stream=new JarOutputStream(Files.newOutputStream(file),manifest)) {
            header(stream,"example/Main.class",level);
            if (multi) header(stream,"META-INF/versions/21/example/Main.class",25);
        }
        return file;
    }
    private static void header(JarOutputStream jar,String path,int version) throws IOException {
        jar.putNextEntry(new JarEntry(path));
        var data=new DataOutputStream(jar);
        data.writeInt(0xcafebabe);data.writeShort(0);data.writeShort(44+version);jar.closeEntry();
    }

    @Test void importHandlesFoldedPathsMissingAndDuplicates() throws Exception {
        Path lib=jar("lib/a b.jar",null,9,false);
        var file=jar("demo.jar","lib/a%20b.jar lib/a%20b.jar lib/a-rather-long-name-so-the-manifest-wraps-correctly.jar",17,false);
        var result=Imports.jar(file,null,false);
        assertEquals(2,result.dependencies().size());
        assertEquals(lib.toString(),result.dependencies().getFirst().source());
        assertEquals("app/lib/a b.jar",result.dependencies().getFirst().path());
        assertEquals(1,result.notes().size());
        Imports.merge(p,result);
        assertTrue(assertThrows(IOException.class,() -> RuntimeService.checkClasses(p,task)).getMessage().contains("long-name"));
    }

    @Test void manifestUsesJarDirectory() throws Exception {
        var main=jar("files/a.jar",null,17,false);
        var mf=Files.writeString(dir.resolve("custom.mf"),"Manifest-Version: 1.0\nMain-Class: user.Custom\nClass-Path: ../g.\n jar\n\n");
        var result=Imports.jar(main,mf,false);
        assertEquals("user.Custom",result.entry().classes().getFirst());
        assertEquals(dir.resolve("g.jar").toString(),result.dependencies().getFirst().source());
        assertEquals("app/lib/g.jar",result.dependencies().getFirst().path());
    }

    @Test void ideaResolvesArtifactAndLibraries() throws Exception {
        var main=jar("out/demo.jar",null,17,false);
        var lib=jar("out/lib/sdk.jar",null,17,false);
        var folder=Files.createDirectories(dir.resolve(".idea/artifacts"));
        Files.writeString(folder.resolve("app.xml"),"""
                <component><artifact><output-path>$PROJECT_DIR$/out</output-path>
                <root><element id="archive" name="demo.jar"><element id="module-output" name="entry"/></element>
                <element id="directory" name="lib"><element id="library" name="Maven: org.example:missing:1.0"/></element>
                </root></artifact></component>
                """);
        var selected=Imports.idea(dir).getFirst();
        assertEquals(main,selected.jar());
        assertEquals("entry",selected.module());
        var result=Imports.ideaResult(dir,selected);
        assertEquals(2,result.dependencies().size());
        assertTrue(result.notes().toString().contains("missing-1.0.jar"));
        assertEquals(lib.toString(),Imports.jar(main,null,true).dependencies().getFirst().source());
    }

    @Test void refreshPreservesPathsAndUsesNewVersion() throws Exception {
        var entry=new Imports.Candidate("desktop",dir.resolve("desktop.jar"),List.of("Main"));
        var dep=new Profile.Item("maven:org:lib",DEPENDENCY,dir.resolve("lib-1.jar").toString(),"app/lib/lib-1.jar");
        Imports.merge(p,new Imports.Result(entry,List.of(dep),List.of()));
        new Layout(p).move("app/lib","custom/lib");
        var updated=new Profile.Item(dep.id(),DEPENDENCY,dir.resolve("lib-2.jar").toString(),"app/lib/lib-2.jar");
        Imports.merge(p,new Imports.Result(entry,List.of(updated),List.of()));
        assertEquals("custom/lib/lib-2.jar",p.item(DEPENDENCY).path());
        assertEquals(updated.source(),p.item(DEPENDENCY).source());
    }

    @Test void bytecodeChecksAllRuntimeJarsAndChoosesRelevantMultiReleaseEntry() throws Exception {
        var main=jar("demo.jar","lib.jar",17,true);
        jar("lib.jar",null,17,false);
        Imports.merge(p,Imports.jar(main,null,false));
        p.javaVersion=17;
        RuntimeService.checkClasses(p,task);
        p.javaVersion=21;
        assertTrue(assertThrows(IOException.class,() -> RuntimeService.checkClasses(p,task)).getMessage().contains("Java 25"));
        p.javaVersion=17;
        jar("lib.jar",null,21,false);
        var error=assertThrows(IOException.class,() -> RuntimeService.checkClasses(p,task)).getMessage();
        assertTrue(error.contains("lib.jar") && error.contains("Java 21") && error.contains("Java 17"));
    }

    @Test void rejectsOldRuntimeForBothSources() throws Exception {
        Files.writeString(dir.resolve("release"),"JAVA_VERSION=\"1.8.0_402\"\n");
        p.javaHome=dir.toString();p.javaVersion=8;
        for (var mode:Profile.RuntimeMode.values()) {
            p.runtimeMode=mode;
            assertTrue(assertThrows(IOException.class,() -> RuntimeService.validate(p)).getMessage().contains("Java 9"));
        }
    }
}
