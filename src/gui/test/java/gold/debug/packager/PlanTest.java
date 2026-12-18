package gold.debug.packager;

import gold.debug.packager.config.Settings;
import gold.debug.packager.config.RunModeResolver.RunMode;
import gold.debug.packager.config.RunModeResolver.RuntimeLayout;
import gold.debug.packager.engine.Plan;
import gold.debug.packager.model.Profile;
import gold.debug.packager.service.Task;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.*;
import java.util.UUID;
import java.util.concurrent.*;

import static gold.debug.packager.Fixtures.sample;
import static gold.debug.packager.language.MessageCatalog.text;
import static org.junit.jupiter.api.Assertions.*;

class PlanTest {
    @TempDir Path dir;
    private final Settings settings=new Settings();
    private final Profile p=new Profile();

    @BeforeEach void configure() {
        p.javaHome=dir.resolve("jdk").toString();
        p.output=dir.resolve("out").toString();
        p.icon=dir.resolve("image.png").toString();
        p.mainClass="App";
        var old=p.item(Profile.Role.MAIN);
        p.items.set(p.items.indexOf(old),new Profile.Item(old.id(),old.role(),dir.resolve("Main.jar").toString(),"core/main.jar"));
        p.menu=p.chooser=p.shortcut=p.perUser=p.console=true;
    }
    RuntimeLayout debug(){return new RuntimeLayout(RunMode.DEBUG,dir);}
    Plan plan(){return new Plan(debug(),settings,p,UUID.randomUUID());}

    @Test void engineJavaIsSelectedByLaunchModeAndNeverByTheTarget() {
        p.javaVersion=17;
        var ide=plan();
        assertEquals("--java-home",ide.command().get(1));
        assertEquals(Path.of(System.getProperty("java.home")),Path.of(ide.command().get(2)));
        settings.engineDirectory="custom/engine";
        var portable=new Plan(new RuntimeLayout(RunMode.RELEASE,dir),settings,p,UUID.randomUUID());
        assertEquals(dir.resolve("jre").toString(),portable.command().get(2));
        assertTrue(portable.preview().contains(Task.command(portable.command())));
        assertTrue(portable.preview().contains(Path.of(p.javaHome,"bin/jlink.exe").toString()));
        assertFalse(portable.preview().contains("--patch-module"));
    }

    @Test void usesOnlyBundledToolsAndSnapshotsPlan() {
        var image=plan();
        p.format="exe";
        assertEquals(dir.resolve("tools/jpackage/JPackage.exe").toString(),image.command().getFirst());
        assertFalse(image.command().contains("--win-menu"));
        assertTrue(image.command().contains("--win-console"));
        assertTrue(image.command().contains("payload/core/main.jar"));
        assertTrue(image.preview().contains(image.work().resolve("app.ico").toString()));
        assertTrue(image.preview().contains(Task.command(image.command())));
        assertTrue(plan().command().contains("--win-menu"));
        assertFalse(Files.exists(image.work()));
    }

    @Test void cfgModeIsFrozenInCommandsAndPreviewsForEveryJavaFormat() {
        for (String format : java.util.List.of("app-image","msi","exe")) {
            p.format=format;
            var external=plan();
            p.embedConfig=true;
            var embedded=plan();
            p.embedConfig=false;
            assertFalse(external.command().contains("--embed-config"));
            assertTrue(external.preview().contains(p.item(Profile.Role.CONFIG).path()));
            assertTrue(embedded.command().contains("--embed-config"));
            assertTrue(embedded.preview().contains(text("layout.embeddedIn","path",p.item(Profile.Role.LAUNCHER).path())));
            assertFalse(embedded.preview().contains(p.item(Profile.Role.CONFIG).path()));
        }
    }

