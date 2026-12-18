import gold.debug.packager.config.ConfigStore;
import gold.debug.packager.config.RunModeResolver;
import gold.debug.packager.config.Settings;
import gold.debug.packager.engine.Plan;
import gold.debug.packager.language.MessageCatalog;
import gold.debug.packager.model.Layout;
import gold.debug.packager.model.Profile;
import gold.debug.packager.service.Imports;
import gold.debug.packager.service.Task;

import javax.tools.ToolProvider;
import java.nio.file.*;
import java.util.*;
import java.util.jar.*;
import java.util.concurrent.TimeUnit;
import static gold.debug.packager.model.Profile.Role.*;

/** End-to-end, opt-in Windows build test. Never installs an MSI or runs a bundle. */
public class Smoke {
    static void jar(Path jar, Manifest manifest, Path entry) throws Exception {
        try (var out = new JarOutputStream(Files.newOutputStream(jar), manifest)) {
            out.putNextEntry(new JarEntry(entry.getFileName().toString()));
            Files.copy(entry, out);
            out.closeEntry();
        }
    }

    static void verify(boolean ok, Object message) {
        if (!ok) throw new AssertionError(message);
    }

    static void verifyLaunch(Path image, Path dir, int version, String option) throws Exception {
        var process = new ProcessBuilder(image.resolve("bin/Run.exe").toString())
                .directory(dir.toFile()).redirectErrorStream(true).start();
        try {
            verify(process.waitFor(40,TimeUnit.SECONDS), "timeout");
            String log = new String(process.getInputStream().readAllBytes()).strip();
            verify(process.exitValue() == 0 && log.endsWith("hello:" + version + ":" + option),log);
            System.out.println("START " + log);
        } finally { if (process.isAlive()) process.destroyForcibly().waitFor(); }
    }

    static void verifyConfig(Path image, boolean embedded) throws Exception {
        Path cfg=image.resolve("settings/nested/app.cfg");
        if (embedded) {
            verify(Files.notExists(image.resolve("settings")), "Unexpected CFG directory");
            try (var files=Files.walk(image)) {
                // The bundled JVM has its own lib/jvm.cfg.
                verify(files.filter(f -> !f.startsWith(image.resolve("core/java/runtime")))
                        .noneMatch(f -> f.toString().endsWith(".cfg")), "Unexpected launcher CFG");
            }
        } else verify(Files.readString(cfg).contains("java-options=-Dsample.option=ok"),cfg);
    }

    private static void compileSample(Path root) throws Exception {
        Files.writeString(root.resolve("Greeting.java"), """
                public class Greeting { public static String text(){ return "hello"; } }
                """);
        Files.writeString(root.resolve("Start.java"), """
                public class Start {
                    public static void main(String[] args) throws Exception {
                        String text = Greeting.text() + ":" + System.getProperty("java.specification.version")
                            + ":" + System.getProperty("sample.option");
                        if (args.length == 0) System.out.println(text);
                        else java.nio.file.Files.write(java.nio.file.Paths.get(args[0]), text.getBytes("UTF-8"));
                    }
                }
                """);
        verify(ToolProvider.getSystemJavaCompiler().run(null,null,null,"--release","9","-d",root.toString(),
                root.resolve("Start.java").toString(),root.resolve("Greeting.java").toString())==0,"javac");
        var mf = new Manifest();
        mf.getMainAttributes().putValue("Manifest-Version","1.0");
        jar(root.resolve("helper lib.jar"),mf,root.resolve("Greeting.class"));
        mf.getMainAttributes().putValue("Main-Class","Start");
        mf.getMainAttributes().putValue("Class-Path","helper%20lib.jar");
        jar(root.resolve("start.jar"),mf,root.resolve("Start.class"));
    }

