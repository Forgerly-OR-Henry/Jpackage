package gold.debug.packager.engine;

import gold.debug.packager.config.ConfigStore;
import gold.debug.packager.config.RunModeResolver.RuntimeLayout;
import gold.debug.packager.config.Settings;
import gold.debug.packager.config.ToolPaths;
import gold.debug.packager.language.MessageCatalog;
import gold.debug.packager.model.Layout;
import gold.debug.packager.model.Profile;
import gold.debug.packager.service.RuntimeService;
import gold.debug.packager.service.Task;
import gold.debug.packager.service.WindowsInfo;
import gold.debug.packager.util.FilesEx;

import java.io.IOException;
import java.nio.file.*;
import java.util.*;

import static gold.debug.packager.language.MessageCatalog.text;
import static gold.debug.packager.model.Profile.Mode.*;
import static gold.debug.packager.model.Profile.Role.*;
import static gold.debug.packager.model.Profile.RuntimeMode.*;
import static gold.debug.packager.util.FilesEx.*;

public final class Plan {
    private final Profile p;
    private final Path output, work, input, payload, result, engineJava, runtime, icon;
    private final ToolPaths tools;
    private final List<String> command;
    private final Wix wix;
    private final Wix.Location location;
    private final String vendor;

    public Plan(RuntimeLayout installation, Settings settings, Profile profile, UUID id) {
        this(installation,settings,profile,id,false);
    }

    public Plan(RuntimeLayout installation, Settings settings, Profile profile, UUID id, boolean acceptedWixEula) {
        p = ConfigStore.snapshot(profile);
        if (!Set.of("app-image", "msi", "exe").contains(p.format)) throw new IllegalArgumentException(text("plan.format"));
        Layout.name(p.name);
        if (!p.version.matches("\\d{1,3}\\.\\d{1,3}\\.\\d{1,5}")) throw new IllegalArgumentException(text("plan.version"));
        String[] parts = p.version.split("\\.");
        if (Integer.parseInt(parts[0]) > 255 || Integer.parseInt(parts[1]) > 255 || Integer.parseInt(parts[2]) > 65535)
            throw new IllegalArgumentException(text("plan.maxVersion"));
        vendor = p.vendor.isBlank() ? p.name : p.vendor;
        output = absolute(p.output, text("output.folder"));
        work = output.resolve(".jpackage-" + id);
        input = work.resolve("input");
        payload = input.resolve("payload");
        result = output.resolve(Layout.name(p.resultName()));
        tools = settings.tools(installation.home());
        wix = p.installer() ? new Wix(tools.wix(),acceptedWixEula) : null;
        location = p.installer() ? Wix.Location.of(p.perUser,p.name,p.presetInstallDir ? p.installDir : null) : null;
        icon = p.icon.isBlank() && p.mode != FOLDER ? null : work.resolve("app.ico");
        if (p.mode == FOLDER) {
            engineJava = runtime = null;
            Path source = absolute(p.folder, text("plan.folder"));
            Path main = absolute(p.executable, text("folder.exe"));
            if (!main.startsWith(source) || !main.toString().toLowerCase(Locale.ROOT).endsWith(".exe"))
                throw new IllegalArgumentException(text("plan.mainInside"));
            if (output.startsWith(source)) throw new IllegalArgumentException(text("plan.outputOutside"));
            command = List.of();
        } else {
            Layout.validate(p.items,p.embedConfig);
            if (p.name.contains(";")) throw new IllegalArgumentException(text("plan.nameSeparator"));
            engineJava = installation.engineJavaHome();
            Path selected = absolute(p.javaHome, text("runtime.jre"));
            if (output.startsWith(selected)) throw new IllegalArgumentException(text("plan.runtimeOutput"));
            runtime = p.runtimeMode == EXISTING ? selected : work.resolve("runtime");
            if (p.mainClass.isBlank() || p.mainClass.matches("(?s).*[\\s/\\\\;].*"))
                throw new IllegalArgumentException(text("plan.mainClass"));
            for (var item : p.items) {
                if (item.role().jar() || item.role() == RESOURCE) absolute(item.source(), item.role().title());
                if (item.path().contains(";") && (item.role().jar() || item.role()==LAUNCHER
                        || item.role()==CONFIG || item.role()==RUNTIME))
                    throw new IllegalArgumentException(text("plan.pathSeparator","path",item.path()));
            }
            var args = new ArrayList<>(List.of(tools.executable().toString(),"--java-home",engineJava.toString(),
                    "--language",MessageCatalog.normalizeLanguageTag(settings.language),
                    "--type",p.format,"--name",p.name,"--app-version",p.version,"--vendor",vendor,
                    "--input",input.toString(),"--main-jar","payload/" + p.item(MAIN).path(),"--main-class",p.mainClass,
                    "--runtime-image",runtime.toString(),"--layout",work.resolve("layout.properties").toString(),
                    "--dest",work.resolve("result").toString()));
            if (icon != null) args.addAll(List.of("--icon",icon.toString()));
            if (p.console) args.add("--win-console");
            if (p.embedConfig) args.add("--embed-config");
            if (p.installer()) {
                args.addAll(List.of("--wix-home",tools.wix().toString()));
                if (wix.accepted()) args.addAll(List.of("--wix-eula",Wix.EULA_ID));
                if (p.menu) args.add("--win-menu");
                if (p.shortcut) args.add("--win-shortcut");
                if (p.startup) args.add("--win-startup");
                if (p.perUser) args.add("--win-per-user-install");
                if (p.chooser) args.add("--win-dir-chooser");
                if (p.presetInstallDir) args.addAll(List.of("--install-dir",location.path()));
                if (p.runAfter && p.format.equals("exe")) args.add("--win-run-after");
            }
            command = List.copyOf(args);
        }
    }

