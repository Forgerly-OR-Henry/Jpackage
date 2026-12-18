package gold.debug.packager.config;

import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

import static gold.debug.packager.language.MessageCatalog.text;

/** Resolve the installation before reading or creating any user data. */
public final class RunModeResolver {
    public enum RunMode {
        DEBUG("mode.debug"), RELEASE("mode.release");

        private final String key;
        RunMode(String key) { this.key=key; }
        public String title() { return text(key); }
    }

    public record RuntimeLayout(RunMode mode, Path home) {
        public RuntimeLayout {
            home=home.toAbsolutePath().normalize();
        }

        /** Independent of the target application's Java version and of JAVA_HOME. */
        public Path engineJavaHome() {
            return mode==RunMode.RELEASE ? home.resolve("jre")
                    : Path.of(System.getProperty("java.home")).toAbsolutePath().normalize();
        }
    }

    private RunModeResolver() {}

    public static RuntimeLayout resolve() {
        return resolve(System.getProperty("jpackage.app-path"),System.getProperty("jpackage.home"),
                codeSource(),Path.of("").toAbsolutePath());
    }

    static RuntimeLayout resolve(String appPath,String launcherHome,Path source,Path workingDirectory) {
        // A jpackage launcher hosts the JVM and supplies its own executable path.
        if (appPath!=null) {
            Path exe=absolute(appPath,"jpackage.app-path");
            if (!Files.isRegularFile(exe) || !exe.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".exe"))
                throw new IllegalStateException(text("startup.invalidLauncher","path",exe));
            return new RuntimeLayout(RunMode.RELEASE,exe.getParent());
        }
        boolean classes=source!=null && Files.isDirectory(source);
        // Our portable EXE starts javaw.exe and passes its own directory explicitly.
        if (launcherHome!=null) {
            Path home=absolute(launcherHome,"jpackage.home");
            if (!Files.isDirectory(home)) throw new IllegalStateException(text("startup.noHome","path",home));
            if (classes) return new RuntimeLayout(RunMode.DEBUG,home);
            if (source!=null && Files.isRegularFile(source) && source.toAbsolutePath().normalize().startsWith(home))
                return new RuntimeLayout(RunMode.RELEASE,home);
            throw new IllegalStateException(text("startup.outsideHome","path",home));
        }
        if (classes) {
            Path root=projectRoot(source);
            // IDEA may put compiled classes outside the checkout.
            if (root==null) root=projectRoot(workingDirectory);
            if (root!=null) return new RuntimeLayout(RunMode.DEBUG,root);
            throw new IllegalStateException(text("startup.noProject"));
        }
        throw new IllegalStateException(text("startup.noJar"));
    }

    private static Path projectRoot(Path base) {
        for (Path dir=base.toAbsolutePath().normalize();dir!=null;dir=dir.getParent()) {
            if (Files.isRegularFile(dir.resolve("pom.xml"))
                    && Files.isRegularFile(dir.resolve("src/gui/main/java/gold/debug/packager/AppMain.java"))) return dir;
        }
        return null;
    }

    private static Path absolute(String value,String key) {
        Path path=Path.of(value);
        if (!path.isAbsolute()) throw new IllegalStateException(text("startup.absolute","key",key));
        return path.normalize();
    }

    private static Path codeSource() {
        var source=RunModeResolver.class.getProtectionDomain().getCodeSource();
        if (source==null || source.getLocation()==null || !"file".equalsIgnoreCase(source.getLocation().getProtocol()))
            return null;
        try { return Path.of(source.getLocation().toURI()); }
        catch (URISyntaxException e) { throw new IllegalStateException(text("startup.unknown"),e); }
    }
}
