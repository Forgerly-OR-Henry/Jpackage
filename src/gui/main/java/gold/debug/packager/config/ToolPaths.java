package gold.debug.packager.config;

import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static gold.debug.packager.language.MessageCatalog.text;

/** Snapshot of the current installation's component locations, independent of the output profile. */
public record ToolPaths(Path home,String engineDirectory,String wixDirectory) {
    public static final String DEFAULT_ENGINE = "tools/jpackage";
    public static final String DEFAULT_WIX = "tools/wix";

    public ToolPaths {
        home=home.toAbsolutePath().normalize();
    }

    // Resolve on demand: a Java-only path must not prevent a folder build, or WiX an App Image.
    public Path engine() { return resolve(engineDirectory,DEFAULT_ENGINE,text("path.engine")); }
    public Path wix() { return resolve(wixDirectory,DEFAULT_WIX,"WiX"); }
    public Path executable() { return engine().resolve("JPackage.exe"); }

    public List<Path> engineFiles() {
        Path lib=engine().resolve("lib");
        return List.of(executable(),lib.resolve("jpackage_engine.jar"),
                lib.resolve("jpackage_main.dll"),lib.resolve("jpackage_ex.dll"));
    }

    private Path resolve(String raw,String fallback,String name) {
        String value=raw.isBlank() ? fallback : raw.strip();
        try {
            Path path=Path.of(value);
            if (path.getRoot()!=null && !path.isAbsolute())
                throw new IllegalArgumentException(text("path.format","name",name));
            return home.resolve(path).normalize();
        } catch (InvalidPathException e) {
            throw new IllegalArgumentException(text("path.invalid",Map.of("name",name,"path",value)),e);
        }
    }

    public String portable(Path directory) {
        Path path=directory.toAbsolutePath().normalize();
        if (home.equals(path)) return ".";
        return path.startsWith(home) ? home.relativize(path).toString().replace('\\','/') : path.toString();
    }
}