    public Path result() { return result; }
    public Path work() { return work; }
    public List<String> command() { return command; }

    public String preview() {
        var lines = new ArrayList<String>();
        if (p.installer() && !wix.accepted()) lines.add("# " + text("plan.license"));
        lines.add("# " + text("plan.temp","path",work));
        if (p.mode == JAVA) {
            if (p.runtimeMode == AUTO) lines.add(Task.command(RuntimeService.analyzeCommand(p)));
            if (p.runtimeMode == AUTO) lines.add("# " + text("plan.modules","path",work.resolve("modules.args")));
            if (p.runtimeMode != EXISTING) lines.add(Task.command(RuntimeService.linkCommand(p, runtime)));
            lines.add(Task.command(command));
            if (p.embedConfig) lines.add("# " + text("layout.embeddedIn","path",p.item(LAUNCHER).path()));
            for (var item : p.outputItems()) lines.add("# " + item.role().title() + "  " + item.path()
                    + (item.source().isBlank() ? "" : "  ←  " + item.source()));
            p.vmOptions.lines().filter(s -> !s.isBlank()).forEach(s -> lines.add("# JVM  " + s));
        } else {
            lines.add("# " + p.folder + "  →  " + payload);
            for (var args : wix.commands(work.resolve("wix"), true)) lines.add(Task.command(args));
        }
        if (p.installer()) {
            lines.add("# " + text("options.destination","path",location.display()));
            if (p.menu) lines.add("# " + text("options.menu"));
            if (p.shortcut) lines.add("# " + text("options.desktop"));
            if (p.startup) lines.add("# " + text("options.startup"));
            if (p.chooser) lines.add("# " + text("options.folder"));
            if (p.perUser) lines.add("# " + text("options.perUser"));
            if (p.runAfter && (p.mode==FOLDER || p.format.equals("exe"))) lines.add("# " + text("options.runAfter"));
        }
        lines.add("# " + text("plan.result","path",result));
        return String.join("\n\n", lines);
    }

    public void validate(Task task) throws IOException, InterruptedException {
        task.check();
        if (Files.exists(result, LinkOption.NOFOLLOW_LINKS)) throw new IOException(text("plan.noOverwrite","path",result));
        Path parent = output;
        while (parent != null && Files.notExists(parent, LinkOption.NOFOLLOW_LINKS)) parent = parent.getParent();
        if (parent == null || !Files.isDirectory(parent)) throw new IOException(text("plan.badOutput","path",output));
        Path source = Path.of(p.mode == FOLDER ? p.folder : p.javaHome);
        if (Files.exists(source) && parent.toRealPath().startsWith(source.toRealPath()))
            throw new IOException(text("plan.overlap"));
        if (!p.icon.isBlank()) file(absolute(p.icon, text("plan.icon")));
        if (p.mode == JAVA) {
            for (Path component : tools.engineFiles()) file(component);
            RuntimeService.validateEngine(engineJava);
            RuntimeService.validate(p);
            RuntimeService.checkClasses(p, task);
            for (var i : p.items) if (i.role() == RESOURCE) file(Path.of(i.source()));
            if (p.runtimeMode == EXISTING) FilesEx.tree(runtime);
        } else {
            Path main = file(Path.of(p.executable)).toRealPath();
            if (!main.startsWith(source.toRealPath())) throw new IOException(text("plan.outsideApp"));
            FilesEx.rejectLink(source);
        }
        if (p.installer()) wix.check(p.mode == FOLDER || p.format.equals("exe"), task::run);
        task.log(text("plan.verified"));
    }

