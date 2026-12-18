package gold.debug.packager.config;

import gold.debug.packager.language.MessageCatalog;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;

public final class Settings {
    public String language = MessageCatalog.defaultLanguageTag(Locale.getDefault(Locale.Category.DISPLAY));
    public String theme = "system";
    public String maven = detectMaven();
    public String lastProfile = "";
    public String engineDirectory = ToolPaths.DEFAULT_ENGINE;
    public String wixDirectory = ToolPaths.DEFAULT_WIX;

    public ToolPaths tools(Path home) { return new ToolPaths(home,engineDirectory,wixDirectory); }

    void normalize() {
        language=MessageCatalog.normalizeLanguageTag(language);
        // Earlier releases stored the translated label instead of a theme ID.
        for (String id : new String[]{"system","light","dark"}) {
            if (id.equals(theme) || MessageCatalog.lookup(Locale.SIMPLIFIED_CHINESE,"theme."+id).equals(theme)) {
                theme=id;
                return;
            }
        }
        theme="system";
    }

    private static String detectMaven() {
        String home = System.getenv("MAVEN_HOME");
        if (home != null && Files.isRegularFile(Path.of(home, "bin/mvn.cmd")))
            return Path.of(home, "bin/mvn.cmd").toString();
        for (String dir : System.getenv().getOrDefault("PATH","").split(";")) {
            try {
                Path exe = Path.of(dir, "mvn.cmd");
                if (exe.isAbsolute() && Files.isRegularFile(exe)) return exe.toString();
            } catch (IllegalArgumentException ignored) { }
        }
        return "";
    }
}
