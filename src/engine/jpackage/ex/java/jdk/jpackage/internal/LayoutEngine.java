package jdk.jpackage.internal;

import gold.debug.packager.engine.Wix;
import gold.debug.packager.language.MessageCatalog;
import jdk.jpackage.main.Main;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

import static gold.debug.packager.language.MessageCatalog.text;

public final class LayoutEngine {
    private static final Path LIB = libraryDirectory();

    private static Path libraryDirectory() {
        try {
            var jar = LayoutEngine.class.getProtectionDomain().getCodeSource().getLocation().toURI();
            return Path.of(jar).getParent();
        } catch (java.net.URISyntaxException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    static Path defaultWixHome() { return LIB.getParent().resolveSibling("wix"); }

    private static final Set<String> FLAGS = Set.of("--win-menu", "--win-shortcut", "--win-dir-chooser",
            "--win-per-user-install", "--win-console", "--embed-config", "--win-startup", "--win-run-after");
    private final Map<String,String> args = new LinkedHashMap<>();
    private final Properties plan = new Properties();

    private static native boolean bindConfig(String launcher, byte[] configPath, byte[] embeddedConfig, boolean oldJli);

    public static void main(String[] args) throws Exception {
        if (Runtime.version().feature() != 25) throw new IOException(text("engine.jdk"));
        // Load our own JNI implementations even when java.home is a complete JDK.
        System.load(LIB.resolve("jpackage_main.dll").toString());
        System.load(LIB.resolve("jpackage_ex.dll").toString());
        if (Arrays.equals(args, new String[]{"--version"})) {
            System.out.println("JPackage layout engine 1.0 · OpenJDK 25.0.2+10");
            return;
        }
        new LayoutEngine().execute(args);
    }

    private String arg(String key) {
        String val = args.get(key);
        if (val == null || val.isBlank() || val.startsWith("@") || val.contains("\n") || val.contains("\r"))
            throw new IllegalArgumentException(text("engine.argument","key",key));
        return val;
    }

    private static Path relative(String path) {
        Path result = Path.of(path);
        if (path.isBlank() || result.getRoot() != null || result.toString().contains(";")
                || result.startsWith("..") || !result.equals(result.normalize()) || result.normalize().toString().isEmpty())
            throw new IllegalArgumentException(text("engine.path","path",path));
        return result;
    }

    private static Path target(Path image, Path item) throws IOException {
        Path file = image.resolve(item);
        if (!file.startsWith(image) || Files.exists(file, LinkOption.NOFOLLOW_LINKS))
            throw new IOException(text("engine.conflict","path",file));
        Files.createDirectories(file.getParent());
        return file;
    }

    private static String fromExe(Path launcher, Path target) {
        return launcher.getParent().relativize(target).toString();
    }

    private void execute(String[] argv) throws Exception {
        for (int i = 0; i < argv.length; i++) {
            String key = argv[i];
            if (!key.startsWith("--") || args.put(key, FLAGS.contains(key) ? "true" : argv[++i]) != null)
                throw new IllegalArgumentException(key);
        }
        if (args.containsKey("--language")) MessageCatalog.language(arg("--language"));
        String name = arg("--name"), type = arg("--type"), version = arg("--app-version");
        if (relative(name).getNameCount() != 1 || !Set.of("app-image","msi","exe").contains(type)
                || !version.matches("\\d+\\.\\d+\\.\\d+")) throw new IOException(text("engine.invalid"));
        Path wixHome=args.containsKey("--wix-home") ? Path.of(arg("--wix-home")) : defaultWixHome();
        if (!wixHome.isAbsolute()) throw new IllegalArgumentException(text("engine.wix"));
        Wix wix = new Wix(wixHome, Wix.EULA_ID.equals(args.get("--wix-eula")));
        if (!"app-image".equals(type)) wix.requireConsent();
        var location = Wix.Location.of(args.containsKey("--win-per-user-install"), name,
                args.containsKey("--install-dir") ? arg("--install-dir") : null);
        Path dest = Path.of(arg("--dest")).toAbsolutePath().normalize();
        Path work = Files.createTempDirectory(dest, ".engine-");
        try (var reader = Files.newBufferedReader(Path.of(arg("--layout")))) { plan.load(reader); }

        var options = new ArrayList<>(List.of("--type","app-image","--dest",work.toString(),
                "--temp",work.resolve("temp").toString()));
        for (String key : List.of("--name","--app-version","--vendor","--input","--main-jar","--main-class",
                "--runtime-image","--icon")) {
            if (key.equals("--icon") && !args.containsKey(key)) continue;
            options.add(key);
            options.add(arg(key));
        }
        if (args.containsKey("--win-console")) options.add("--win-console");
        System.out.println(text("engine.image","name",name));
        var writer = new PrintWriter(System.out, true);
        if (new Main().execute(writer, writer, options.toArray(String[]::new)) != 0)
            throw new IOException(text("engine.failed"));

        Path base = work.resolve(name);
        Path image = dest.resolve(name);
        Files.move(base.resolve("app/payload"), image);
        Path launcher = target(image, relative(plan.getProperty("launcher")));
        Files.move(base.resolve(name + ".exe"), launcher);
        Path runtime = target(image, relative(plan.getProperty("runtime")));
        Files.move(base.resolve("runtime"), runtime);
        boolean embed = args.containsKey("--embed-config");
        Path configPath = relative(plan.getProperty("config"));
        // Keep the same logical $APPDIR without creating the CFG or its parent when embedded.
        Path cfg = embed ? image.resolve(configPath) : target(image, configPath);
        var lines = new ArrayList<>(List.of("[Application]", "app.runtime=$ROOTDIR\\" + fromExe(launcher, runtime),
                "app.mainclass=" + arg("--main-class")));
        for (int i = 0; plan.containsKey("jar." + i); i++) {
            Path jar = image.resolve(relative(plan.getProperty("jar." + i)));
            if (!Files.isRegularFile(jar) || jar.startsWith(runtime)) throw new IOException(text("engine.jar","path",jar));
            lines.add("app.classpath=$ROOTDIR\\" + fromExe(launcher, jar));
        }
        lines.add("[JavaOptions]");
        lines.add("java-options=-Djpackage.app-version=" + version);
        for (int i = 0; plan.containsKey("vm." + i); i++) {
            String value = plan.getProperty("vm." + i);
            if (value.contains("\n") || value.contains("\r")) throw new IOException(text("engine.jvm"));
            lines.add("java-options=" + value);
        }
        byte[] embeddedConfig = embed ? String.join("\n", lines).getBytes(StandardCharsets.UTF_8) : null;
        if (!embed) Files.write(cfg, lines, StandardCharsets.UTF_8, StandardOpenOption.CREATE_NEW);
        // ExecutableRebrander marks the generated launcher read-only.
        Files.setAttribute(launcher, "dos:readonly", false);
        var release = new Properties();
        try (var reader = Files.newBufferedReader(runtime.resolve("release"))) { release.load(reader); }
        int feature = Runtime.Version.parse(release.getProperty("JAVA_VERSION").replace("\"","")).feature();
        if (feature < 9) throw new IOException(text("engine.minimum"));
        String cfgReference = fromExe(launcher,cfg);
        if (!bindConfig(launcher.toString(), cfgReference.getBytes(StandardCharsets.UTF_16LE), embeddedConfig, feature < 11))
            throw new IOException(text("engine.bind","path",launcher));
        System.out.println(text("engine.paths",Map.of("config",embed ? text("layout.embedded") : cfgReference,
                "runtime",fromExe(launcher,runtime))));
        if (!"app-image".equals(type)) {
            var installer = new Wix.Options(name, version, arg("--vendor"),
                    args.containsKey("--icon") ? Path.of(arg("--icon")) : null,
                    new Wix.Shortcuts(args.containsKey("--win-menu"),args.containsKey("--win-shortcut"),
                            args.containsKey("--win-startup")),
                    location, args.containsKey("--win-dir-chooser"), args.containsKey("--win-run-after"), type.equals("exe"));
            Path built = wix.build(image, launcher, work.resolve("wix"), installer, pb -> {
                System.out.println(pb.command());
                Process child = pb.redirectErrorStream(true).start();
                try (var reader = child.inputReader(StandardCharsets.UTF_8)) {
                    var output = reader.lines().peek(System.out::println).toList();
                    int code = child.waitFor();
                    if (code != 0) throw new IOException(text("engine.wixExit","code",code));
                    return output;
                } finally { if (child.isAlive()) child.destroyForcibly(); }
            });
            Files.move(built, dest.resolve(name + "-" + version + "." + type));
        }
    }
}