    public static void main(String[] args) throws Exception {
        if (args.length<2 || !args[1].equals("--accept-wix-eula=wix7"))
            throw new IllegalArgumentException("Review the bundled OSMFEULA.txt before supplying --accept-wix-eula=wix7");
        boolean consent = args[1].equals("--accept-wix-eula=wix7");
        int first=2;
        boolean embedded = args.length>first && args[first].equals("--embed-config");
        if (embedded) first++;
        var runtime=RunModeResolver.resolve();
        Path home=runtime.home(), dir=Path.of(args[0]).toAbsolutePath();
        System.out.println("Runtime: "+runtime.mode()+" "+home);
        var paths=new Properties();
        try (var reader=Files.newBufferedReader(Path.of("src/engine/test/paths.properties"))) {
            paths.load(reader);
        }
        Files.createDirectories(dir);
        Path root = Files.createDirectory(dir.resolve(paths.getProperty("sample")));
        // Reuse the test inputs and windowed sample JRE from a previous developer run.
        Path prebuilt=null;
        if (args.length>first && args[first].equals("--portable")) {
            prebuilt=Path.of(args[first+1]).toAbsolutePath();
            first+=2;
            verify(runtime.mode()==RunModeResolver.RunMode.RELEASE && Files.isSameFile(
                    runtime.engineJavaHome(),Path.of(System.getProperty("java.home"))),"Use the portable JRE");
            for (var name:List.of("jdk.jpackage","jdk.jlink","jdk.compiler","jdk.jdeps","jdk.internal.opt"))
                verify(java.lang.module.ModuleFinder.ofSystem().find(name).isEmpty(),name);
            for (var file:List.of("start.jar","helper lib.jar"))
                Files.copy(prebuilt.resolve(paths.getProperty("sample")).resolve(file),root.resolve(file));
        } else compileSample(root);
        var p = new Profile();
        p.console = p.shortcut = p.startup = p.runAfter = p.presetInstallDir = true;
        p.vmOptions = "-Dsample.option=ok";
        p.vendor = "Gold";
        Imports.merge(p, Imports.jar(root.resolve("start.jar"), null, false));
        var layout = new Layout(p);
        layout.move(p.item(MAIN).path(), "core/lib/entry.jar");
        layout.move(p.item(DEPENDENCY).path(), paths.getProperty("dependency"));
        layout.move(p.item(RUNTIME).path(), "core/java/runtime");
        layout.move(p.item(CONFIG).path(), "settings/nested/app.cfg");
        layout.embedConfig(embedded);
        layout.move(p.item(LAUNCHER).path(), "bin/Run.exe");
        layout.add(List.of(new Profile.Item("dir:test", DIRECTORY,"","empty resource")));
        Path config=home.resolve("config/application.json");
        var settings=Files.exists(config) ? ConfigStore.read(config,Settings.class) : new Settings();
        MessageCatalog.language(settings.language);
        System.out.println("Engine Java: "+runtime.engineJavaHome());
        var task = new Task(System.out::println);
        for (int i=first;i<args.length;i++) {
            var parts = args[i].split("=",2);
            p.javaVersion = Integer.parseInt(parts[0]);
            p.javaHome = Path.of(parts[1]).toAbsolutePath().toString();
            p.runtimeMode = prebuilt!=null || p.javaVersion==9 ? Profile.RuntimeMode.EXISTING : Profile.RuntimeMode.MODULES;
            p.modules = "java.base";
            p.output = dir.resolve("Java " + p.javaVersion).toString();
            p.name = "Demo" + p.javaVersion;
            for (String format : List.of("app-image","msi","exe")) {
                p.format = format;
                p.perUser = format.equals("msi");
                p.chooser = !format.equals("exe");
                p.installDir = (p.perUser ? "D:\\Gold Apps\\" : "Gold Apps\\") + p.name;
                var plan = new Plan(runtime,settings,p,UUID.randomUUID(),consent);
                verify(plan.command().get(2).equals(runtime.engineJavaHome().toString()),plan.command());
                Path output = plan.execute(task);
                verify(Files.notExists(plan.work()),plan.work());
                if (p.format.equals("app-image")) {
                    Path moved = Files.move(output,output.resolveSibling(paths.getProperty("moved")+" "+p.name));
                    verify(Files.isDirectory(moved.resolve("empty resource")), "empty directory");
                    verifyConfig(moved,embedded);
                    verifyLaunch(moved,dir,p.javaVersion,"ok");
                    // A neighboring CFG must never override the embedded bytes.
                    Path cfg=moved.resolve(p.item(CONFIG).path());
                    if (embedded) Files.createDirectories(cfg.getParent());
                    String original=embedded ? "" : Files.readString(cfg);
                    try {
                        Files.writeString(cfg,embedded ? "[JavaOptions]\njava-options=-Dsample.option=edited\n"
                                : original.replace("-Dsample.option=ok","-Dsample.option=edited"));
                        verifyLaunch(moved,dir,p.javaVersion,embedded ? "ok" : "edited");
                    } finally {
                        if (embedded) {
                            Files.delete(cfg);
                            Files.delete(cfg.getParent());
                            Files.delete(cfg.getParent().getParent());
                        } else Files.writeString(cfg,original);
                    }
                } else verify(Files.size(output)>1000000,output);
                System.out.println("PASS " + p.javaVersion + " " + format);
            }
        }
        // Cover the default windowed launcher and automatic module selection, too.
        p.javaVersion = 25;
        p.javaHome = prebuilt==null ? System.getProperty("java.home")
                : prebuilt.resolve("Windowed/Windowed25/core/java/runtime").toString();
        p.runtimeMode = prebuilt==null ? Profile.RuntimeMode.AUTO : Profile.RuntimeMode.EXISTING;
        p.name = "Windowed25";
        p.output = dir.resolve("Windowed").toString();
        p.format = "app-image";
        p.console = false;
        var icon=root.resolve("Test.ico");
        try (var stream=Smoke.class.getResourceAsStream("/icons/JPackage.ico")) {
            Files.copy(Objects.requireNonNull(stream,"JPackage.ico"),icon);
        }
        p.icon=icon.toString();
        var windowed = new Plan(runtime,settings,p,UUID.randomUUID());
        Path app = windowed.execute(task);
        verifyConfig(app,embedded);
        verify(Files.notExists(windowed.work()),windowed.work());
        Path marker = dir.resolve(paths.getProperty("marker"));
        var child = new ProcessBuilder(app.resolve("bin/Run.exe").toString(),marker.toString())
                .directory(dir.toFile()).start();
        try {
            verify(child.waitFor(40,TimeUnit.SECONDS) && child.exitValue()==0,"windowed launcher failed");
            verify(Files.readString(marker).equals("hello:25:ok"),marker);
            System.out.println("PASS windowed Java 25 + "+p.runtimeMode+" + arguments");
        } finally { if (child.isAlive()) child.destroyForcibly().waitFor(); }

        var folder = new Profile();
        folder.mode = Profile.Mode.FOLDER;
        folder.folder = Files.createDirectories(dir.resolve(paths.getProperty("folder"))).toString();
        Path base = Path.of(folder.folder);
        Files.createDirectories(base.resolve("data/empty"));
        Files.writeString(base.resolve(paths.getProperty("data")),"text");
        // Package a complete offline application, with a nested executable containing a space.
        Path exe = base.resolve("bin/My app.exe");
        try (var entries = Files.walk(app)) {
            for (Path file : entries.skip(1).toList()) {
                Path relative = app.relativize(file);
                Files.copy(file, relative.equals(Path.of("bin/Run.exe")) ? exe : base.resolve(relative));
            }
        }
        folder.executable = exe.toString();
        folder.name = paths.getProperty("name");
        folder.vendor = "Gold";
        folder.runAfter = folder.shortcut = folder.startup = folder.presetInstallDir = true;
        folder.installDir = "D:\\Gold Apps\\" + folder.name;
        folder.output = dir.resolve("Folder").toString();
        var out = new Plan(runtime,settings,folder,UUID.randomUUID(),consent).execute(task);
        try (var files = Files.list(out.getParent())) { verify(files.count()==1, "folder output"); }
        System.out.println("PASS folder " + out);
    }
}