    @Test void onlyApplicableInstallerOptionsReachTheEngine() {
        p.startup=p.runAfter=p.presetInstallDir=true;
        p.installDir="..\\invalid";
        var image=plan();
        assertTrue(image.command().contains("--win-console"));
        assertFalse(image.command().contains("--win-startup"));
        assertFalse(image.command().contains("--install-dir"));
        assertFalse(image.preview().contains(text("options.startup")));
        p.format="msi";
        assertThrows(IllegalArgumentException.class,this::plan);
        p.installDir="Gold/Tools App/";
        var msi=plan();
        assertTrue(msi.command().contains("--win-startup"));
        assertEquals("Gold\\Tools App",msi.command().get(msi.command().indexOf("--install-dir")+1));
        assertFalse(msi.command().contains("--win-run-after"));
        p.format="exe";
        var exe=plan();
        p.presetInstallDir=p.startup=p.runAfter=false;
        assertTrue(exe.command().contains("--win-run-after"));
        assertTrue(exe.preview().contains("%LOCALAPPDATA%\\Gold\\Tools App"));
        assertFalse(plan().command().contains("--install-dir"));
    }

    @Test void folderPreviewUsesTheSavedOptionsIndependentlyOfJavaFormat() {
        p.mode=Profile.Mode.FOLDER;
        p.folder=dir.resolve("app").toString();
        p.executable=dir.resolve("app/tool.exe").toString();
        p.installDir="D:\\Apps\\Demo";
        p.startup=p.runAfter=p.presetInstallDir=true;
        var setup=plan();
        p.presetInstallDir=false;
        assertTrue(setup.preview().contains(p.installDir));
        assertTrue(setup.preview().contains(text("options.startup")));
        assertTrue(setup.preview().contains(text("options.runAfter")));
        assertFalse(plan().preview().contains(p.installDir));
        assertTrue(plan().preview().contains("%LOCALAPPDATA%\\"+p.name));
    }

    @Test void configuredComponentsAreSharedByThePreviewAndBothInstallerModes() {
        settings.engineDirectory=sample("engine");
        settings.wixDirectory="offline/install/WiX 7";
        p.format="msi";
        var javaPlan=plan();
        assertEquals(dir.resolve(sample("engine")+"/JPackage.exe").toString(),javaPlan.command().getFirst());
        int index=javaPlan.command().indexOf("--wix-home");
        assertTrue(index>0);
        var wix=dir.resolve("offline/install/WiX 7");
        assertEquals(wix.toString(),javaPlan.command().get(index+1));
        assertTrue(javaPlan.preview().contains(Task.command(javaPlan.command())));
        p.mode=Profile.Mode.FOLDER;
        p.folder=dir.resolve("app").toString();
        p.executable=dir.resolve("app/tool.exe").toString();
        settings.engineDirectory="\0";
        assertTrue(plan().preview().contains(wix.resolve("wix.exe").toString()));
        settings.wixDirectory="changed";
        assertTrue(javaPlan.preview().contains(wix.toString()));
        assertFalse(javaPlan.preview().contains("changed"));
    }

    @Test void engineReceivesTheLanguageOfTheSnapshot() {
        settings.language="en";
        var first=plan();
        settings.language="zh-CN";
        var next=plan();
        int index=first.command().indexOf("--language");
        assertTrue(index>0);
        assertEquals("en",first.command().get(index+1));
        assertEquals("zh-CN",next.command().get(index+1));
        assertTrue(first.preview().contains("'--language' 'en'"));
        assertTrue(next.preview().contains("'--language' 'zh-CN'"));
    }

    @Test void appImageDoesNotReadWixPaths() {
        settings.wixDirectory="\0";
        assertFalse(plan().command().contains("--wix-home"));
        p.format="exe";
        assertThrows(IllegalArgumentException.class,this::plan);
    }

    @Test void preventsInvalidLauncherReferencesBeforeStaging() {
        var layout=new gold.debug.packager.model.Layout(p);
        layout.move("runtime","lib;/jre");
        assertTrue(assertThrows(IllegalArgumentException.class,this::plan).getMessage().equals(text("plan.pathSeparator","path","lib;/jre")));
        assertFalse(Files.exists(Path.of(p.output)));
    }

