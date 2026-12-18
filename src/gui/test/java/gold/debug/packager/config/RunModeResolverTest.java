package gold.debug.packager.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static gold.debug.packager.Fixtures.sample;
import static gold.debug.packager.config.RunModeResolver.RunMode.*;
import static gold.debug.packager.config.RunModeResolver.resolve;
import static org.junit.jupiter.api.Assertions.*;

class RunModeResolverTest {
    @TempDir Path temp;

    private Path project(String name) throws IOException {
        Path home=temp.resolve(name);
        Path source=home.resolve("src/gui/main/java/gold/debug/packager/AppMain.java");
        Files.createDirectories(source.getParent());
        Files.createFile(source);
        Files.createFile(home.resolve("pom.xml"));
        return home;
    }

    @Test void debugRecognizesMavenAndIdeaOutputsEvenWhenLaunchedFromAnotherProject() throws Exception {
        Path home=project(sample("project"));
        Path elsewhere=project("other");
        for (String output:new String[]{"target/classes","target/test-classes","out/production/Jpackage"}) {
            var runtime=resolve(null,null,Files.createDirectories(home.resolve(output)),elsewhere);
            assertEquals(DEBUG,runtime.mode());
            assertEquals(home,runtime.home());
        }
        assertEquals(DEBUG,resolve().mode());
        assertEquals(2,RunModeResolver.RunMode.values().length);
    }

    @Test void externalIdeaOutputRequiresARealProjectOrExplicitRoot() throws Exception {
        Path classes=Files.createDirectories(temp.resolve("other/classes"));
        Files.createFile(classes.getParent().resolve("pom.xml"));
        assertThrows(IllegalStateException.class,() -> resolve(null,null,classes,classes.getParent()));
        Path home=project("source");
        assertEquals(home,resolve(null,null,classes,home.resolve("src")).home());
        var debug=resolve(null,temp.toString(),classes,home);
        assertEquals(DEBUG,debug.mode());
        assertEquals(temp,debug.home());
    }

    @Test void portableLauncherWinsOverTheEnclosingCheckoutAndWorkingDirectory() throws Exception {
        Path project=project(sample("sources"));
        Path home=Files.createDirectories(project.resolve(sample("release")));
        Path jar=Files.createFile(Files.createDirectories(home.resolve("lib")).resolve("JPackage.jar"));
        var runtime=resolve(null,home.resolve(".").toString(),jar,project);
        assertEquals(RELEASE,runtime.mode());
        assertEquals(home,runtime.home());
        var store=new ConfigStore(runtime);
        assertEquals(RELEASE,store.runtime.mode());
        assertEquals(home.resolve("jre"),store.runtime.engineJavaHome());
        assertTrue(Files.isRegularFile(home.resolve("config/application.json")));
        assertTrue(Files.isDirectory(home.resolve("logs/application")));
        assertFalse(Files.exists(project.resolve("config")));
        assertFalse(Files.exists(project.resolve("logs")));
    }

    @Test void repackagedLauncherCanUseCustomNamesAndAnUnrelatedCodeLocation() throws Exception {
        var home=Files.createDirectories(temp.resolve(sample("nested")));
        var exe=Files.createFile(home.resolve(sample("exe")));
        Path checkout=project("checkout");
        var runtime=resolve(exe.toString(),null,checkout,checkout);
        assertEquals(RELEASE,runtime.mode());
        assertEquals(home,runtime.home());
        assertThrows(IllegalStateException.class,() -> resolve("relative.exe",null,checkout,checkout));
        assertThrows(IllegalStateException.class,() -> resolve(home.resolve("missing.exe").toString(),null,checkout,checkout));
    }

    @Test void standaloneJarCannotAdoptTheCheckoutOrAdjacentReleaseConfig() throws Exception {
        Path home=project(sample("working"));
        Path jar=Files.createFile(Files.createDirectories(home.resolve("lib")).resolve("JPackage.jar"));
        Files.createFile(home.resolve("JPackage.exe"));
        var error=assertThrows(IllegalStateException.class,() -> resolve(null,null,jar,home));
        assertTrue(error.getMessage().contains("JAR"));
        assertThrows(IllegalStateException.class,() -> resolve(null,"relative",jar,home));
        Path wrong=Files.createDirectories(temp.resolve("elsewhere"));
        assertThrows(IllegalStateException.class,() -> resolve(null,wrong.toString(),jar,home));
        assertThrows(IllegalStateException.class,() -> resolve(null,null,null,home));
        assertFalse(Files.exists(home.resolve("config")));
    }

    @Test void obsoleteJdkLocationIsIgnoredAndDroppedOnSave() throws Exception {
        Path file=Files.writeString(temp.resolve("old.json"),"""
                {"theme":"dark","engineJdk":"D:/missing","maven":"M:/bin/mvn.cmd"}
                """);
        var settings=ConfigStore.read(file,Settings.class);
        ConfigStore.save(file,settings);
        assertFalse(Files.readString(file).contains("engineJdk"));
        assertEquals("M:/bin/mvn.cmd",settings.maven);
        assertTrue(settings.tools(temp).engineFiles().contains(temp.resolve("tools/jpackage/lib/jpackage_main.dll")));
    }

    @Test void oldSettingsAndPortableSelectionsResolveAgainstTheActiveHome() throws Exception {
        Path settings=Files.writeString(temp.resolve("old.json"),sample("legacy.light"));
        var config=ConfigStore.read(settings,Settings.class);
        assertEquals("light",config.theme);
        var tools=config.tools(temp);
        assertEquals(temp.resolve("tools/jpackage/JPackage.exe"),tools.executable());
        assertEquals(temp.resolve("tools/wix"),tools.wix());
        config.engineDirectory=tools.portable(temp.resolve(sample("engine")));
        assertEquals(sample("engine"),config.engineDirectory);
        config.wixDirectory="package/../vendor/installer";
        Path next=temp.resolve("moved");
        Path engine=next.resolve(sample("engine"));
        assertEquals(List.of(engine.resolve("JPackage.exe"),engine.resolve("lib/jpackage_engine.jar"),
                engine.resolve("lib/jpackage_main.dll"),engine.resolve("lib/jpackage_ex.dll")),
                config.tools(next).engineFiles());
        assertEquals(next.resolve("vendor/installer"),config.tools(next).wix());
        config.wixDirectory=config.tools(next).portable(temp.resolve("shared/wix"));
        assertEquals(temp.resolve("shared/wix"),config.tools(next).wix());
        config.engineDirectory=" ";
        assertEquals(next.resolve("tools/jpackage"),config.tools(next).engine());
        assertEquals(temp.resolve("tools/wix"),tools.wix());
    }
}
