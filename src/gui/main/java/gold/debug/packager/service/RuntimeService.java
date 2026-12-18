package gold.debug.packager.service;

import gold.debug.packager.model.Profile;
import gold.debug.packager.util.FilesEx;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.jar.JarFile;

import static gold.debug.packager.language.MessageCatalog.text;
import static gold.debug.packager.model.Profile.RuntimeMode.*;

public final class RuntimeService {
    private RuntimeService() {}

    public static int version(Path home) throws IOException {
        Properties release = new Properties();
        try (var in = Files.newInputStream(FilesEx.file(home.resolve("release")))) { release.load(in); }
        String value = release.getProperty("JAVA_VERSION","").replace("\"", "");
        var numbers = java.util.regex.Pattern.compile("^(?:1\\.)?(\\d+)").matcher(value);
        if (!numbers.find()) throw new IOException(text("runtime.unreadable","home",home));
        int version = Integer.parseInt(numbers.group(1));
        if (version < 9) throw new IOException(text("runtime.unsupported",Map.of("version",version,"home",home)));
        String arch = release.getProperty("OS_ARCH","").replace("\"", "");
        if (!arch.isEmpty() && !Set.of("amd64", "x86_64").contains(arch))
            throw new IOException(text("runtime.arch","arch",arch));
        return version;
    }

    public static void validateEngine(Path javaHome) throws IOException {
        FilesEx.file(javaHome.resolve("bin/java.exe"));
        FilesEx.file(javaHome.resolve("lib/modules"));
        if (version(javaHome)!=25) throw new IOException(text("plan.engineRuntime","path",javaHome));
    }

    public static Path validate(Profile p) throws IOException {
        Path home = FilesEx.absolute(p.javaHome, text("runtime.jre"));
        int actual = version(home);
        if (p.javaVersion != actual) throw new IOException(text("runtime.mismatch",Map.of("target",p.javaVersion,"actual",actual)));
        if (p.runtimeMode == EXISTING) {
            FilesEx.file(home.resolve("bin/jli.dll"));
            FilesEx.file(home.resolve("bin/server/jvm.dll"));
            FilesEx.file(home.resolve("lib/modules"));
        } else {
            FilesEx.file(home.resolve("bin/jlink.exe"));
            FilesEx.file(home.resolve("jmods/java.base.jmod"));
            if (p.runtimeMode == AUTO) FilesEx.file(home.resolve("bin/jdeps.exe"));
            if (p.runtimeMode == MODULES) {
                if (!p.modules.matches("[\\w.]+(\\s*,\\s*[\\w.]+)*")) throw new IOException(text("runtime.commas"));
                for (String name : p.modules.split("\\s*,\\s*")) FilesEx.file(home.resolve("jmods/" + name + ".jmod"));
            }
        }
        return home;
    }

    public static void checkClasses(Profile p, Task task) throws IOException {
        if (p.javaVersion < 9) throw new IOException(text("runtime.minimum"));
        var missing = new ArrayList<String>();
        for (var i : p.items) {
            if (i.role().jar() && (i.source().isBlank() || !Files.isRegularFile(Path.of(i.source()))))
                missing.add(i.id() + " · " + i.source());
        }
        if (!missing.isEmpty()) throw new IOException(text("runtime.missing","files",String.join("\n", missing)));
        for (var i : p.items) {
            if (!i.role().jar()) continue;
            task.check();
            try (JarFile jar = new JarFile(new File(i.source()), false, JarFile.OPEN_READ,
                    Runtime.Version.parse(String.valueOf(p.javaVersion)))) {
                if (i.role() == Profile.Role.MAIN && jar.getJarEntry(p.mainClass.replace('.', '/') + ".class") == null)
                    throw new IOException(text("runtime.noClass",Map.of("name",p.mainClass,"source",i.source())));
                var entries = jar.versionedStream().filter(e -> e.getName().endsWith(".class")
                        && !e.getName().startsWith("META-INF/")).iterator();
                while (entries.hasNext()) {
                    task.check();
                    var entry = entries.next();
                    try (var in = new DataInputStream(jar.getInputStream(entry))) {
                        if (in.readInt() != 0xcafebabe) throw new IOException(text("runtime.corrupt","entry",entry.getName()));
                        int minor = in.readUnsignedShort(), required = in.readUnsignedShort() - 44;
                        if (required > p.javaVersion || (minor == 65535 && (required != p.javaVersion
                                || p.vmOptions.lines().noneMatch("--enable-preview"::equals))))
                            throw new IOException(text("runtime.incompatible",Map.of(
                                    "source",i.source(),"entry",entry.getName(),"required",required,
                                    "preview",minor==65535 ? " "+text("runtime.preview") : "","target",p.javaVersion)));
                    }
                }
            } catch (java.util.zip.ZipException ex) { throw new IOException(text("runtime.invalidJar","path",i.source()), ex); }
        }
        task.log(text("runtime.passed","version",p.javaVersion));
    }

    public static List<String> analyzeCommand(Profile p) {
        Path home = Path.of(p.javaHome);
        var args = new ArrayList<>(List.of(home.resolve("bin/jdeps.exe").toString(), "--multi-release",
                Integer.toString(p.javaVersion), p.javaVersion >= 11 ? "--print-module-deps" : "--list-deps"));
        var jars = p.items.stream().filter(i -> i.role().jar() && i.role() != Profile.Role.MAIN)
                .map(Profile.Item::source).toList();
        args.add(p.item(Profile.Role.MAIN).source());
        args.addAll(jars);
        return args;
    }

    public static List<String> linkCommand(Profile p, Path output) {
        var home = Path.of(p.javaHome);
        var command = new ArrayList<>(List.of(home.resolve("bin/jlink.exe").toString(),
                "--module-path", home.resolve("jmods").toString()));
        switch (p.runtimeMode) {
            case AUTO -> command.add("@" + output.resolveSibling("modules.args"));
            case FULL -> command.addAll(List.of("--add-modules", "ALL-MODULE-PATH"));
            case MODULES -> command.addAll(List.of("--add-modules",p.modules.replaceAll("\\s+", "")));
            case EXISTING -> throw new IllegalStateException();
        }
        command.addAll(List.of("--no-header-files", "--no-man-pages", "--output", output.toString()));
        return List.copyOf(command);
    }

    public static void link(Profile p, Path output, Task task) throws IOException, InterruptedException {
        if (p.runtimeMode == AUTO) {
            String modules = analyze(p, output.getParent(), task);
            Files.writeString(output.resolveSibling("modules.args"), "--add-modules " + modules + "\n",
                    StandardOpenOption.CREATE_NEW);
        }
        task.run(linkCommand(p,output), output.getParent());
    }

    public static String analyze(Profile p, Path workingDir, Task task) throws IOException, InterruptedException {
        var modules = new LinkedHashSet<String>();
        for (String line : task.run(analyzeCommand(p), workingDir)) {
            String value = line.strip().split("/", 2)[0];
            if (value.matches("(java|jdk)\\.[\\w.]+(,(java|jdk)\\.[\\w.]+)*")) modules.addAll(List.of(value.split(",")));
        }
        if (modules.isEmpty()) throw new IOException(text("runtime.manualRequired"));
        task.log(text("runtime.detected","modules",modules));
        return String.join(",", modules);
    }
}