    @Test void autoPreviewUsesThePlannedArgumentFile() {
        p.runtimeMode=Profile.RuntimeMode.AUTO;
        var plan=plan();
        assertTrue(plan.preview().contains("@" + plan.work().resolve("modules.args")));
        assertFalse(plan.preview().contains("<jdeps"));
        assertTrue(plan.preview().contains("jdeps.exe"));
        assertFalse(Files.exists(plan.work()));
    }

    @Test void installerConsentDoesNotTravelWithProfiles() throws Exception {
        var image=new Plan(debug(),settings,p,UUID.randomUUID(),true);
        assertFalse(image.preview().contains("wix7"));
        p.format="msi";
        var pending=plan();
        assertFalse(pending.command().contains("--wix-eula"));
        assertTrue(assertThrows(IOException.class,()->pending.execute(new Task(s -> {}))).getMessage().equals(text("wix.consent")));
        var confirmed=new Plan(debug(),settings,p,UUID.randomUUID(),true);
        assertTrue(confirmed.preview().contains("'--wix-eula' 'wix7'"));
        var path=dir.resolve("profile.json");
        gold.debug.packager.config.ConfigStore.save(path,p);
        assertFalse(Files.readString(path).contains("wix7"));
        assertFalse(plan().command().contains("--wix-eula"));
        assertFalse(Files.exists(pending.work()));
    }

    @Test void folderSkipsJavaAndRejectsNestedOutput() {
        p.mode=Profile.Mode.FOLDER;
        p.javaHome="";
        p.folder=dir.resolve("input").toString();
        p.executable=dir.resolve("input/program.exe").toString();
        String cmd=plan().preview();
        assertTrue(cmd.contains(dir.resolve("tools/wix/wix.exe").toString()));
        assertTrue(cmd.contains("bundle.wxs") && cmd.contains("package.wxs"));
        assertFalse(cmd.contains("JPackage.exe"));
        p.output=dir.resolve("input/build").toString();
        assertThrows(IllegalArgumentException.class,this::plan);
        p.output=dir.toString();
        p.executable=dir.resolve("not.exe").toString();
        assertThrows(IllegalArgumentException.class,this::plan);
    }

    @Test void failsClosedWhenToolsMissingAndPreservesExistingOutput() throws Exception {
        var plan=plan();p.icon="";
        var noIcon=plan();
        Task task=new Task(s -> {});
        assertTrue(assertThrows(IOException.class,()->noIcon.execute(task)).getMessage().contains("JPackage.exe"));
        Files.createDirectories(plan.result());
        Path marker=Files.writeString(plan.result().resolve("file"),"keep");
        assertTrue(assertThrows(IOException.class,()->plan.execute(task)).getMessage().equals(text("plan.noOverwrite","path",plan.result())));
        assertEquals("keep",Files.readString(marker));
        assertFalse(Files.exists(plan.work()));
    }

    @Test void cancellationStopsProcessAndRejectsFurtherWork() throws Exception {
        var started = new CountDownLatch(1);
        var task = new Task(s -> {if (s.equals("ready")) started.countDown();});
        var source=Files.writeString(dir.resolve("Wait.java"),
                "class Wait {public static void main(String[] args)throws Exception{System.out.println(\"ready\");Thread.sleep(60000);}}");
        var java=Path.of(System.getProperty("java.home"),"bin","java.exe");
        try (var pool=Executors.newVirtualThreadPerTaskExecutor()) {
            var result=pool.submit(()->task.run(new ProcessBuilder(java.toString(),source.toString())));
            try { assertTrue(started.await(15,TimeUnit.SECONDS)); }
            finally { task.cancel(); }
            var error=assertThrows(ExecutionException.class,()->result.get(10,TimeUnit.SECONDS));
            assertInstanceOf(CancellationException.class,error.getCause());
            assertThrows(CancellationException.class,task::check);
        }
    }
}