    public Path execute(Task task) throws IOException, InterruptedException {
        if (p.installer()) wix.requireConsent();
        validate(task);
        Files.createDirectories(output);
        Path source = Path.of(p.mode == FOLDER ? p.folder : p.javaHome);
        if (output.toRealPath().startsWith(source.toRealPath())) throw new IOException(text("plan.overlap"));
        Files.createDirectory(work);
        try {
            task.log(text("plan.preparing","path",work));
            Files.createDirectories(payload);
            if (icon != null) {
                try { WindowsInfo.icon(Path.of(p.icon.isBlank() ? p.executable : p.icon), icon); }
                catch (IOException ex) {
                    if (!p.icon.isBlank()) throw ex;
                    task.log(text("plan.defaultIcon"));
                }
            }
            Path artifact = p.mode == FOLDER ? folder(task) : javaImage(task);
            task.check();
            if (!Files.exists(artifact)) throw new IOException(text("plan.noResult","path",artifact));
            Files.move(artifact, result);
            task.log(text("plan.complete","path",result));
            return result;
        } finally {
            try { FilesEx.deleteWork(work); }
            catch (IOException e) { task.log(text("plan.cleanup",Map.of("path",work,"reason",String.valueOf(e.getMessage())))); }
        }
    }

    private Path javaImage(Task task) throws IOException, InterruptedException {
        var properties = new Properties();
        properties.setProperty("launcher",p.item(LAUNCHER).path());
        properties.setProperty("config",p.item(CONFIG).path());
        properties.setProperty("runtime",p.item(RUNTIME).path());
        properties.setProperty("jar.0",p.item(MAIN).path());
        int cp = 1;
        for (var i : p.outputItems()) {
            task.check();
            Path to = payload.resolve(i.path());
            if (i.role() == DIRECTORY) Files.createDirectories(to);
            if (i.role().jar() || i.role() == RESOURCE) {
                Files.createDirectories(to.getParent());
                Files.copy(Path.of(i.source()),to);
                if (i.role().jar() && i.role() != MAIN) properties.setProperty("jar." + cp++,i.path());
            }
        }
        int vm = 0;
        for (String line : p.vmOptions.lines().map(String::strip).filter(s -> !s.isEmpty()).toList())
            properties.setProperty("vm." + vm++,line);
        try (var out = Files.newBufferedWriter(work.resolve("layout.properties"))) { properties.store(out, null); }
        if (p.runtimeMode != EXISTING) {
            task.log(text("plan.runtime","version",p.javaVersion));
            RuntimeService.link(p, runtime, task);
        }
        file(runtime.resolve("bin/server/jvm.dll"));
        Files.createDirectory(work.resolve("result"));
        task.run(command, work);
        return work.resolve("result").resolve(p.resultName());
    }

    private Path folder(Task task) throws IOException, InterruptedException {
        Path source = Path.of(p.folder).normalize();
        for (Path src : FilesEx.tree(source)) {
            task.check();
            if (src.equals(source)) continue;
            Path dst = payload.resolve(Layout.path(source.relativize(src).toString()));
            if (Files.isDirectory(src)) Files.createDirectories(dst);
            else Files.copy(src,dst);
        }
        Path launcher = payload.resolve(source.relativize(Path.of(p.executable).normalize()));
        return wix.build(payload, launcher, work.resolve("wix"), new Wix.Options(p.name,p.version,vendor,
                Files.isRegularFile(icon) ? icon : null,new Wix.Shortcuts(p.menu,p.shortcut,p.startup),
                location,p.chooser,p.runAfter,true),task::run);
    }
}
